package com.qingxiang.launcher.ui

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.qingxiang.launcher.BuildConfig
import com.qingxiang.launcher.QingxiangApp
import com.qingxiang.launcher.core.accessibility.QingxiangAccessibilityService
import com.qingxiang.launcher.core.accessibility.WeChatCallUiState
import com.qingxiang.launcher.core.guard.GuardStatusSnapshot
import com.qingxiang.launcher.core.guard.rules.GuardRuleEngine
import com.qingxiang.launcher.core.rom.LunarisOptimizationOptions
import com.qingxiang.launcher.core.rom.LunarisSystemBackup
import com.qingxiang.launcher.core.rom.RomHelper
import com.qingxiang.launcher.core.tts.BundledTtsPolicy
import com.qingxiang.launcher.core.tts.BundledTtsStatus
import com.qingxiang.launcher.core.tts.BundledTtsWorkState
import com.qingxiang.launcher.core.tts.NightDndPolicy
import com.qingxiang.launcher.core.tts.TtsEngineStatus
import com.qingxiang.launcher.core.tts.TtsInstallerLaunchResult
import com.qingxiang.launcher.core.tts.TtsManager
import com.qingxiang.launcher.core.update.InstallLaunchResult
import com.qingxiang.launcher.core.update.ManualUpdateUiState
import com.qingxiang.launcher.core.update.RemoteReleaseInfo
import com.qingxiang.launcher.core.wechat.PickedSystemContact
import com.qingxiang.launcher.core.wechat.WeChatRuleConfig
import com.qingxiang.launcher.data.db.BlockLogEntity
import com.qingxiang.launcher.data.db.CallActionType
import com.qingxiang.launcher.data.db.FamilyContactEntity
import com.qingxiang.launcher.data.db.WhitelistAppEntity
import com.qingxiang.launcher.data.prefs.CardInteractionMode
import com.qingxiang.launcher.data.prefs.ClockFormatMode
import com.qingxiang.launcher.data.prefs.FontScaleLevel
import com.qingxiang.launcher.data.prefs.HomeScrollDirection
import com.qingxiang.launcher.data.prefs.HomeSectionOrder
import com.qingxiang.launcher.data.prefs.LauncherSettings
import com.qingxiang.launcher.data.prefs.PinVerifyResult
import com.qingxiang.launcher.data.prefs.ThemeMode
import com.qingxiang.launcher.data.prefs.TtsSettings
import com.qingxiang.launcher.data.repo.BackupCodec
import com.qingxiang.launcher.data.repo.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app: QingxiangApp = application as QingxiangApp
    private val db = app.database
    private val settingsRepo = app.settingsRepository

    /** Nullable initial state eliminates SetupWizard flash during DataStore cold boot. */
    val settings: StateFlow<LauncherSettings?> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val contacts: StateFlow<List<FamilyContactEntity>> = db.familyContactDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val pendingContacts: StateFlow<List<FamilyContactEntity>> = db.familyContactDao().observePending()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val pinnedApps: StateFlow<List<WhitelistAppEntity>> = db.whitelistAppDao().observePinned()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val blockLogs: StateFlow<List<BlockLogEntity>> = db.blockLogDao().observeRecent(200)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val guardStatus: StateFlow<GuardStatusSnapshot> = app.guardCoordinator.status
    val ttsEngineStatus: StateFlow<TtsEngineStatus> = app.ttsManager.engineStatus
    val bundledTtsStatus: StateFlow<BundledTtsStatus> = app.bundledTtsManager.status
    val bundledTtsWorkState: StateFlow<BundledTtsWorkState> = app.bundledTtsManager.workState
    val weChatCallState: StateFlow<WeChatCallUiState> = QingxiangAccessibilityService.weChatCallState

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _appIcons = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val appIcons: StateFlow<Map<String, ImageBitmap>> = _appIcons.asStateFlow()

    private val _maintenanceRemainingSec = MutableStateFlow(0L)
    val maintenanceRemainingSec: StateFlow<Long> = _maintenanceRemainingSec.asStateFlow()

    private val _manualUpdateState = MutableStateFlow<ManualUpdateUiState>(ManualUpdateUiState.Idle)
    val manualUpdateState: StateFlow<ManualUpdateUiState> = _manualUpdateState.asStateFlow()

    val installedCertFingerprint: String by lazy {
        app.manualUpdateManager.getInstalledSigningCertShortFingerprint()
    }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val ttsActionMutex = Mutex()
    private val ttsRefreshMutex = Mutex()
    private var hasInitialTtsStatusRefresh = false
    private var lastGuardRefreshElapsedMs: Long = 0L

    init {
        // Reactive maintenance countdown: sleeps completely (0% CPU) when maintenance mode is inactive
        viewModelScope.launch {
            settings
                .map { it?.guard?.maintenanceUntilEpochMs ?: 0L }
                .distinctUntilChanged()
                .collectLatest { untilEpochMs ->
                    if (untilEpochMs <= 0L) {
                        _maintenanceRemainingSec.value = 0L
                        return@collectLatest
                    }
                    while (isActive) {
                        val guard = settings.value?.guard ?: break
                        val remaining = guard.remainingMaintenanceSeconds()
                        _maintenanceRemainingSec.value = remaining
                        if (remaining <= 0L) {
                            app.guardCoordinator.reconcileMaintenanceState()
                            break
                        }
                        delay(1_000L)
                    }
                }
        }

        // Preload pinned app icons asynchronously off the main thread and prune unpinned icons
        viewModelScope.launch {
            pinnedApps.collect { apps ->
                val activePkgs = apps.mapTo(HashSet(apps.size)) { it.packageName }
                val prunedCurrent = _appIcons.value.filterKeys { it in activePkgs }
                val missing = apps.map { it.packageName }.filterNot { it in prunedCurrent }
                if (missing.isEmpty()) {
                    if (prunedCurrent.size != _appIcons.value.size) {
                        _appIcons.value = prunedCurrent
                    }
                    return@collect
                }
                val loaded = withContext(Dispatchers.IO) {
                    buildMap {
                        for (pkg in missing) {
                            val bmp = app.installedAppScanner.getAppIcon(pkg)
                                ?.let { runCatching { it.toBitmap(144, 144).asImageBitmap() }.getOrNull() }
                            if (bmp != null) put(pkg, bmp)
                        }
                    }
                }
                _appIcons.value = prunedCurrent + loaded
            }
        }

        // Keep bundled offline TTS status synchronized with live system TTS engine readiness
        viewModelScope.launch {
            ttsEngineStatus.collect { engineStatus ->
                ttsRefreshMutex.withLock {
                    app.bundledTtsManager.refreshStatus(
                        systemTtsReady = engineStatus == TtsEngineStatus.READY,
                        fallbackDefaultEngine = app.ttsManager.getDefaultEnginePackage()
                    )
                    if (engineStatus != TtsEngineStatus.INITIALIZING) {
                        hasInitialTtsStatusRefresh = true
                    }
                }
            }
        }
    }

    fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }

    fun createCameraCaptureUri(): Pair<Uri, File> = app.avatarStorageManager.createCameraCaptureUri()

    fun readPickedSystemContact(uri: Uri, onResult: (PickedSystemContact?) -> Unit) {
        viewModelScope.launch {
            onResult(app.weChatDirectIntentHelper.readContactFromPickerUri(uri))
        }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            _installedApps.value = app.installedAppScanner.loadLaunchableApps()
        }
    }

    fun refreshGuardStatus(probeRoot: Boolean = false) {
        lastGuardRefreshElapsedMs = SystemClock.elapsedRealtime()
        viewModelScope.launch {
            app.guardCoordinator.refreshStatus(probeRoot = probeRoot)
        }
    }

    fun refreshGuardStatusIfStale(minIntervalMs: Long = 5_000L) {
        val now = SystemClock.elapsedRealtime()
        if (lastGuardRefreshElapsedMs > 0L && (now - lastGuardRefreshElapsedMs) < minIntervalMs) {
            return
        }
        refreshGuardStatus(probeRoot = false)
    }

    fun openPhoneDialer() {
        if (!app.phoneDialer.openDialerPad()) {
            emitMessage("无法打开系统拨号盘")
        }
    }

    fun dialEmergencyNumber(number: String) {
        if (!app.phoneDialer.placeCall(number)) {
            emitMessage("无法打开紧急拨号：$number")
        }
    }

    fun stopTts() {
        app.ttsManager.stopAll()
    }

    fun speakCurrentTime() {
        val tts = settings.value?.tts ?: return
        if (!tts.masterEnabled || !tts.speakTimeOnTap) return
        val lunar = TtsManager.formatLunarDate()
        val spoken = TtsManager.formatCurrentTimeAnnouncement(lunarDateText = lunar)
        app.ttsManager.speakImmediate(spoken, tts.speechRate, suppressDuringCall = true)
    }

    fun speakLowBatteryAlert(batteryPct: Int) {
        val tts = settings.value?.tts ?: return
        if (!tts.masterEnabled) return
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (NightDndPolicy.isInNightDnd(hour, tts)) return
        app.ttsManager.speakImmediate(
            text = "手机电量只剩百分之${batteryPct}，请及时充电",
            speechRate = tts.speechRate,
            suppressDuringCall = true
        )
    }

    fun testTts(sampleText: String) {
        val rate = settings.value?.tts?.speechRate ?: 0.9f
        app.ttsManager.speakImmediate(sampleText, rate)
    }

    fun refreshBundledTtsStatus() {
        viewModelScope.launch {
            ttsRefreshMutex.withLock {
                val prev = bundledTtsStatus.value
                val engineState = ttsEngineStatus.value
                val next = app.bundledTtsManager.refreshStatus(
                    systemTtsReady = engineState == TtsEngineStatus.READY,
                    fallbackDefaultEngine = app.ttsManager.getDefaultEnginePackage()
                )
                val wasInitialized = hasInitialTtsStatusRefresh
                hasInitialTtsStatusRefresh = true

                // Only auto-reinit after initial boot when user returns from installing/switching engine,
                // never interrupting an active cold-start ONNX initialization.
                val justBecameDefault = wasInitialized &&
                    engineState != TtsEngineStatus.INITIALIZING &&
                    next.isEngineInstalled &&
                    next.isDefaultSystemEngine &&
                    (!prev.isDefaultSystemEngine || engineState != TtsEngineStatus.READY)
                if (justBecameDefault) {
                    val ok = app.ttsManager.reinitializeAndAwaitReady()
                    app.bundledTtsManager.refreshStatus(
                        systemTtsReady = ok,
                        fallbackDefaultEngine = app.ttsManager.getDefaultEnginePackage()
                    )
                }
            }
        }
    }

    fun extractAndInstallBundledTts(forceReextract: Boolean = false, preferRoot: Boolean = true) {
        viewModelScope.launch {
            if (!ttsActionMutex.tryLock()) return@launch
            try {
                val apkResult = app.bundledTtsManager.extractBundledApk(forceReextract = forceReextract)
                val apkFile = apkResult.getOrElse { ex ->
                    emitMessage(ex.message ?: "释放离线语音包失败")
                    refreshBundledTtsStatusLocked()
                    return@launch
                }
                installPreparedTtsApkLocked(
                    apkFile = apkFile,
                    targetPackage = BuildConfig.BUNDLED_TTS_PACKAGE,
                    preferRoot = preferRoot
                )
            } finally {
                ttsActionMutex.unlock()
            }
        }
    }

    fun importAndInstallLocalTtsApk(uri: Uri) {
        viewModelScope.launch {
            if (!ttsActionMutex.tryLock()) return@launch
            try {
                val imported = app.bundledTtsManager.importLocalTtsApk(uri)
                val (apkFile, pkgName) = imported.getOrElse { ex ->
                    emitMessage(ex.message ?: "导入本地离线语音包失败")
                    refreshBundledTtsStatusLocked()
                    return@launch
                }
                installPreparedTtsApkLocked(
                    apkFile = apkFile,
                    targetPackage = pkgName,
                    preferRoot = true
                )
            } finally {
                ttsActionMutex.unlock()
            }
        }
    }

    /** Installs an already-extracted or locally-imported TTS APK (works on both Standard & With-TTS editions). */
    fun installPreparedBundledOrImportedTts(preferRoot: Boolean = false) {
        viewModelScope.launch {
            if (!ttsActionMutex.tryLock()) return@launch
            try {
                val prepared = app.bundledTtsManager.getExtractedOrImportedApkFile()
                if (prepared == null) {
                    if (BuildConfig.HAS_BUNDLED_TTS) {
                        val extracted = app.bundledTtsManager.extractBundledApk(forceReextract = false)
                        val apkFile = extracted.getOrElse { ex ->
                            emitMessage(ex.message ?: "释放离线语音包失败")
                            refreshBundledTtsStatusLocked()
                            return@launch
                        }
                        installPreparedTtsApkLocked(apkFile, BuildConfig.BUNDLED_TTS_PACKAGE, preferRoot)
                    } else {
                        emitMessage("暂存安装包已清理，请重新选择本地离线语音 APK")
                    }
                    return@launch
                }
                val pkgName = app.bundledTtsManager.resolvePackageNameFromApk(prepared)
                    ?: BuildConfig.BUNDLED_TTS_PACKAGE
                installPreparedTtsApkLocked(prepared, pkgName, preferRoot)
            } finally {
                ttsActionMutex.unlock()
            }
        }
    }

    private suspend fun refreshBundledTtsStatusLocked() {
        ttsRefreshMutex.withLock {
            app.bundledTtsManager.refreshStatus(
                systemTtsReady = ttsEngineStatus.value == TtsEngineStatus.READY,
                fallbackDefaultEngine = app.ttsManager.getDefaultEnginePackage()
            )
        }
    }

    private suspend fun installPreparedTtsApkLocked(
        apkFile: File,
        targetPackage: String,
        preferRoot: Boolean
    ) {
        val status = app.guardCoordinator.refreshStatus(probeRoot = preferRoot)
        val useRoot = preferRoot && status.isRootAvailable

        if (useRoot) {
            // Even with Root, active DPC DISALLOW_INSTALL_APPS blocks `pm install`; open a brief window then relock.
            val openedTempMaint = status.isDeviceOwner && !status.isInMaintenance
            if (openedTempMaint) {
                app.guardCoordinator.enterMaintenanceMode(3)
            }
            try {
                val installRes = app.bundledTtsManager.installViaRootAndSetDefault(apkFile, targetPackage)
                installRes.onSuccess { msg ->
                    val ready = app.ttsManager.reinitializeAndAwaitReady(5_000L)
                    refreshBundledTtsStatusLocked()
                    emitMessage(msg)
                    if (ready) {
                        val rate = settings.value?.tts?.speechRate ?: 0.9f
                        app.ttsManager.speakImmediate("离线中文语音引擎安装成功，现在可以正常播报时间与来电。", rate)
                    }
                }.onFailure { ex ->
                    refreshBundledTtsStatusLocked()
                    emitMessage(ex.message ?: "Root 安装离线语音失败")
                }
            } finally {
                if (openedTempMaint) {
                    withContext(NonCancellable) {
                        app.guardCoordinator.exitMaintenanceModeAndRelock()
                    }
                }
            }
            return
        }

        // Non-Root guided flow: ALWAYS open brief 3-min maintenance window when Accessibility Guard or DPC is active,
        // BEFORE checking/opening Unknown Sources or PackageInstaller — otherwise GuardRuleEngine ("安装未知应用")
        // or DPC DISALLOW_INSTALL_UNKNOWN_SOURCES would block or grey out the permission screen!
        var openedTempMaint = false
        if (!status.isInMaintenance && (status.accessibilityEnabled || status.isDeviceOwner)) {
            app.guardCoordinator.enterMaintenanceMode(3)
            openedTempMaint = true
        }
        when (val launch = app.bundledTtsManager.launchSystemInstallerForNonRoot(apkFile, openedTempMaint)) {
            TtsInstallerLaunchResult.Launched -> {
                emitMessage(
                    if (openedTempMaint) "已自动开启 3 分钟维护放行并调起安装，装完请切默认语音引擎"
                    else "已调起系统安装器，请点「安装」，装完返回后设默认语音引擎"
                )
            }
            TtsInstallerLaunchResult.NeedUnknownSourcesPermission -> {
                emitMessage(
                    if (openedTempMaint) "已临时放行 3 分钟，请打开“允许来自此来源的应用”后返回点「立即安装」"
                    else "请先打开“允许来自此来源的应用”，返回后再点「立即安装」"
                )
            }
            is TtsInstallerLaunchResult.Failed -> {
                if (openedTempMaint) {
                    withContext(NonCancellable) {
                        app.guardCoordinator.exitMaintenanceModeAndRelock()
                    }
                }
                emitMessage(launch.reason)
            }
        }
        refreshBundledTtsStatusLocked()
    }

    fun setBundledTtsAsDefaultWithRoot() {
        viewModelScope.launch {
            if (!ttsActionMutex.tryLock()) return@launch
            try {
                val pkg = BuildConfig.BUNDLED_TTS_PACKAGE
                app.bundledTtsManager.setDefaultEngineViaRoot(pkg)
                    .onSuccess { msg ->
                        val ready = app.ttsManager.reinitializeAndAwaitReady(4_500L)
                        refreshBundledTtsStatusLocked()
                        emitMessage(msg)
                        if (ready) {
                            val rate = settings.value?.tts?.speechRate ?: 0.9f
                            app.ttsManager.speakImmediate("离线中文语音引擎已设为默认，播报正常。", rate)
                        }
                    }
                    .onFailure { ex ->
                        emitMessage(ex.message ?: "设置默认语音引擎失败")
                    }
            } finally {
                ttsActionMutex.unlock()
            }
        }
    }

    fun reinitializeTtsAndTest() {
        viewModelScope.launch {
            val ready = app.ttsManager.reinitializeAndAwaitReady(4_500L)
            refreshBundledTtsStatusLocked()
            if (ready) {
                val rate = settings.value?.tts?.speechRate ?: 0.9f
                app.ttsManager.speakImmediate("您好，清享桌面离线中文语音播报正常，大儿子打来微信视频了。", rate)
                emitMessage("语音引擎重载成功，正在试听播报")
            } else {
                emitMessage("尚未检测到可用中文语音引擎，请确认系统首选引擎已切换为 Sherpa-ONNX")
            }
        }
    }

    fun openUnknownSourcesForTts() {
        viewModelScope.launch {
            val status = app.guardCoordinator.refreshStatus(probeRoot = false)
            if (!status.isInMaintenance && (status.accessibilityEnabled || status.isDeviceOwner)) {
                app.guardCoordinator.enterMaintenanceMode(3)
                emitMessage("已开启 3 分钟维护放行，防止拦截授权页面，请允许安装后返回")
            }
            app.bundledTtsManager.openUnknownSourcesSettings()
        }
    }

    fun clearBundledTtsCache() {
        viewModelScope.launch {
            if (!ttsActionMutex.tryLock()) return@launch
            try {
                val freed = app.bundledTtsManager.clearExtractedCache()
                app.bundledTtsManager.resetWorkState()
                refreshBundledTtsStatusLocked()
                if (freed > 0L) {
                    emitMessage("已清理释放缓存，释放空间 ${BundledTtsPolicy.formatMegabytes(freed)}")
                } else {
                    emitMessage("目录中暂无可清理的语音包缓存")
                }
            } finally {
                ttsActionMutex.unlock()
            }
        }
    }

    fun resetBundledTtsWorkState() {
        app.bundledTtsManager.resetWorkState()
    }

    /**
     * Validates preconditions BEFORE announcing via TTS so seniors are never misled
     * when a phone number is missing or AccessibilityService is disabled.
     */
    fun triggerContactAction(contact: FamilyContactEntity, action: CallActionType) {
        val current = settings.value ?: return
        val tts = current.tts

        when (action) {
            CallActionType.PHONE_CALL -> {
                if (contact.phoneNumber.isBlank()) {
                    val err = "还没有给${contact.displayName}设置手机号"
                    emitMessage(err)
                    if (tts.masterEnabled && tts.speakOnTap) app.ttsManager.speakImmediate(err, tts.speechRate)
                    return
                }
                if (app.phoneDialer.placeCall(contact.phoneNumber)) {
                    if (tts.masterEnabled && tts.speakOnTap) {
                        app.ttsManager.speakImmediate("正在为您给${contact.displayName}拨打电话，请稍候。", tts.speechRate)
                    }
                } else {
                    val err = "拨号失败，请检查电话权限"
                    emitMessage(err)
                    if (tts.masterEnabled && tts.speakOnTap) app.ttsManager.speakImmediate(err, tts.speechRate)
                }
            }

            CallActionType.WECHAT_VIDEO,
            CallActionType.WECHAT_VOICE -> {
                viewModelScope.launch {
                    // Fast zero-click path: official Android ContactsContract WeChat VoIP intent (off Main thread)
                    if (app.weChatDirectIntentHelper.tryLaunchDirectCall(contact, action)) {
                        if (tts.masterEnabled && tts.speakOnTap) {
                            app.ttsManager.speakImmediate("正在为您给${contact.displayName}拨打${action.label}，请稍候。", tts.speechRate)
                        }
                        return@launch
                    }
                    val service = QingxiangAccessibilityService.instance
                    if (service == null) {
                        val err = "尚未开启无障碍服务，请让家人到后台开启后再拨打微信通话"
                        emitMessage(err)
                        if (tts.masterEnabled && tts.speakOnTap) app.ttsManager.speakImmediate(err, tts.speechRate)
                        return@launch
                    }
                    val ruleConfig = WeChatRuleConfig.fromJsonOrDefault(current.guard.customWeChatRuleJson)
                    if (service.startWeChatCall(contact, action, ruleConfig)) {
                        if (tts.masterEnabled && tts.speakOnTap) {
                            app.ttsManager.speakImmediate("正在为您给${contact.displayName}拨打${action.label}，请稍候。", tts.speechRate)
                        }
                    }
                }
            }
        }
    }

    fun cancelActiveWeChatCall() {
        QingxiangAccessibilityService.instance?.cancelActiveWeChatCall()
        QingxiangAccessibilityService.dismissWeChatCallFeedback()
    }

    fun dismissWeChatFailure() {
        QingxiangAccessibilityService.dismissWeChatCallFeedback()
    }

    fun launchWhitelistedApp(appEntity: WhitelistAppEntity) {
        val tts = settings.value?.tts
        if (app.installedAppScanner.launchApp(appEntity.packageName)) {
            if (tts != null && tts.masterEnabled && tts.speakOnTap) {
                app.ttsManager.speakImmediate("正在为您打开${appEntity.displayLabel}。", tts.speechRate)
            }
        } else {
            emitMessage("无法打开 ${appEntity.displayLabel}，应用可能已被卸载或冻结")
        }
    }

    fun savePinAndRecovery(pin: String, recoveryCode: String) {
        viewModelScope.launch {
            runCatching {
                settingsRepo.savePinAndRecovery(pin, recoveryCode)
                if (app.installedAppScanner.isPackageInstalled("com.tencent.mm")) {
                    db.whitelistAppDao().upsert(
                        WhitelistAppEntity(packageName = "com.tencent.mm", displayLabel = "微信", sortOrder = 0)
                    )
                }
            }.onFailure { ex ->
                emitMessage("保存密码失败：${ex.message}")
            }
        }
    }

    fun completeSetup() {
        viewModelScope.launch {
            settingsRepo.setSetupCompleted(true)
            app.guardCoordinator.reconcileMaintenanceState()
        }
    }

    fun verifyPin(pin: String, onResult: (PinVerifyResult) -> Unit) {
        viewModelScope.launch {
            onResult(settingsRepo.verifyPinWithLockout(pin))
        }
    }

    fun resetPinWithRecovery(recovery: String, newPin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = settingsRepo.verifyRecoveryCode(recovery)
            if (ok) {
                runCatching { settingsRepo.updatePinOnly(newPin) }
                    .onSuccess { emitMessage("管理密码已重置") }
                    .onFailure { emitMessage("重置密码失败：${it.message}") }
            }
            onResult(ok)
        }
    }

    fun changePin(currentPin: String, newPin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val check = settingsRepo.verifyPinWithLockout(currentPin)
            if (check is PinVerifyResult.Success) {
                runCatching { settingsRepo.updatePinOnly(newPin) }
                    .onSuccess {
                        emitMessage("6 位管理密码修改成功")
                        onResult(true)
                    }
                    .onFailure {
                        emitMessage("修改密码失败：${it.message}")
                        onResult(false)
                    }
            } else {
                onResult(false)
            }
        }
    }

    private fun nextContactSortOrder(): Int = (contacts.value.maxOfOrNull { it.sortOrder } ?: -1) + 1

    fun quickAddContact(displayName: String, wechatId: String, wechatName: String, phone: String) {
        viewModelScope.launch {
            val nextOrder = nextContactSortOrder()
            db.familyContactDao().insert(
                FamilyContactEntity(
                    displayName = displayName,
                    wechatId = wechatId,
                    wechatSearchName = wechatName,
                    phoneNumber = phone,
                    sortOrder = nextOrder
                )
            )
        }
    }

    fun saveContact(contact: FamilyContactEntity, pickedAvatarUri: Uri?) {
        viewModelScope.launch {
            val oldAvatar = if (contact.id != 0L) db.familyContactDao().getById(contact.id)?.avatarPath else null
            var finalAvatarPath = contact.avatarPath

            if (pickedAvatarUri != null) {
                app.avatarStorageManager.importAndCropSquare(pickedAvatarUri)
                    .onSuccess { savedPath ->
                        finalAvatarPath = savedPath
                        if (oldAvatar != null && oldAvatar != savedPath) {
                            app.avatarStorageManager.deleteAvatarIfOwned(oldAvatar)
                        }
                    }
                    .onFailure { ex ->
                        emitMessage("头像处理失败: ${ex.message}")
                    }
                app.avatarStorageManager.cleanupCameraCache()
            } else if (finalAvatarPath == null && oldAvatar != null) {
                app.avatarStorageManager.deleteAvatarIfOwned(oldAvatar)
            }

            val wasPending = contact.isPendingApproval
            val updated = contact.copy(
                avatarPath = finalAvatarPath,
                isPendingApproval = false,
                sortOrder = if (contact.id == 0L || wasPending) nextContactSortOrder() else contact.sortOrder
            )
            if (updated.id == 0L) {
                db.familyContactDao().insert(updated)
            } else {
                db.familyContactDao().update(updated)
            }
            emitMessage(if (wasPending) "已确认并显示亲友：${updated.displayName}" else "已保存亲友：${updated.displayName}")
        }
    }

    fun approvePendingContact(contact: FamilyContactEntity) {
        viewModelScope.launch {
            db.familyContactDao().update(
                contact.copy(
                    isPendingApproval = false,
                    sortOrder = nextContactSortOrder()
                )
            )
            emitMessage("已确认并显示到老人桌面：${contact.displayName}")
        }
    }

    fun deleteContact(contact: FamilyContactEntity) {
        viewModelScope.launch {
            db.familyContactDao().delete(contact)
            app.avatarStorageManager.deleteAvatarIfOwned(contact.avatarPath)
            if (contact.wechatShortcutId.isNotBlank()) {
                val remaining = db.familyContactDao().getAllShortcutIds()
                app.weChatDirectIntentHelper.syncPinnedWeChatShortcuts(remaining)
            }
            emitMessage(if (contact.isPendingApproval) "已忽略待确认亲友：${contact.displayName}" else "已删除亲友：${contact.displayName}")
        }
    }

    fun moveContact(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            val list = contacts.value.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices) return@launch
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            db.withTransaction {
                list.forEachIndexed { idx, entity ->
                    if (entity.sortOrder != idx) {
                        db.familyContactDao().update(entity.copy(sortOrder = idx))
                    }
                }
            }
        }
    }

    fun togglePinApp(appInfo: InstalledAppInfo, pin: Boolean) {
        viewModelScope.launch {
            if (pin) {
                db.whitelistAppDao().upsert(
                    WhitelistAppEntity(
                        packageName = appInfo.packageName,
                        displayLabel = appInfo.label,
                        sortOrder = pinnedApps.value.size
                    )
                )
            } else {
                db.whitelistAppDao().deleteByPackage(appInfo.packageName)
            }
        }
    }

    fun renamePinnedApp(entity: WhitelistAppEntity, newLabel: String) {
        viewModelScope.launch {
            db.whitelistAppDao().upsert(entity.copy(displayLabel = newLabel))
        }
    }

    fun updateUiSettings(
        fontScale: FontScaleLevel?,
        themeMode: ThemeMode?,
        cardInteractionMode: CardInteractionMode?,
        clockFormatMode: ClockFormatMode? = null,
        homeSectionOrder: HomeSectionOrder? = null,
        homeScrollDirection: HomeScrollDirection? = null,
        autoApproveWeChatShortcut: Boolean? = null
    ) {
        viewModelScope.launch {
            settingsRepo.updateUiSettings(
                fontScale = fontScale,
                themeMode = themeMode,
                cardInteractionMode = cardInteractionMode,
                clockFormatMode = clockFormatMode,
                homeSectionOrder = homeSectionOrder,
                homeScrollDirection = homeScrollDirection,
                autoApproveWeChatShortcut = autoApproveWeChatShortcut
            )
        }
    }

    fun toggleAutoApproveWeChatShortcut(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateUiSettings(autoApproveWeChatShortcut = enabled)
            emitMessage(
                if (enabled) "已开启：微信「添加到桌面」将自动显示在老人主屏（免审核）"
                else "已恢复：微信「添加到桌面」需先经子女后台确认再显示"
            )
        }
    }

    fun updateTtsSettings(transform: (TtsSettings) -> TtsSettings) {
        viewModelScope.launch {
            settingsRepo.updateTtsSettings(transform)
        }
    }

    fun toggleAccessibilityGuard(installer: Boolean?, download: Boolean?, ads: Boolean?) {
        viewModelScope.launch {
            settingsRepo.updateGuardSettings { g ->
                g.copy(
                    accessibilityBlockInstaller = installer ?: g.accessibilityBlockInstaller,
                    accessibilityBlockDownloadPopup = download ?: g.accessibilityBlockDownloadPopup,
                    accessibilitySkipAds = ads ?: g.accessibilitySkipAds
                )
            }
        }
    }

    fun enterMaintenanceMode(minutes: Int) {
        viewModelScope.launch {
            app.guardCoordinator.enterMaintenanceMode(minutes)
                .onSuccess { emitMessage(it) }
                .onFailure { emitMessage(it.message ?: "开启维护模式失败") }
        }
    }

    fun exitMaintenanceMode() {
        viewModelScope.launch {
            app.guardCoordinator.exitMaintenanceModeAndRelock()
                .onSuccess { emitMessage(it) }
                .onFailure { emitMessage(it.message ?: "结束维护模式失败") }
        }
    }

    fun applyDpcLockdown() {
        viewModelScope.launch {
            app.guardCoordinator.dpcController.applyHardLockdown()
                .onSuccess { emitMessage(it) }
                .onFailure { emitMessage(it.message ?: "执行失败") }
        }
    }

    fun toggleDpcHideRiskApp(packageName: String, hide: Boolean) {
        viewModelScope.launch {
            app.guardCoordinator.dpcController.setPackageHidden(packageName, hide)
                .onSuccess { msg ->
                    settingsRepo.updateGuardSettings { g ->
                        val next = if (hide) g.dpcHiddenPackages + packageName else g.dpcHiddenPackages - packageName
                        g.copy(dpcHiddenPackages = next)
                    }
                    emitMessage(msg)
                }
                .onFailure { emitMessage(it.message ?: "操作失败") }
        }
    }

    fun clearDpcOwner() {
        viewModelScope.launch {
            val hidden = settingsRepo.getCurrent().guard.dpcHiddenPackages
            app.guardCoordinator.dpcController.clearDeviceOwnerForUninstall(hidden)
                .onSuccess {
                    settingsRepo.updateGuardSettings { it.copy(dpcHiddenPackages = emptySet()) }
                    emitMessage(it)
                    app.guardCoordinator.refreshStatus(probeRoot = false)
                }
                .onFailure { emitMessage(it.message ?: "解除失败") }
        }
    }

    fun toggleKeepMobileDataOff(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateGuardSettings { it.copy(keepMobileDataOff = enabled) }
            val currentGuard = settingsRepo.getCurrent().guard
            val isDpc = app.guardCoordinator.dpcController.isDeviceOwner()
            val isRoot = app.guardCoordinator.status.value.isRootAvailable ||
                app.guardCoordinator.rootController.isRootAvailable()

            val results = mutableListOf<String>()
            if (enabled) {
                if (isRoot) {
                    val subIds = app.guardCoordinator.getActiveSubscriptionIds()
                    app.guardCoordinator.rootController.setMobileDataEnabled(false, subIds)
                        .onSuccess { results.add("已强制关闭移动数据（无卡预锁，插卡/换卡后自动保持关闭）") }
                        .onFailure { results.add(it.message ?: "Root 关闭移动数据失败") }
                }
                if (isDpc) {
                    app.guardCoordinator.dpcController.setMobileNetworkConfigLocked(true)
                        .onSuccess { results.add("已锁定移动网络开关防误开") }
                }
                if (!isRoot && !isDpc) {
                    results.add("已记住防跑流量开关（无卡或重插卡均保持开启），获取 Root/DPC 后自动强制关闭")
                }
            } else {
                val lunarisAntiLostActive =
                    LunarisSystemBackup.fromJsonOrNull(currentGuard.lunarisBackupJson)?.dpcAntiLostApplied == true
                if (isDpc && !lunarisAntiLostActive) {
                    app.guardCoordinator.dpcController.setMobileNetworkConfigLocked(false)
                        .onSuccess { results.add("已解锁移动网络开关（需用流量时可在系统设置手动开启）") }
                } else if (isDpc && lunarisAntiLostActive) {
                    results.add("已关闭自动断流（注：LunarisAOSP 防失联锁仍在锁定移动网络设置）")
                } else {
                    results.add("已解除移动数据强制关闭限制（如需使用请在系统设置手动开启）")
                }
            }
            app.guardCoordinator.refreshStatus(probeRoot = isRoot)
            emitMessage(results.joinToString("；"))
        }
    }

    fun toggleRootAutoHeal(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateGuardSettings { it.copy(rootAutoHealEnabled = enabled) }
            if (enabled) {
                app.guardCoordinator.refreshStatus(probeRoot = true)
                emitMessage("已开启 Root 自动守护与掉权自愈")
            } else {
                emitMessage("已关闭 Root 自动守护自愈")
            }
        }
    }

    fun applyRootKeepAlive() {
        viewModelScope.launch {
            app.guardCoordinator.rootController.applySelfProtectionAndKeepAlive()
                .onSuccess {
                    emitMessage(it)
                    app.guardCoordinator.refreshStatus(probeRoot = true)
                }
                .onFailure { emitMessage(it.message ?: "Root 保活执行失败") }
        }
    }

    fun toggleRootFreezePackage(packageName: String, freeze: Boolean) {
        viewModelScope.launch {
            val result = if (freeze) {
                app.guardCoordinator.rootController.freezePackage(packageName)
            } else {
                app.guardCoordinator.rootController.unfreezePackage(packageName)
            }
            result.onSuccess { msg ->
                settingsRepo.updateGuardSettings { g ->
                    val nextSet = if (freeze) g.rootFrozenPackages + packageName else g.rootFrozenPackages - packageName
                    g.copy(rootFrozenPackages = nextSet)
                }
                emitMessage(msg)
            }.onFailure { ex ->
                emitMessage(ex.message ?: "Root 操作失败")
            }
        }
    }

    fun toggleRootPrivateDns(enable: Boolean, host: String) {
        viewModelScope.launch {
            val result = if (enable) {
                app.guardCoordinator.rootController.setPrivateDnsAdBlock(host)
            } else {
                app.guardCoordinator.rootController.clearPrivateDns()
            }
            result.onSuccess { msg ->
                settingsRepo.updateGuardSettings { g ->
                    g.copy(rootPrivateDnsEnabled = enable, rootPrivateDnsHost = host.trim())
                }
                emitMessage(msg)
            }.onFailure { ex ->
                emitMessage(ex.message ?: "DNS 设置失败")
            }
        }
    }

    fun applyLunarisSeniorOptimization(options: LunarisOptimizationOptions) {
        viewModelScope.launch {
            if (!RomHelper.isLunarisAosp(app)) {
                emitMessage("当前系统不是 LunarisAOSP，已跳过专属优化")
                return@launch
            }
            val currentGuard = settingsRepo.getCurrent().guard
            val existingBackup = LunarisSystemBackup.fromJsonOrNull(currentGuard.lunarisBackupJson)
            val isDpc = app.guardCoordinator.dpcController.isDeviceOwner()
            val isRoot = app.guardCoordinator.rootController.isRootAvailable()

            if (!isDpc && !isRoot) {
                emitMessage("未检测到 Root 或 Device Owner，免 Root 手机可连电脑运行 scripts/optimize-lunaris-senior.ps1 一键优化")
                return@launch
            }

            var dpcApplied = false
            val msgs = mutableListOf<String>()
            if (isDpc && options.dpcAntiLostLock) {
                app.guardCoordinator.dpcController.applySeniorAntiLostLock(true)
                    .onSuccess {
                        dpcApplied = true
                        msgs.add(it)
                    }
                    .onFailure { msgs.add("DPC 防失联锁失败: ${it.message}") }
            }

            if (isRoot) {
                val whitelisted = db.whitelistAppDao().getAll().map { it.packageName }.toSet()
                val candidates = installedApps.value.ifEmpty {
                    app.installedAppScanner.loadLaunchableApps()
                }.map { it.packageName }

                app.lunarisSeniorOptimizer.applyRootOptimizations(
                    options = options,
                    existingBackup = existingBackup,
                    privateDnsHost = currentGuard.rootPrivateDnsHost.ifBlank { "dns.alidns.com" },
                    candidatePackagesToSilence = candidates,
                    whitelistedPackages = whitelisted,
                    dpcAntiLostApplied = dpcApplied
                ).onSuccess { res ->
                    settingsRepo.updateGuardSettings { g ->
                        g.copy(
                            lunarisBackupJson = LunarisSystemBackup.toJson(res.backup),
                            rootPrivateDnsEnabled = if (options.privateDnsAdBlock) true else g.rootPrivateDnsEnabled
                        )
                    }
                    msgs.add(res.summary)
                }.onFailure { ex ->
                    msgs.add("Root 优化失败: ${ex.message}")
                }
            } else if (dpcApplied) {
                val backup = (existingBackup ?: LunarisSystemBackup(appliedAtEpochMs = System.currentTimeMillis()))
                    .copy(dpcAntiLostApplied = true)
                settingsRepo.updateGuardSettings { g ->
                    g.copy(lunarisBackupJson = LunarisSystemBackup.toJson(backup))
                }
            }

            app.guardCoordinator.refreshStatus(probeRoot = isRoot)
            emitMessage(msgs.joinToString("；"))
        }
    }

    fun restoreLunarisOriginalSettings() {
        viewModelScope.launch {
            val currentGuard = settingsRepo.getCurrent().guard
            val backup = LunarisSystemBackup.fromJsonOrNull(currentGuard.lunarisBackupJson)
            if (backup == null) {
                emitMessage("未找到可还原的 LunarisAOSP 原始设置快照")
                return@launch
            }

            val msgs = mutableListOf<String>()
            if (backup.dpcAntiLostApplied && app.guardCoordinator.dpcController.isDeviceOwner()) {
                app.guardCoordinator.dpcController.applySeniorAntiLostLock(false)
                    .onSuccess { msgs.add(it) }
            }
            if (app.guardCoordinator.rootController.isRootAvailable()) {
                app.lunarisSeniorOptimizer.restoreFromBackup(backup)
                    .onSuccess { msgs.add(it) }
                    .onFailure { msgs.add("Root 还原失败: ${it.message}") }
            }
            settingsRepo.updateGuardSettings { g ->
                g.copy(
                    lunarisBackupJson = "",
                    rootPrivateDnsEnabled = backup.privateDnsMode.equals("hostname", ignoreCase = true)
                )
            }
            emitMessage(msgs.joinToString("；").ifBlank { "已清除优化记录" })
        }
    }

    fun checkManualUpdate() {
        val current = _manualUpdateState.value
        if (current is ManualUpdateUiState.Checking || current is ManualUpdateUiState.Downloading) return
        viewModelScope.launch {
            _manualUpdateState.value = ManualUpdateUiState.Checking
            app.manualUpdateManager.checkLatestReleaseManually()
                .onSuccess { release ->
                    _manualUpdateState.value = if (release.isNewerThanCurrent) {
                        ManualUpdateUiState.UpdateAvailable(release)
                    } else {
                        ManualUpdateUiState.UpToDate(release.tagName)
                    }
                }
                .onFailure { ex ->
                    _manualUpdateState.value = ManualUpdateUiState.Error(ex.message ?: "检查更新失败")
                }
        }
    }

    fun downloadAndVerifyManualUpdate(release: RemoteReleaseInfo) {
        val current = _manualUpdateState.value
        if (current is ManualUpdateUiState.Checking || current is ManualUpdateUiState.Downloading) return
        viewModelScope.launch {
            _manualUpdateState.value = ManualUpdateUiState.Downloading(0)
            app.manualUpdateManager.downloadAndVerifyRelease(release) { pct ->
                _manualUpdateState.value = ManualUpdateUiState.Downloading(pct)
            }.onSuccess { ready ->
                _manualUpdateState.value = ready
                emitMessage("安装包签名与完整性校验通过，请点击安装")
            }.onFailure { ex ->
                _manualUpdateState.value = ManualUpdateUiState.Error(ex.message ?: "下载或校验失败")
            }
        }
    }

    fun verifyLocalApkForManualUpdate(uri: Uri) {
        val current = _manualUpdateState.value
        if (current is ManualUpdateUiState.Checking || current is ManualUpdateUiState.Downloading) return
        viewModelScope.launch {
            _manualUpdateState.value = ManualUpdateUiState.Checking
            app.manualUpdateManager.importAndVerifyLocalApk(uri)
                .onSuccess { ready ->
                    _manualUpdateState.value = ready
                    emitMessage("本地安装包安全校验通过")
                }
                .onFailure { ex ->
                    _manualUpdateState.value = ManualUpdateUiState.Error(ex.message ?: "本地安装包未通过安全校验")
                }
        }
    }

    fun installVerifiedManualUpdate(apkFile: File) {
        viewModelScope.launch {
            // Auto-open a brief 3-minute maintenance window if guard/DPC would otherwise block the installer
            val status = app.guardCoordinator.refreshStatus(probeRoot = false)
            if (!status.isInMaintenance && (status.accessibilityEnabled || status.isDeviceOwner)) {
                app.guardCoordinator.enterMaintenanceMode(3)
            }
            when (app.manualUpdateManager.launchSystemPackageInstaller(apkFile)) {
                InstallLaunchResult.LAUNCHED -> Unit
                InstallLaunchResult.NEED_UNKNOWN_SOURCES_PERMISSION ->
                    emitMessage("请先授予“允许安装来自此来源的应用”权限，返回后再点击安装")
                InstallLaunchResult.FAILED ->
                    emitMessage("无法调起系统安装器，请检查安装权限或重试")
            }
        }
    }

    fun resetManualUpdateState() {
        app.manualUpdateManager.cleanupUpdateCache()
        _manualUpdateState.value = ManualUpdateUiState.Idle
    }

    fun clearBlockLogs() {
        viewModelScope.launch {
            db.blockLogDao().clearAll()
            emitMessage("已清空拦截日志")
        }
    }

    fun saveCustomRulesJson(wechatJson: String, guardJson: String) {
        viewModelScope.launch {
            if (wechatJson.isNotBlank() && WeChatRuleConfig.validateJson(wechatJson).isFailure) {
                emitMessage("微信规则 JSON 语法无效，未保存")
                return@launch
            }
            if (guardJson.isNotBlank() && GuardRuleEngine.validateCustomRulesJson(guardJson).isFailure) {
                emitMessage("拦截规则 JSON 语法无效，未保存")
                return@launch
            }
            settingsRepo.updateGuardSettings { g ->
                g.copy(
                    customWeChatRuleJson = wechatJson,
                    customGuardRulesJson = guardJson
                )
            }
            emitMessage("自定义规则已校验并保存")
        }
    }

    fun exportBackupJson(onExported: (String) -> Unit) {
        viewModelScope.launch {
            val json = BackupCodec.exportToJson(
                settings = settingsRepo.getCurrent(),
                contacts = db.familyContactDao().getAll(),
                apps = db.whitelistAppDao().getAll()
            )
            onExported(json)
        }
    }

    fun importBackupJson(rawJson: String) {
        viewModelScope.launch {
            BackupCodec.importFromJson(rawJson)
                .onSuccess { payload ->
                    settingsRepo.updateUiSettings(
                        fontScale = payload.fontScale,
                        themeMode = payload.themeMode,
                        cardInteractionMode = payload.cardInteractionMode,
                        clockFormatMode = payload.clockFormatMode,
                        homeSectionOrder = payload.homeSectionOrder,
                        homeScrollDirection = payload.homeScrollDirection,
                        autoApproveWeChatShortcut = payload.autoApproveWeChatShortcut
                    )
                    settingsRepo.updateTtsSettings { payload.tts }
                    settingsRepo.updateGuardSettings { g ->
                        g.copy(
                            customWeChatRuleJson = payload.customWeChatRuleJson,
                            customGuardRulesJson = payload.customGuardRulesJson
                        )
                    }
                    // Atomic DB replacement + clean up orphaned local avatar files
                    db.withTransaction {
                        db.familyContactDao().deleteAll()
                        payload.contacts.forEachIndexed { idx, c ->
                            db.familyContactDao().insert(
                                FamilyContactEntity(
                                    displayName = c.displayName,
                                    phoneNumber = c.phoneNumber,
                                    wechatId = c.wechatId,
                                    wechatSearchName = c.wechatSearchName,
                                    wechatBackupName = c.wechatBackupName,
                                    avatarBgColor = c.avatarBgColor,
                                    defaultAction = c.defaultAction,
                                    secondaryAction = c.secondaryAction,
                                    sortOrder = idx
                                )
                            )
                        }
                        db.whitelistAppDao().deleteAll()
                        db.whitelistAppDao().upsertAll(
                            payload.whitelistApps.mapIndexed { idx, a ->
                                WhitelistAppEntity(
                                    packageName = a.packageName,
                                    displayLabel = a.displayLabel,
                                    sortOrder = idx
                                )
                            }
                        )
                    }
                    app.avatarStorageManager.deleteAllOwnedAvatars()
                    app.weChatDirectIntentHelper.syncPinnedWeChatShortcuts(emptyList())
                    emitMessage("已成功导入 ${payload.contacts.size} 位亲友和 ${payload.whitelistApps.size} 个白名单应用")
                }
                .onFailure { ex ->
                    emitMessage("备份 JSON 格式错误：${ex.message}")
                }
        }
    }
}
