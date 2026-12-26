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

    /**
     * Matches a local WeChat contact search result row by WeChat ID (e.g., "微信号: zhangsan_88"),
     * while strictly excluding online lookup / "搜一搜" / "查找微信号" rows.
     */
    fun matchesWeChatIdResult(wechatId: String, config: WeChatRuleConfig): Boolean {
        if (editable || wechatId.isBlank()) return false
        val target = wechatId.trim()
        val candidates = listOf(text.trim(), contentDescription.trim()).filter { it.isNotEmpty() }
        if (candidates.isEmpty()) return false

        for (raw in candidates) {
            if (config.searchNonContactBlacklist.any { raw.contains(it, ignoreCase = true) }) {
                continue
            }
            if (raw.equals(target, ignoreCase = true)) {
                return true
            }
            for (prefix in config.wechatIdResultPrefixes) {
                val idx = raw.indexOf(prefix, ignoreCase = true)
                if (idx >= 0) {
                    val valuePart = raw.substring(idx + prefix.length).trim()
                    val idToken = valuePart.split(Regex("[\\s,，;；]+"), limit = 2).firstOrNull().orEmpty()
                    if (idToken.equals(target, ignoreCase = true)) {
                        return true
                    }
                }
            }
        }
        return false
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
    WAITING_FOR_SHORTCUT_CHAT,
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
    val wechatId: String = "",
    val primaryWeChatName: String = "",
    val backupWeChatName: String = "",
    val launchedDirectlyToChat: Boolean = false,
    val callType: CallActionType,
    val startedAtMs: Long
) {
    init {
        require(callType == CallActionType.WECHAT_VIDEO || callType == CallActionType.WECHAT_VOICE) {
            "WeChatCallRequest only accepts WECHAT_VIDEO or WECHAT_VOICE"
        }
    }
}

private data class SearchQueryCandidate(
    val value: String,
    val isWeChatId: Boolean
)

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
 * - Official pinned WeChat shortcut direct chat entry (with settle window to prevent stale-chat misdials)
 * - Unique WeChat ID (微信号) search — immune to nickname/remark changes
 * - Current chat fast path & recent chats list fast path
 * - Stuck sub-page / wrong chat room back-navigation recovery
 * - Search fallback chain: WeChat ID -> Primary WeChat name -> Backup WeChat name
 * - Retry on swallowed "视频通话" click + deterministic timeout circuit breaker
 */
