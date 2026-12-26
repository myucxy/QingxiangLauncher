package com.qingxiang.launcher.core.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import com.qingxiang.launcher.QingxiangApp
import com.qingxiang.launcher.core.guard.rules.GuardDecision
import com.qingxiang.launcher.core.guard.rules.GuardRuleEngine
import com.qingxiang.launcher.core.wechat.UiNodeSnapshot
import com.qingxiang.launcher.core.wechat.UiScreenSnapshot
import com.qingxiang.launcher.core.wechat.VisualLocateStatus
import com.qingxiang.launcher.core.wechat.WeChatAutomationCommand
import com.qingxiang.launcher.core.wechat.WeChatCallRequest
import com.qingxiang.launcher.core.wechat.WeChatCallStage
import com.qingxiang.launcher.core.wechat.WeChatCallStateMachine
import com.qingxiang.launcher.core.wechat.WeChatRuleConfig
import com.qingxiang.launcher.core.wechat.WeChatVisualCallAndroidHelper
import com.qingxiang.launcher.core.wechat.WeChatVisualCallLocator
import com.qingxiang.launcher.data.db.BlockLogEntity
import com.qingxiang.launcher.data.db.CallActionType
import com.qingxiang.launcher.data.db.FamilyContactEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap

sealed interface WeChatCallUiState {
    data object Idle : WeChatCallUiState
    data class Dialing(val displayName: String, val actionLabel: String, val statusText: String) :
        WeChatCallUiState
    data class Failed(val reason: String) : WeChatCallUiState
}

