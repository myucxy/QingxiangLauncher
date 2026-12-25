package com.qingxiang.launcher.core.wechat

import com.qingxiang.launcher.data.db.CallActionType

data class UiNodeSnapshot(
    val id: Int,
    val text: String = "",
    val contentDescription: String = "",
    val className: String = "",
    val viewIdResourceName: String = "",
    val clickable: Boolean = false,
    val editable: Boolean = false
) {
    fun matchesAnyToken(tokens: List<String>): Boolean {
        val t = text.trim()
        val d = contentDescription.trim()
        return tokens.any { token ->
            t.equals(token, ignoreCase = true) || d.equals(token, ignoreCase = true)
        }
    }

    fun matchesName(name: String): Boolean {
        if (name.isBlank()) return false
        val target = name.trim()
        return text.trim().equals(target, ignoreCase = true) ||
            contentDescription.trim().equals(target, ignoreCase = true)
    }
}

data class UiScreenSnapshot(
    val packageName: String,
    val className: String = "",
    val nodes: List<UiNodeSnapshot>
)

enum class WeChatCallStage {
    IDLE,
    WAITING_FOR_WECHAT,
    LOCATING_CONTACT,
    ENTERING_SEARCH_QUERY,
    SELECTING_SEARCH_RESULT,
    OPENING_PLUS_MENU,
    CLICKING_VIDEO_ENTRY,
    CONFIRMING_CALL_MODE,
    COMPLETED,
    FAILED
}

data class WeChatCallRequest(
    val displayName: String,
    val primaryWeChatName: String,
    val backupWeChatName: String = "",
    val callType: CallActionType,
    val startedAtMs: Long
) {
    init {
        require(callType == CallActionType.WECHAT_VIDEO || callType == CallActionType.WECHAT_VOICE) {
            "WeChatCallRequest only accepts WECHAT_VIDEO or WECHAT_VOICE"
        }
    }
}

sealed interface WeChatAutomationCommand {
    data object Wait : WeChatAutomationCommand
    data class ClickNode(val nodeId: Int, val note: String) : WeChatAutomationCommand
    data class InputText(val nodeId: Int, val text: String, val note: String) : WeChatAutomationCommand
    data class PerformBack(val note: String) : WeChatAutomationCommand
    data class Completed(val message: String) : WeChatAutomationCommand
    data class Failed(val reason: String) : WeChatAutomationCommand
}

/**
 * Pure semantic state machine for initiating WeChat video/voice calls without hard-coded pixel coordinates.
 * Supports:
 * - Current chat fast path
 * - Stuck sub-page / wrong chat room back-navigation recovery
 * - Recent chats list -> Search bar fallback -> Backup WeChat name fallback
 * - Deterministic timeout circuit breaker
 */