class WeChatCallStateMachine(
    private val config: WeChatRuleConfig = WeChatRuleConfig()
) {
    var stage: WeChatCallStage = WeChatCallStage.IDLE
        private set

    var activeRequest: WeChatCallRequest? = null
        private set

    private var searchQueries: List<SearchQueryCandidate> = emptyList()
    private var currentQueryIndex: Int = 0
    private var openedViaVerifiedSearchResult: Boolean = false
    private var lastSearchTypedAtMs: Long = 0L
    private var lastVideoEntryClickedAtMs: Long = 0L
    private var videoEntryRetryCount: Int = 0
    private var backRecoveryCount: Int = 0
    private var lastBackAtMs: Long = 0L

    fun start(request: WeChatCallRequest) {
        activeRequest = request
        searchQueries = buildSearchCandidates(request)
        currentQueryIndex = 0
        openedViaVerifiedSearchResult = false
        lastSearchTypedAtMs = 0L
        lastVideoEntryClickedAtMs = 0L
        videoEntryRetryCount = 0
        backRecoveryCount = 0
        lastBackAtMs = 0L
        stage = if (request.launchedDirectlyToChat) {
            WeChatCallStage.WAITING_FOR_SHORTCUT_CHAT
        } else {
            WeChatCallStage.WAITING_FOR_WECHAT
        }
    }

    fun reset() {
        activeRequest = null
        searchQueries = emptyList()
        currentQueryIndex = 0
        openedViaVerifiedSearchResult = false
        lastSearchTypedAtMs = 0L
        lastVideoEntryClickedAtMs = 0L
        videoEntryRetryCount = 0
        backRecoveryCount = 0
        lastBackAtMs = 0L
        stage = WeChatCallStage.IDLE
    }

    fun currentTargetName(): String {
        return searchQueries.getOrNull(currentQueryIndex)?.value.orEmpty()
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

        // WeChat 8.0.52+ / 8.0.79 strips its AccessibilityNodeInfo tree to a 1-node empty shell
        // for third-party accessibility services. Never fall back to Search or dispatch blind Back
        // presses when the tree is empty (doing so kicks an already-opened shortcut chat back to Home).
        if (isEmptyWeChatTree(screen)) {
            return WeChatAutomationCommand.Wait
        }

        // Dedicated settle stage when launched via WeChat pinned shortcut:
        // Never act on a stale pre-existing chat room during the initial trampoline window,
        // and never derail into Search while LauncherUI is briefly flashing before ChattingUI opens.
        if (stage == WeChatCallStage.WAITING_FOR_SHORTCUT_CHAT) {
            val elapsedMs = nowMs - req.startedAtMs
            val inChat = hasChatComposer(screen)
            val titleMatchesKnown = matchesKnownNameOnScreen(screen, req)
            if (inChat && (titleMatchesKnown || elapsedMs >= SHORTCUT_SETTLE_MS)) {
                openedViaVerifiedSearchResult = true
                stage = WeChatCallStage.OPENING_PLUS_MENU
                // Fall through immediately to step 2 to click "+"
            } else if (elapsedMs < SHORTCUT_FALLBACK_TIMEOUT_MS) {
                return WeChatAutomationCommand.Wait
            } else if (searchQueries.isNotEmpty()) {
                stage = WeChatCallStage.WAITING_FOR_WECHAT
            } else {
                return WeChatAutomationCommand.Wait
            }
        }

        val currentCandidate = searchQueries.getOrNull(currentQueryIndex)
        if (currentCandidate == null && !openedViaVerifiedSearchResult) {
            stage = WeChatCallStage.FAILED
            return WeChatAutomationCommand.Failed("未设置该亲友的微信号或微信名称")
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
        val inTargetChat = isInsideChatWithTarget(screen, req)
        if (inTargetChat) {
            val videoMenuNode = screen.nodes.firstOrNull { it.matchesAnyToken(config.videoCallMenuTokens) }
            if (stage == WeChatCallStage.CLICKING_VIDEO_ENTRY) {
                // Wait for confirm dialog; retry click if swallowed by panel animation after 1.8s
                if (videoMenuNode != null &&
                    videoEntryRetryCount < MAX_VIDEO_ENTRY_RETRIES &&
                    (nowMs - lastVideoEntryClickedAtMs) >= VIDEO_ENTRY_RETRY_MS
                ) {
                    videoEntryRetryCount++
                    lastVideoEntryClickedAtMs = nowMs
                    return WeChatAutomationCommand.ClickNode(videoMenuNode.id, "重试点击视频通话入口")
                }
                return WeChatAutomationCommand.Wait
            }

            if (videoMenuNode != null) {
                stage = WeChatCallStage.CLICKING_VIDEO_ENTRY
                lastVideoEntryClickedAtMs = nowMs
                videoEntryRetryCount = 0
                return WeChatAutomationCommand.ClickNode(videoMenuNode.id, "点击视频通话入口")
            }

            val plusNode = screen.nodes.firstOrNull { it.matchesAnyToken(config.moreFunctionsTokens) }
            if (plusNode != null) {
                stage = WeChatCallStage.OPENING_PLUS_MENU
                return WeChatAutomationCommand.ClickNode(plusNode.id, "展开聊天更多功能")
            }
            return WeChatAutomationCommand.Wait
        }

        // 2b. If clicking a search result landed on Contact Profile card ("音视频通话" / "发消息")
        if (openedViaVerifiedSearchResult && !hasChatComposer(screen)) {
            val profileCallNode = screen.nodes.firstOrNull { !it.editable && it.matchesAnyToken(config.profileCallTokens) }
            if (stage == WeChatCallStage.CLICKING_VIDEO_ENTRY) {
                if (profileCallNode != null &&
                    videoEntryRetryCount < MAX_VIDEO_ENTRY_RETRIES &&
                    (nowMs - lastVideoEntryClickedAtMs) >= VIDEO_ENTRY_RETRY_MS
                ) {
                    videoEntryRetryCount++
                    lastVideoEntryClickedAtMs = nowMs
                    return WeChatAutomationCommand.ClickNode(profileCallNode.id, "重试点击音视频通话")
                }
                return WeChatAutomationCommand.Wait
            }
            if (profileCallNode != null) {
                stage = WeChatCallStage.CLICKING_VIDEO_ENTRY
                lastVideoEntryClickedAtMs = nowMs
                videoEntryRetryCount = 0
                return WeChatAutomationCommand.ClickNode(profileCallNode.id, "点击资料页音视频通话")
            }
            val sendMsgNode = screen.nodes.firstOrNull { !it.editable && it.matchesAnyToken(config.profileSendMessageTokens) }
            if (sendMsgNode != null) {
                stage = WeChatCallStage.OPENING_PLUS_MENU
                return WeChatAutomationCommand.ClickNode(sendMsgNode.id, "进入亲友聊天界面")
            }
        }

        // 3. On search screen (editable search EditText present while searching)
        val searchInput = screen.nodes.firstOrNull { node ->
            node.editable || config.searchInputClassNames.any { it == node.className }
        }
        if (searchInput != null && currentCandidate != null && (stage == WeChatCallStage.ENTERING_SEARCH_QUERY ||
                stage == WeChatCallStage.SELECTING_SEARCH_RESULT)
        ) {
            val resultNode = findSearchResultNode(screen, searchInput.id, currentCandidate)
            if (resultNode != null) {
                openedViaVerifiedSearchResult = true
                stage = WeChatCallStage.OPENING_PLUS_MENU
                val label = if (currentCandidate.isWeChatId) "微信号 ${currentCandidate.value}" else currentCandidate.value
                return WeChatAutomationCommand.ClickNode(resultNode.id, "点击搜索结果：$label")
            }

            if (searchInput.text.trim() != currentCandidate.value) {
                stage = WeChatCallStage.SELECTING_SEARCH_RESULT
                lastSearchTypedAtMs = nowMs
                val note = if (currentCandidate.isWeChatId) {
                    "按微信号搜索：${currentCandidate.value}"
                } else {
                    "搜索微信联系人：${currentCandidate.value}"
                }
                return WeChatAutomationCommand.InputText(searchInput.id, currentCandidate.value, note)
            }

            if (currentQueryIndex < searchQueries.lastIndex &&
                lastSearchTypedAtMs > 0L && (nowMs - lastSearchTypedAtMs) > 2_500L
            ) {
                currentQueryIndex++
                lastSearchTypedAtMs = nowMs
                val next = searchQueries[currentQueryIndex]
                return WeChatAutomationCommand.InputText(
                    searchInput.id,
                    next.value,
                    "未命中，改用备选名称搜索：${next.value}"
                )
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

        // 5. On WeChat main list: try matching contact directly by known remark/nickname in recent chats
        val knownNames = knownDisplayNames(req)
        if (knownNames.isNotEmpty()) {
            val directContactNode = screen.nodes.firstOrNull { node ->
                !node.editable && knownNames.any { name -> node.matchesName(name) }
            }
            if (directContactNode != null) {
                stage = WeChatCallStage.OPENING_PLUS_MENU
                return WeChatAutomationCommand.ClickNode(directContactNode.id, "从最近列表进入：${directContactNode.text}")
            }
        }

        // 6. Tap top Search button (also primary path when searching by unique WeChat ID)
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

    private fun buildSearchCandidates(req: WeChatCallRequest): List<SearchQueryCandidate> {
        val list = mutableListOf<SearchQueryCandidate>()
        val seen = HashSet<String>()
        fun addIfNew(raw: String, isWeChatId: Boolean) {
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty() && seen.add(trimmed.lowercase())) {
                list.add(SearchQueryCandidate(trimmed, isWeChatId))
            }
        }
        addIfNew(req.wechatId, isWeChatId = true)
        addIfNew(req.primaryWeChatName, isWeChatId = false)
        addIfNew(req.backupWeChatName, isWeChatId = false)
        return list
    }

    private fun knownDisplayNames(req: WeChatCallRequest): List<String> {
        return listOf(req.primaryWeChatName.trim(), req.backupWeChatName.trim()).filter { it.isNotEmpty() }
    }

    private fun matchesKnownNameOnScreen(screen: UiScreenSnapshot, req: WeChatCallRequest): Boolean {
        val names = knownDisplayNames(req)
        if (names.isEmpty()) return false
        return screen.nodes.any { node -> !node.editable && names.any { name -> node.matchesName(name) } }
    }

    private fun findSearchResultNode(
        screen: UiScreenSnapshot,
        searchInputId: Int,
        candidate: SearchQueryCandidate
    ): UiNodeSnapshot? {
        return if (candidate.isWeChatId) {
            screen.nodes.firstOrNull { node ->
                node.id != searchInputId && node.matchesWeChatIdResult(candidate.value, config)
            }
        } else {
            screen.nodes.firstOrNull { node ->
                node.id != searchInputId &&
                    !node.editable &&
                    !config.searchNonContactBlacklist.any {
                        node.text.contains(it, ignoreCase = true) ||
                            node.contentDescription.contains(it, ignoreCase = true)
                    } &&
                    node.matchesName(candidate.value)
            }
        }
    }

    private fun isEmptyWeChatTree(screen: UiScreenSnapshot): Boolean {
        return screen.nodes.size <= 1 && screen.nodes.all {
            it.text.isBlank() && it.contentDescription.isBlank() && !it.clickable && !it.editable
        }
    }

    private fun hasChatComposer(screen: UiScreenSnapshot): Boolean {
        return screen.nodes.any {
            it.matchesAnyToken(config.moreFunctionsTokens) || it.matchesAnyToken(config.messageInputTokens)
        }
    }

    private fun isInsideChatWithTarget(screen: UiScreenSnapshot, req: WeChatCallRequest): Boolean {
        if (!hasChatComposer(screen)) return false
        if (openedViaVerifiedSearchResult) return true
        return matchesKnownNameOnScreen(screen, req)
    }

    companion object {
        internal const val SHORTCUT_SETTLE_MS = 700L
        internal const val SHORTCUT_FALLBACK_TIMEOUT_MS = 3_500L
        internal const val VIDEO_ENTRY_RETRY_MS = 1_800L
        internal const val MAX_VIDEO_ENTRY_RETRIES = 2
    }
}