/**
 * Unified Accessibility Service handling:
 * 1. WeChat one-tap video/voice call automation (semantic state machine + deterministic timeout watchdog)
 * 2. Multi-vendor installer, deceptive download popup, and splash ad blocking
 * 3. Fallback detection for full-screen WeChat incoming call UI voice announcement
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QingxiangAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val evalScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val guardEngine = GuardRuleEngine()
    private val logThrottleMap = ConcurrentHashMap<String, Long>()
    private val pendingEvalChannel = Channel<PendingEvalEvent>(Channel.CONFLATED)

    private data class PendingEvalEvent(
        val pkg: String,
        val className: String,
        val timestampMs: Long
    )

    @Volatile
    private var stateMachine: WeChatCallStateMachine = WeChatCallStateMachine()
    @Volatile
    private var activeRuleConfig: WeChatRuleConfig = WeChatRuleConfig()
    @Volatile
    private var cachedWeChatRuleJson: String = ""
    @Volatile
    private var cachedWeChatRuleConfig: WeChatRuleConfig = WeChatRuleConfig()
    @Volatile
    private var callWatchdogJob: Job? = null
    @Volatile
    private var visualFallbackJob: Job? = null
    @Volatile
    private var activeCallLaunchedViaShortcut: Boolean = false
    @Volatile
    private var lastTraverseTimeMs: Long = 0L
    @Volatile
    private var lastWindowStateKey: String = ""
    @Volatile
    private var lastWindowStateMs: Long = 0L
    @Volatile
    private var weChatIncomingScreenVisible: Boolean = false
    @Volatile
    private var weChatEmptyRootCount: Int = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        evalScope.launch {
            for (item in pendingEvalChannel) {
                runCatching {
                    evaluateCurrentRootWindow(item.pkg, item.className, item.timestampMs)
                }
            }
        }
        scope.launch {
            (applicationContext as? QingxiangApp)?.guardCoordinator?.refreshStatus(probeRoot = false)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val evt = event ?: return
        val pkg = evt.packageName?.toString().orEmpty()
        if (pkg.isBlank()) return

        val isWeChatActive = isWeChatAutomationRunning()
        // Ultra-fast O(1) bail-out on Main thread BEFORE any Binder IPC or background dispatch
        if (!isWeChatActive) {
            if (pkg == packageName || pkg in GuardRuleEngine.NEVER_INTERFERE_PACKAGES) {
                if (weChatIncomingScreenVisible) {
                    weChatIncomingScreenVisible = false
                    (applicationContext as? QingxiangApp)?.incomingCallCoordinator?.onWeChatIncomingScreenDismissed()
                }
                return
            }
            val app = applicationContext as? QingxiangApp ?: return
            if (!app.cachedSettingsLoaded) return
            val settings = app.cachedSettings
            val guard = settings.guard
            val nowCheck = System.currentTimeMillis()
            val isMaintenance = guard.isInMaintenance(nowCheck)
            val needsWeChatIncoming = pkg == WECHAT_PACKAGE &&
                settings.tts.masterEnabled &&
                settings.tts.speakWeChatIncoming
            val needsGuardScan = when {
                pkg == WECHAT_PACKAGE -> false
                isMaintenance -> guard.accessibilitySkipAds
                else -> guard.accessibilityBlockInstaller ||
                    guard.accessibilityBlockDownloadPopup ||
                    guard.accessibilitySkipAds ||
                    guard.customGuardRulesJson.isNotBlank()
            }
            if (!needsWeChatIncoming && !needsGuardScan) return
        }

        val now = System.currentTimeMillis()
        val className = evt.className?.toString().orEmpty()

        // Throttle content-changed & burst window-state-changed events to eliminate app-launch CPU/Binder overhead
        if (evt.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val minGapMs = if (isWeChatActive) 180L else 550L
            if (now - lastTraverseTimeMs < minGapMs) return
        } else if (evt.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !isWeChatActive) {
            val key = "$pkg|$className"
            if (key == lastWindowStateKey && (now - lastWindowStateMs) < 120L) return
            lastWindowStateKey = key
            lastWindowStateMs = now
        }
        lastTraverseTimeMs = now

        // Offload AccessibilityNodeInfo tree traversal off the Main UI Thread (CONFLATED drops stale backlog)
        pendingEvalChannel.trySend(PendingEvalEvent(pkg, className, now))
    }

    private fun evaluateCurrentRootWindow(
        pkg: String,
        className: String,
        now: Long,
        preFetchedRoot: AccessibilityNodeInfo? = null
    ) {
        val root = preFetchedRoot ?: findBestRootForPackage(pkg)
        if (root == null) {
            if (isWeChatAutomationRunning() && pkg == activeRuleConfig.wechatPackage) {
                weChatEmptyRootCount++
                Log.w(TAG, "WeChat window returned null root (count=$weChatEmptyRootCount)")
            }
            return
        }
        val resolvedPkg = root.packageName?.toString()?.takeIf { it.isNotBlank() } ?: pkg
        val nodeRefs = HashMap<Int, AccessibilityNodeInfo>(128)
        try {
            val snapshot = buildSnapshot(resolvedPkg, className, root, nodeRefs)

            // 1. Active WeChat outgoing call automation takes priority
            if (isWeChatAutomationRunning()) {
                if (visualFallbackJob?.isActive == true) return
                if (resolvedPkg == activeRuleConfig.wechatPackage && snapshot.nodes.size <= 1) {
                    weChatEmptyRootCount++
                    Log.w(TAG, "WeChat window returned empty accessibility tree (count=$weChatEmptyRootCount)")
                } else {
                    weChatEmptyRootCount = 0
                }
                handleWeChatAutomation(stateMachine, snapshot, nodeRefs, now)
                return
            }

            // 2. Fallback WeChat incoming call screen announcement
            if (resolvedPkg == WECHAT_PACKAGE) {
                handleWeChatIncomingFallback(snapshot)
            } else if (weChatIncomingScreenVisible) {
                weChatIncomingScreenVisible = false
                (applicationContext as? QingxiangApp)?.incomingCallCoordinator?.onWeChatIncomingScreenDismissed()
            }

            // 3. Guard Engine: block illegal installers, deceptive downloads, and splash ads
            handleGuardEvaluation(snapshot, nodeRefs, now)
        } finally {
            recycleNodes(root, nodeRefs)
        }
    }

    /**
     * Prefers focused/active foreground application windows (so dialogs like WeChat's
     * Video/Voice confirm sheet win over background chat windows), falling back to highest-layer
     * populated windows when rootInActiveWindow is empty during transitions.
     */
    private fun findBestRootForPackage(targetPkg: String): AccessibilityNodeInfo? {
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        if (activeRoot != null && activeRoot.childCount > 0 &&
            (targetPkg.isBlank() || activeRoot.packageName?.toString() == targetPkg)
        ) {
            return activeRoot
        }

        // Only perform multi-window Binder scan during active WeChat call automation
        if (!isWeChatAutomationRunning()) {
            return activeRoot
        }

        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        var bestCandidate: AccessibilityNodeInfo? = null
        var bestScore = Long.MIN_VALUE

        for (win in allWindows) {
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val candidateRoot = runCatching { win.root }.getOrNull() ?: continue
            val candidatePkg = candidateRoot.packageName?.toString().orEmpty()
            val matchesPkg = targetPkg.isBlank() || candidatePkg == targetPkg
            val count = candidateRoot.childCount
            if (matchesPkg && count > 0) {
                val focusBonus = if (win.isFocused || win.isActive) 1_000_000L else 0L
                val layerBonus = win.layer.toLong() * 10_000L
                val score = focusBonus + layerBonus + count.coerceAtMost(9_999)
                if (score > bestScore) {
                    bestCandidate?.let { if (it !== activeRoot) safeRecycle(it) }
                    bestCandidate = candidateRoot
                    bestScore = score
                    continue
                }
            }
            if (candidateRoot !== activeRoot) safeRecycle(candidateRoot)
        }

        if (bestCandidate != null) {
            if (activeRoot != null && activeRoot !== bestCandidate) safeRecycle(activeRoot)
            return bestCandidate
        }
        return activeRoot
    }

    private fun isWeChatAutomationRunning(): Boolean {
        val st = stateMachine.stage
        return st != WeChatCallStage.IDLE && st != WeChatCallStage.COMPLETED && st != WeChatCallStage.FAILED
    }

    private fun handleWeChatAutomation(
        sm: WeChatCallStateMachine,
        snapshot: UiScreenSnapshot,
        nodeRefs: Map<Int, AccessibilityNodeInfo>,
        now: Long
    ) {
        val cmd = sm.onScreenUpdated(snapshot, now)
        Log.i(TAG, "pkg=${snapshot.packageName} nodes=${snapshot.nodes.size} stage=${sm.stage} cmd=${cmd.javaClass.simpleName}")
        when (cmd) {
            is WeChatAutomationCommand.ClickNode -> {
                val targetNode = nodeRefs[cmd.nodeId]
                if (targetNode != null) {
                    clickNodeOrClickableParent(targetNode)
                }
                val req = sm.activeRequest
                if (req != null) {
                    if (sm.stage == WeChatCallStage.COMPLETED) {
                        finishWeChatAutomationSuccess()
                    } else {
                        _weChatCallState.value = WeChatCallUiState.Dialing(
                            displayName = req.displayName,
                            actionLabel = req.callType.label,
                            statusText = cmd.note
                        )
                    }
                }
            }

            is WeChatAutomationCommand.InputText -> {
                val targetNode = nodeRefs[cmd.nodeId]
                if (targetNode != null) {
                    targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    val args = Bundle().apply {
                        putCharSequence(
                            AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                            cmd.text
                        )
                    }
                    targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                }
                sm.activeRequest?.let { req ->
                    _weChatCallState.value = WeChatCallUiState.Dialing(
                        displayName = req.displayName,
                        actionLabel = req.callType.label,
                        statusText = cmd.note
                    )
                }
            }

            is WeChatAutomationCommand.PerformBack -> {
                performGlobalAction(GLOBAL_ACTION_BACK)
                sm.activeRequest?.let { req ->
                    _weChatCallState.value = WeChatCallUiState.Dialing(
                        displayName = req.displayName,
                        actionLabel = req.callType.label,
                        statusText = cmd.note
                    )
                }
            }

            is WeChatAutomationCommand.Completed -> finishWeChatAutomationSuccess()
            is WeChatAutomationCommand.Failed -> finishWeChatAutomationFailed(cmd.reason)
            WeChatAutomationCommand.Wait -> Unit
        }
    }

    private fun finishWeChatAutomationSuccess(cancelVisualJob: Boolean = true) {
        callWatchdogJob?.cancel()
        callWatchdogJob = null
        if (cancelVisualJob) {
            visualFallbackJob?.cancel()
        }
        visualFallbackJob = null
        activeCallLaunchedViaShortcut = false
        stateMachine.reset()
        _weChatCallState.value = WeChatCallUiState.Idle
    }

    private fun finishWeChatAutomationFailed(reason: String, cancelVisualJob: Boolean = true) {
        callWatchdogJob?.cancel()
        callWatchdogJob = null
        if (cancelVisualJob) {
            visualFallbackJob?.cancel()
        }
        visualFallbackJob = null
        activeCallLaunchedViaShortcut = false
        stateMachine.reset()
        _weChatCallState.value = WeChatCallUiState.Failed(reason)
        val app = applicationContext as? QingxiangApp ?: return
        val ttsPrefs = app.cachedSettings.tts
        if (ttsPrefs.masterEnabled) {
            app.ttsManager.speakImmediate(reason, ttsPrefs.speechRate)
        }
    }

    private fun handleWeChatIncomingFallback(snapshot: UiScreenSnapshot) {
        val app = applicationContext as? QingxiangApp ?: return
        val rawJson = app.cachedSettings.guard.customWeChatRuleJson
        val ruleCfg = if (rawJson == cachedWeChatRuleJson) {
            cachedWeChatRuleConfig
        } else {
            WeChatRuleConfig.fromJsonOrDefault(rawJson).also {
                cachedWeChatRuleJson = rawJson
                cachedWeChatRuleConfig = it
            }
        }
        val combinedText = snapshot.nodes.joinToString(" ") { "${it.text} ${it.contentDescription}" }
        val isIncomingUi = ruleCfg.incomingCallTokens.any { combinedText.contains(it, ignoreCase = true) }

        if (!isIncomingUi) {
            if (weChatIncomingScreenVisible) {
                weChatIncomingScreenVisible = false
                app.incomingCallCoordinator.onWeChatIncomingScreenDismissed()
            }
            return
        }

        weChatIncomingScreenVisible = true
        val candidateTitle = snapshot.nodes.firstOrNull { node ->
            val t = node.text.trim()
            t.length in 1..20 &&
                !t.matches(TIME_OR_NUMBER_ONLY_REGEX) &&
                !t.contains("邀请") &&
                !t.contains("接听") &&
                !t.contains("挂断") &&
                !t.contains("切到语音") &&
                !t.contains("视频通话") &&
                !t.contains("语音通话") &&
                !t.contains("静音") &&
                !t.contains("免提")
        }?.text

        app.incomingCallCoordinator.onWeChatIncomingScreenDetected(candidateTitle, combinedText)
    }

    private fun handleGuardEvaluation(
        snapshot: UiScreenSnapshot,
        nodeRefs: Map<Int, AccessibilityNodeInfo>,
        now: Long
    ) {
        val app = applicationContext as? QingxiangApp ?: return
        val settings = app.cachedSettings
        val guardSettings = settings.guard
        val isMaintenance = guardSettings.isInMaintenance(now)

        val decision = guardEngine.evaluate(
            screen = snapshot,
            settings = guardSettings,
            isMaintenanceMode = isMaintenance,
            isWeChatAutomationActive = isWeChatAutomationRunning()
        )

        when (decision) {
            GuardDecision.Allow -> Unit
            is GuardDecision.ClickNode -> {
                nodeRefs[decision.nodeId]?.let { clickNodeOrClickableParent(it) }
                recordBlockLog(app, snapshot.packageName, decision.ruleId, decision.reason, "自动点击取消/跳过", now)
            }

            is GuardDecision.PerformBack -> {
                performGlobalAction(GLOBAL_ACTION_BACK)
                recordBlockLog(app, snapshot.packageName, decision.ruleId, decision.reason, "自动返回拦截", now)
            }
        }
    }

    private fun recordBlockLog(
        app: QingxiangApp,
        pkg: String,
        ruleId: String,
        reason: String,
        action: String,
        now: Long
    ) {
        val key = "$pkg:$ruleId"
        val prev = logThrottleMap[key] ?: 0L
        if (now - prev < 3_000L) return
        logThrottleMap[key] = now

        scope.launch {
            val label = runCatching {
                val ai = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    packageManager.getApplicationInfo(pkg, 0)
                }
                packageManager.getApplicationLabel(ai).toString()
            }.getOrDefault(pkg)

            app.database.blockLogDao().insert(
                BlockLogEntity(
                    timestamp = now,
                    packageName = pkg,
                    appLabel = label,
                    ruleId = ruleId,
                    reason = reason,
                    actionTaken = action
                )
            )
            app.database.blockLogDao().trimOld(500)
        }
    }

    fun startWeChatCall(
        contact: FamilyContactEntity,
        actionType: CallActionType,
        ruleConfig: WeChatRuleConfig
    ): Boolean {
        val hasShortcut = contact.wechatShortcutId.isNotBlank()
        val wechatId = contact.wechatId.trim()
        val primaryName = contact.wechatSearchName.trim().ifBlank {
            if (!hasShortcut && wechatId.isBlank()) contact.displayName.trim() else ""
        }
        val backupName = contact.wechatBackupName.trim()
        if (!hasShortcut && wechatId.isBlank() && primaryName.isBlank() && backupName.isBlank()) {
            _weChatCallState.value = WeChatCallUiState.Failed("请先在子女后台填写该亲友的微信号或微信名称")
            return false
        }

        val fallbackLaunchIntent = packageManager.getLaunchIntentForPackage(ruleConfig.wechatPackage)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (!hasShortcut && fallbackLaunchIntent == null) {
            _weChatCallState.value = WeChatCallUiState.Failed("未检测到微信，请先安装微信")
            return false
        }

        // Prepare and arm stateMachine BEFORE launching WeChat so early accessibility events are never missed
        callWatchdogJob?.cancel()
        visualFallbackJob?.cancel()
        visualFallbackJob = null
        activeRuleConfig = ruleConfig
        weChatEmptyRootCount = 0
        val app = applicationContext as? QingxiangApp
        val machine = WeChatCallStateMachine(ruleConfig)
        val startedAt = System.currentTimeMillis()
        machine.start(
            WeChatCallRequest(
                displayName = contact.displayName,
                wechatId = wechatId,
                primaryWeChatName = primaryName,
                backupWeChatName = backupName,
                launchedDirectlyToChat = hasShortcut,
                callType = actionType,
                startedAtMs = startedAt
            )
        )
        stateMachine = machine

        val shortcutLaunched = if (hasShortcut && app != null) {
            app.weChatDirectIntentHelper.launchPinnedWeChatShortcut(contact.wechatShortcutId)
        } else {
            false
        }
        activeCallLaunchedViaShortcut = shortcutLaunched

        if (!shortcutLaunched) {
            if (fallbackLaunchIntent == null) {
                stateMachine.reset()
                _weChatCallState.value = WeChatCallUiState.Failed("未检测到微信，请先安装微信")
                return false
            }
            if (hasShortcut) {
                // Re-arm cleanly in standard search mode if pinned shortcut failed to launch
                machine.start(
                    WeChatCallRequest(
                        displayName = contact.displayName,
                        wechatId = wechatId,
                        primaryWeChatName = primaryName.ifBlank { contact.displayName.trim() },
                        backupWeChatName = backupName,
                        launchedDirectlyToChat = false,
                        callType = actionType,
                        startedAtMs = startedAt
                    )
                )
            }
            val started = runCatching {
                startActivity(fallbackLaunchIntent)
                true
            }.getOrDefault(false)
            if (!started) {
                finishWeChatAutomationFailed("打开微信失败，请检查权限")
                return false
            }
        }

        _weChatCallState.value = WeChatCallUiState.Dialing(
            displayName = contact.displayName,
            actionLabel = actionType.label,
            statusText = if (shortcutLaunched) "已直达亲友聊天页，正在发起通话..." else "正在打开微信..."
        )

        // Deterministic watchdog: ticks every 0.7s so settle window, retry, visual fallback, and timeout work even with 0 UI events
        callWatchdogJob = mainScope.launch {
            while (isActive && isWeChatAutomationRunning()) {
                delay(700L)
                if (!isWeChatAutomationRunning()) break
                val now = System.currentTimeMillis()
                val req = stateMachine.activeRequest ?: break
                if (now - req.startedAtMs > ruleConfig.callTimeoutMs) {
                    val reason = if (weChatEmptyRootCount >= 2) {
                        if (activeCallLaunchedViaShortcut) {
                            "已进入聊天窗口，请点击右下角加号发起${req.callType.label}"
                        } else {
                            "当前微信版本隐藏了无障碍界面，建议在微信聊天页点“添加到桌面”快捷方式后再拨打"
                        }
                    } else {
                        "打开微信超时，请确认微信号或备注名填写正确"
                    }
                    finishWeChatAutomationFailed(reason)
                    break
                }

                // When WeChat 8.0.52+ / 8.0.79 strips its accessibility tree on a pinned shortcut chat,
                // seamlessly switch to official Android 11+ takeScreenshot() + same-font visual locator.
                if (activeCallLaunchedViaShortcut &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    weChatEmptyRootCount >= 2 &&
                    (now - req.startedAtMs) >= 900L &&
                    visualFallbackJob == null
                ) {
                    visualFallbackJob = scope.launch(Dispatchers.Default) {
                        runWeChatVisualCallSequence(req, ruleConfig)
                    }
                    continue
                }

                // Avoid fighting with the active visual locator sequence
                if (visualFallbackJob?.isActive == true) continue

                val bestRoot = findBestRootForPackage(ruleConfig.wechatPackage)
                if (bestRoot == null) {
                    evaluateCurrentRootWindow(ruleConfig.wechatPackage, "", now, preFetchedRoot = null)
                } else {
                    val activePkg = bestRoot.packageName?.toString().orEmpty()
                    if (activePkg == ruleConfig.wechatPackage) {
                        evaluateCurrentRootWindow(activePkg, "", now, preFetchedRoot = bestRoot)
                    } else {
                        safeRecycle(bestRoot)
                    }
                }
            }
        }
        return true
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun runWeChatVisualCallSequence(
        req: WeChatCallRequest,
        ruleConfig: WeChatRuleConfig
    ) {
        Log.i(TAG, "Starting visual fallback for shortcut chat (${req.callType.name})")
        _weChatCallState.value = WeChatCallUiState.Dialing(
            displayName = req.displayName,
            actionLabel = req.callType.label,
            statusText = "正在自动定位聊天通话入口..."
        )

        val templates = WeChatVisualCallAndroidHelper.getOrBuildTemplates(this)
        val rawDensity = resources.displayMetrics.density

        // Phase 1: Locate bottom-right "+" button in ChattingUI (up to 2 attempts for transition settle)
        var chatShot = WeChatVisualCallAndroidHelper.captureScreenFrame(this)
        if (chatShot == null) {
            Log.w(TAG, "Visual fallback failed: takeScreenshot returned null at Phase 1")
            withContext(Dispatchers.Main.immediate) {
                finishWeChatAutomationFailed(
                    "已进入聊天窗口，请点击右下角加号发起${req.callType.label}",
                    cancelVisualJob = false
                )
            }
            return
        }

        var effDensity = rawDensity / chatShot.subsample.toFloat()
        var appBottomScaled = WeChatVisualCallAndroidHelper.getAppWindowBottomPx(this, chatShot.fullHeight) / chatShot.subsample
        var plusRes = WeChatVisualCallLocator.findChatPlusButton(chatShot.frame, appBottomScaled, effDensity)
        Log.i(TAG, "Visual Phase 1a: status=${plusRes.status} note=${plusRes.debugNote}")

        if (plusRes.status == VisualLocateStatus.NOT_CHAT_SCREEN && isWeChatAutomationRunning()) {
            delay(500L)
            val retryShot = WeChatVisualCallAndroidHelper.captureScreenFrame(this)
            if (retryShot != null) {
                chatShot = retryShot
                effDensity = rawDensity / chatShot.subsample.toFloat()
                appBottomScaled = WeChatVisualCallAndroidHelper.getAppWindowBottomPx(this, chatShot.fullHeight) / chatShot.subsample
                plusRes = WeChatVisualCallLocator.findChatPlusButton(chatShot.frame, appBottomScaled, effDensity)
                Log.i(TAG, "Visual Phase 1b: status=${plusRes.status} note=${plusRes.debugNote}")
            }
        }

        if (plusRes.status == VisualLocateStatus.DRAFT_SEND_BUTTON_PRESENT) {
            withContext(Dispatchers.Main.immediate) {
                finishWeChatAutomationFailed(
                    "聊天框有未发送文字，请清空后或手动发起${req.callType.label}",
                    cancelVisualJob = false
                )
            }
            return
        }

        if (plusRes.status != VisualLocateStatus.FOUND || !isWeChatStillForeground(ruleConfig.wechatPackage)) {
            Log.w(TAG, "Visual Phase 1 aborted: status=${plusRes.status}")
            withContext(Dispatchers.Main.immediate) {
                finishWeChatAutomationFailed(
                    "已进入聊天窗口，请点击右下角加号发起${req.callType.label}",
                    cancelVisualJob = false
                )
            }
            return
        }

        val tappedPlus = dispatchSingleTap(plusRes.x * chatShot.subsample, plusRes.y * chatShot.subsample)
        if (!tappedPlus || !isWeChatAutomationRunning()) {
            withContext(Dispatchers.Main.immediate) {
                finishWeChatAutomationFailed("已进入聊天窗口，请点击右下角加号发起通话", cancelVisualJob = false)
            }
            return
        }

        // Phase 2: Wait for AppPanel to expand and locate "视频通话" tile
        _weChatCallState.value = WeChatCallUiState.Dialing(
            displayName = req.displayName,
            actionLabel = req.callType.label,
            statusText = "正在定位微信视频通话按钮..."
        )
        delay(620L)
        if (!isWeChatAutomationRunning()) return
        if (!isWeChatStillForeground(ruleConfig.wechatPackage)) {
            withContext(Dispatchers.Main.immediate) { cancelActiveWeChatCall() }
            return
        }

        var panelShot = WeChatVisualCallAndroidHelper.captureScreenFrame(this)
        if (panelShot == null) {
            withContext(Dispatchers.Main.immediate) {
                finishWeChatAutomationFailed("已展开功能栏，请点击视频通话", cancelVisualJob = false)
            }
            return
        }
        var videoTileRes = WeChatVisualCallLocator.findAppPanelVideoCall(
            before = chatShot.frame,
            after = panelShot.frame,
            templates = templates,
            appBottomPx = appBottomScaled,
            density = effDensity
        )
        Log.i(TAG, "Visual Phase 2a: status=${videoTileRes.status} note=${videoTileRes.debugNote}")

        if (videoTileRes.status != VisualLocateStatus.FOUND && isWeChatAutomationRunning()) {
            delay(480L)
            val retryPanel = WeChatVisualCallAndroidHelper.captureScreenFrame(this)
            if (retryPanel != null) {
                panelShot = retryPanel
                videoTileRes = WeChatVisualCallLocator.findAppPanelVideoCall(
                    before = chatShot.frame,
                    after = panelShot.frame,
                    templates = templates,
                    appBottomPx = appBottomScaled,
                    density = effDensity
                )
                Log.i(TAG, "Visual Phase 2b: status=${videoTileRes.status} note=${videoTileRes.debugNote}")
            }
        }

        if (videoTileRes.status != VisualLocateStatus.FOUND || !isWeChatStillForeground(ruleConfig.wechatPackage)) {
            Log.w(TAG, "Visual Phase 2 aborted: status=${videoTileRes.status} note=${videoTileRes.debugNote}")
            withContext(Dispatchers.Main.immediate) {
                val msg = if (videoTileRes.status == VisualLocateStatus.VIDEO_ENTRY_NOT_FOUND) {
                    "当前聊天未找到视频通话入口，请确认不是本机微信号或群聊"
                } else {
                    "已进入聊天窗口，请点击右下角加号发起${req.callType.label}"
                }
                finishWeChatAutomationFailed(msg, cancelVisualJob = false)
            }
            return
        }

        val tappedVideoEntry = dispatchSingleTap(
            videoTileRes.x * panelShot.subsample,
            videoTileRes.y * panelShot.subsample
        )
        if (!tappedVideoEntry || !isWeChatAutomationRunning()) {
            withContext(Dispatchers.Main.immediate) {
                finishWeChatAutomationFailed("请点击视频通话发起通话", cancelVisualJob = false)
            }
            return
        }

        // Phase 3: Wait for Bottom Action Sheet ("视频通话" / "语音通话" / "取消") and tap exact mode
        _weChatCallState.value = WeChatCallUiState.Dialing(
            displayName = req.displayName,
            actionLabel = req.callType.label,
            statusText = "正在确认发起${req.callType.label}..."
        )
        delay(520L)
        if (!isWeChatAutomationRunning()) return
        if (!isWeChatStillForeground(ruleConfig.wechatPackage)) {
            withContext(Dispatchers.Main.immediate) { cancelActiveWeChatCall() }
            return
        }

        var sheetShot = WeChatVisualCallAndroidHelper.captureScreenFrame(this)
        if (sheetShot == null) {
            withContext(Dispatchers.Main.immediate) {
                finishWeChatAutomationFailed("请点击${req.callType.label}", cancelVisualJob = false)
            }
            return
        }
        var optionRes = WeChatVisualCallLocator.findBottomSheetCallOption(
            before = panelShot.frame,
            after = sheetShot.frame,
            actionType = req.callType,
            templates = templates,
            appBottomPx = appBottomScaled,
            density = effDensity
        )
        Log.i(TAG, "Visual Phase 3a: status=${optionRes.status} note=${optionRes.debugNote}")

        if (optionRes.status != VisualLocateStatus.FOUND && isWeChatAutomationRunning()) {
            delay(480L)
            val retrySheet = WeChatVisualCallAndroidHelper.captureScreenFrame(this)
            if (retrySheet != null) {
                sheetShot = retrySheet
                optionRes = WeChatVisualCallLocator.findBottomSheetCallOption(
                    before = panelShot.frame,
                    after = sheetShot.frame,
                    actionType = req.callType,
                    templates = templates,
                    appBottomPx = appBottomScaled,
                    density = effDensity
                )
                Log.i(TAG, "Visual Phase 3b: status=${optionRes.status} note=${optionRes.debugNote}")
            }
        }

        if (optionRes.status != VisualLocateStatus.FOUND || !isWeChatStillForeground(ruleConfig.wechatPackage)) {
            Log.w(TAG, "Visual Phase 3 aborted: status=${optionRes.status} note=${optionRes.debugNote}")
            withContext(Dispatchers.Main.immediate) {
                finishWeChatAutomationFailed("请手动点击屏幕中的${req.callType.label}", cancelVisualJob = false)
            }
            return
        }

        val tappedOption = dispatchSingleTap(
            optionRes.x * sheetShot.subsample,
            optionRes.y * sheetShot.subsample
        )
        Log.i(TAG, "Visual Phase 3 tap result=$tappedOption")
        withContext(Dispatchers.Main.immediate) {
            if (tappedOption) {
                finishWeChatAutomationSuccess(cancelVisualJob = false)
            } else {
                finishWeChatAutomationFailed("请手动点击屏幕中的${req.callType.label}", cancelVisualJob = false)
            }
        }
    }

    private fun isWeChatStillForeground(wechatPackage: String): Boolean {
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        if (activeRoot != null) {
            val pkg = activeRoot.packageName?.toString().orEmpty()
            safeRecycle(activeRoot)
            if (pkg == wechatPackage) return true
        }
        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        for (win in allWindows) {
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            if (!win.isFocused && !win.isActive) continue
            val root = runCatching { win.root }.getOrNull() ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            safeRecycle(root)
            if (pkg == wechatPackage) return true
        }
        return false
    }

    private suspend fun dispatchSingleTap(x: Float, y: Float): Boolean {
        val dm = resources.displayMetrics
        val safeX = x.coerceIn(1f, (dm.widthPixels - 2).coerceAtLeast(1).toFloat())
        val safeY = y.coerceIn(1f, (dm.heightPixels - 2).coerceAtLeast(1).toFloat())
        return withContext(Dispatchers.Main.immediate) {
            withTimeoutOrNull(1_200L) {
                suspendCancellableCoroutine { cont ->
                    val path = Path().apply { moveTo(safeX, safeY) }
                    val stroke = GestureDescription.StrokeDescription(path, 0L, 55L)
                    val gesture = GestureDescription.Builder().addStroke(stroke).build()
                    val dispatched = runCatching {
                        dispatchGesture(
                            gesture,
                            object : GestureResultCallback() {
                                override fun onCompleted(gestureDescription: GestureDescription?) {
                                    if (cont.isActive) cont.resume(true)
                                }

                                override fun onCancelled(gestureDescription: GestureDescription?) {
                                    if (cont.isActive) cont.resume(false)
                                }
                            },
                            null
                        )
                    }.getOrDefault(false)
                    if (!dispatched && cont.isActive) {
                        cont.resume(false)
                    }
                }
            } ?: false
        }
    }

    fun cancelActiveWeChatCall() {
        callWatchdogJob?.cancel()
        callWatchdogJob = null
        visualFallbackJob?.cancel()
        visualFallbackJob = null
        activeCallLaunchedViaShortcut = false
        stateMachine.reset()
        _weChatCallState.value = WeChatCallUiState.Idle
    }

    private fun buildSnapshot(
        packageName: String,
        className: String,
        root: AccessibilityNodeInfo,
        nodeRefs: MutableMap<Int, AccessibilityNodeInfo>
    ): UiScreenSnapshot {
        val nodes = ArrayList<UiNodeSnapshot>(96)
        var nextId = 1

        fun traverse(node: AccessibilityNodeInfo, depth: Int) {
            val id = nextId++
            nodeRefs[id] = node
            nodes.add(
                UiNodeSnapshot(
                    id = id,
                    text = node.text?.toString().orEmpty(),
                    contentDescription = node.contentDescription?.toString().orEmpty(),
                    className = node.className?.toString().orEmpty(),
                    viewIdResourceName = "",
                    clickable = node.isClickable,
                    editable = node.isEditable
                )
            )
            // Check limits BEFORE calling getChild(i) so we never leak unreferenced AccessibilityNodeInfo instances
            if (depth >= 24 || nextId >= 280) return
            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (nextId >= 280) break
                val child = node.getChild(i) ?: continue
                traverse(child, depth + 1)
            }
        }

        traverse(root, 0)
        return UiScreenSnapshot(packageName = packageName, className = className, nodes = nodes)
    }

    private fun clickNodeOrClickableParent(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        var parent = node.parent
        var hops = 0
        while (parent != null && hops < 5) {
            val clicked = parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            val nextParent = parent.parent
            safeRecycle(parent)
            if (clicked) {
                if (nextParent != null) safeRecycle(nextParent)
                return true
            }
            parent = nextParent
            hops++
        }
        if (parent != null) safeRecycle(parent)
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun recycleNodes(root: AccessibilityNodeInfo, nodeRefs: Map<Int, AccessibilityNodeInfo>) {
        // Android 14+ (API 34) deprecated recycling and manages AccessibilityNodeInfo lifecycle automatically
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val seen = Collections.newSetFromMap(IdentityHashMap<AccessibilityNodeInfo, Boolean>(nodeRefs.size + 1))
        for (node in nodeRefs.values) {
            if (seen.add(node)) {
                safeRecycle(node)
            }
        }
        if (seen.add(root)) {
            safeRecycle(root)
        }
    }

    private fun safeRecycle(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            runCatching { node.recycle() }
        }
    }

    override fun onInterrupt() {
        cancelActiveWeChatCall()
    }

    override fun onDestroy() {
        // Always reset static dialing overlay state so HomeScreen can never remain permanently blocked
        cancelActiveWeChatCall()
        pendingEvalChannel.close()
        if (instance === this) instance = null
        scope.cancel()
        evalScope.cancel()
        mainScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "QingxiangWeChat"
        const val WECHAT_PACKAGE = "com.tencent.mm"
        private val TIME_OR_NUMBER_ONLY_REGEX = Regex("^[0-9:：\\s%-]+$")

        @Volatile
        var instance: QingxiangAccessibilityService? = null
            private set

        private val _weChatCallState = MutableStateFlow<WeChatCallUiState>(WeChatCallUiState.Idle)
        val weChatCallState: StateFlow<WeChatCallUiState> = _weChatCallState.asStateFlow()

        fun dismissWeChatCallFeedback() {
            _weChatCallState.value = WeChatCallUiState.Idle
        }
    }
}