class WeChatCallStateMachine(
    private val config: WeChatRuleConfig = WeChatRuleConfig()
) {
    var stage: WeChatCallStage = WeChatCallStage.IDLE
        private set

    var activeRequest: WeChatCallRequest? = null
        private set

    private var usingBackupName: Boolean = false
    private var lastSearchTypedAtMs: Long = 0L
    private var backRecoveryCount: Int = 0
    private var lastBackAtMs: Long = 0L

    fun start(request: WeChatCallRequest) {
        activeRequest = request
        usingBackupName = false
        lastSearchTypedAtMs = 0L
        backRecoveryCount = 0
        lastBackAtMs = 0L
        stage = WeChatCallStage.WAITING_FOR_WECHAT
    }

    fun reset() {
        activeRequest = null
        usingBackupName = false
        lastSearchTypedAtMs = 0L
        backRecoveryCount = 0
        lastBackAtMs = 0L
        stage = WeChatCallStage.IDLE
    }

    fun currentTargetName(): String {
        val req = activeRequest ?: return ""
        return if (usingBackupName && req.backupWeChatName.isNotBlank()) {
            req.backupWeChatName.trim()
        } else {
            req.primaryWeChatName.trim()
        }
    }

    fun onScreenUpdated(screen: UiScreenSnapshot, nowMs: Long): WeChatAutomationCommand {
        val req = activeRequest ?: return WeChatAutomationCommand.Wait
        if (stage == WeChatCallStage.IDLE || stage == WeChatCallStage.COMPLETED || stage == WeChatCallStage.FAILED) {
            return WeChatAutomationCommand.Wait
        }

        if (nowMs - req.startedAtMs > config.callTimeoutMs) {
            stage = WeChatCallStage.FAILED
            return WeChatAutomationCommand.Failed("打开微信超时，请稍后再试")
        }

        if (screen.packageName != config.wechatPackage) {
            return WeChatAutomationCommand.Wait
        }

        val targetName = currentTargetName()
        if (targetName.isBlank()) {
            stage = WeChatCallStage.FAILED
            return WeChatAutomationCommand.Failed("未设置该亲友的微信名称")
        }

        // 1. Confirm dialog ("视频通话" + "语音通话" shown together)
        if (stage == WeChatCallStage.CLICKING_VIDEO_ENTRY || stage == WeChatCallStage.CONFIRMING_CALL_MODE) {
            val confirmTokens = if (req.callType == CallActionType.WECHAT_VIDEO) {
                config.confirmVideoTokens
            } else {
                config.confirmVoiceTokens
            }
            val bothVisible = screen.nodes.any { it.matchesAnyToken(config.confirmVideoTokens) } &&
                screen.nodes.any { it.matchesAnyToken(config.confirmVoiceTokens) }
            if (bothVisible) {
                val confirmNode = screen.nodes.firstOrNull { it.matchesAnyToken(confirmTokens) }
                if (confirmNode != null) {
                    stage = WeChatCallStage.COMPLETED
                    return WeChatAutomationCommand.ClickNode(confirmNode.id, "确认发起${req.callType.label}")
                }
            }
        }

        // 2. Inside target contact's chat room
        val inTargetChat = isInsideChatWithTarget(screen, targetName)
        if (inTargetChat) {
            // Do NOT fall through and collapse "+" panel while waiting for confirm dialog to render
            if (stage == WeChatCallStage.CLICKING_VIDEO_ENTRY) {
                return WeChatAutomationCommand.Wait
            }

            val videoMenuNode = screen.nodes.firstOrNull { it.matchesAnyToken(config.videoCallMenuTokens) }
            if (videoMenuNode != null) {
                stage = WeChatCallStage.CLICKING_VIDEO_ENTRY
                return WeChatAutomationCommand.ClickNode(videoMenuNode.id, "点击视频通话入口")
            }

            val plusNode = screen.nodes.firstOrNull { it.matchesAnyToken(config.moreFunctionsTokens) }
            if (plusNode != null) {
                stage = WeChatCallStage.OPENING_PLUS_MENU
                return WeChatAutomationCommand.ClickNode(plusNode.id, "展开聊天更多功能")
            }
            return WeChatAutomationCommand.Wait
        }

        // 3. On search screen (editable search EditText present while searching)
        val searchInput = screen.nodes.firstOrNull { node ->
            node.editable || config.searchInputClassNames.any { it == node.className }
        }
        if (searchInput != null && (stage == WeChatCallStage.ENTERING_SEARCH_QUERY ||
                stage == WeChatCallStage.SELECTING_SEARCH_RESULT)
        ) {
            val resultNode = screen.nodes.firstOrNull { node ->
                node.id != searchInput.id && !node.editable && node.matchesName(targetName)
            }
            if (resultNode != null) {
                stage = WeChatCallStage.OPENING_PLUS_MENU
                return WeChatAutomationCommand.ClickNode(resultNode.id, "点击搜索结果：$targetName")
            }

            if (searchInput.text.trim() != targetName) {
                stage = WeChatCallStage.SELECTING_SEARCH_RESULT
                lastSearchTypedAtMs = nowMs
                return WeChatAutomationCommand.InputText(searchInput.id, targetName, "搜索微信联系人：$targetName")
            }

            if (!usingBackupName && req.backupWeChatName.isNotBlank() &&
                lastSearchTypedAtMs > 0L && (nowMs - lastSearchTypedAtMs) > 2_500L
            ) {
                usingBackupName = true
                lastSearchTypedAtMs = nowMs
                val backup = currentTargetName()
                return WeChatAutomationCommand.InputText(searchInput.id, backup, "主名未命中，改用备选名：$backup")
            }

            return WeChatAutomationCommand.Wait
        }

        // 4. Inside a DIFFERENT contact's chat room or nested sub-page -> back out cleanly
        val inOtherChat = hasChatComposer(screen) && !inTargetChat
        if (inOtherChat && backRecoveryCount < 3 && (nowMs - lastBackAtMs) > 600L) {
            backRecoveryCount++
            lastBackAtMs = nowMs
            stage = WeChatCallStage.LOCATING_CONTACT
            return WeChatAutomationCommand.PerformBack("返回微信聊天列表")
        }

        // 5. On WeChat main list: try matching contact directly in recent conversation list
        val directContactNode = screen.nodes.firstOrNull { !it.editable && it.matchesName(targetName) }
        if (directContactNode != null) {
            stage = WeChatCallStage.OPENING_PLUS_MENU
            return WeChatAutomationCommand.ClickNode(directContactNode.id, "从最近列表进入：$targetName")
        }

        // 6. Fallback: tap top Search button
        val searchButton = screen.nodes.firstOrNull { it.matchesAnyToken(config.searchButtonTokens) }
        if (searchButton != null) {
            stage = WeChatCallStage.ENTERING_SEARCH_QUERY
            return WeChatAutomationCommand.ClickNode(searchButton.id, "点击微信搜索")
        }

        // 7. If stuck on "发现"/"我" tab without Search button, click bottom "微信" tab or navigate back
        val chatTab = screen.nodes.firstOrNull { it.matchesAnyToken(config.mainChatTabTokens) }
        if (chatTab != null && stage == WeChatCallStage.LOCATING_CONTACT) {
            return WeChatAutomationCommand.ClickNode(chatTab.id, "切换回微信主页")
        }

        if (backRecoveryCount < 3 && (nowMs - lastBackAtMs) > 900L && stage == WeChatCallStage.LOCATING_CONTACT) {
            backRecoveryCount++
            lastBackAtMs = nowMs
            return WeChatAutomationCommand.PerformBack("返回微信主页")
        }

        stage = WeChatCallStage.LOCATING_CONTACT
        return WeChatAutomationCommand.Wait
    }

    private fun hasChatComposer(screen: UiScreenSnapshot): Boolean {
        return screen.nodes.any {
            it.matchesAnyToken(config.moreFunctionsTokens) || it.matchesAnyToken(config.messageInputTokens)
        }
    }

    private fun isInsideChatWithTarget(screen: UiScreenSnapshot, targetName: String): Boolean {
        if (!hasChatComposer(screen)) return false
        return screen.nodes.any { !it.editable && it.matchesName(targetName) }
    }
}
