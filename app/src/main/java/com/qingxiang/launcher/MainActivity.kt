package com.qingxiang.launcher

import android.Manifest
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qingxiang.launcher.core.call.PhoneDialer
import com.qingxiang.launcher.core.guard.CrashLoopBreaker
import com.qingxiang.launcher.core.guard.CrashRecoveryLevel
import com.qingxiang.launcher.data.prefs.PinVerifyResult
import com.qingxiang.launcher.data.prefs.ThemeMode
import com.qingxiang.launcher.ui.MainViewModel
import com.qingxiang.launcher.ui.admin.AdminScreen
import com.qingxiang.launcher.ui.admin.PinLockDialog
import com.qingxiang.launcher.ui.home.HomeScreen
import com.qingxiang.launcher.ui.setup.SetupWizardScreen
import com.qingxiang.launcher.ui.theme.AdminCompactTheme
import com.qingxiang.launcher.ui.theme.QingxiangTheme
import com.qingxiang.launcher.ui.theme.WarmBackground
import kotlinx.coroutines.delay

private enum class AppScreen {
    HOME,
    ADMIN
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    // Activity-owned navigation state so onNewIntent(CATEGORY_HOME) & idle timeout auto-lock AdminScreen
    private val currentScreenState = mutableStateOf(AppScreen.HOME)
    private val showPinDialogState = mutableStateOf(false)
    private var backgroundedAtElapsedMs: Long = 0L
    private var isInNativeEmergencyMode: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Last-line elder-alone fail-safe: if 3 startup crashes happened within 45s,
        // bypass Compose/Room/DataStore completely and render a pure native emergency screen.
        if (CrashLoopBreaker.currentLevel(this) == CrashRecoveryLevel.EMERGENCY_NATIVE_MODE) {
            isInNativeEmergencyMode = true
            showNativeEmergencyRecoveryUi()
            return
        }

        enableEdgeToEdge()

        setContent {
            val settingsOrNull by viewModel.settings.collectAsStateWithLifecycle()

            var currentScreen by currentScreenState
            var showPinDialog by showPinDialogState
            val snackbarHostState = remember { SnackbarHostState() }

            // Cold-start splash guard: wait for DataStore's first emission so SetupWizard never flashes
            val settings = settingsOrNull
            if (settings == null) {
                Box(modifier = Modifier.fillMaxSize().background(WarmBackground))
                return@setContent
            }

            // Keep system status/nav bar icon contrast aligned with Light/Dark high-contrast theme
            LaunchedEffect(settings.themeMode) {
                val isDark = settings.themeMode == ThemeMode.HIGH_CONTRAST_DARK
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            LaunchedEffect(Unit) {
                viewModel.messages.collect { msg ->
                    snackbarHostState.showSnackbar(msg)
                }
            }

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val grantedCount = results.values.count { it }
                viewModel.emitMessage("已授予 $grantedCount / ${results.size} 项权限")
            }

            val requestRuntimePermissions = {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.CALL_PHONE,
                        Manifest.permission.READ_PHONE_STATE,
                        Manifest.permission.READ_CALL_LOG,
                        Manifest.permission.READ_CONTACTS
                    )
                )
            }

            QingxiangTheme(
                themeMode = settings.themeMode,
                fontScale = settings.fontScale
            ) {
                Scaffold(
                    contentWindowInsets = WindowInsets(0),
                    snackbarHost = {
                        if (currentScreen == AppScreen.ADMIN || showPinDialog) {
                            AdminCompactTheme(themeMode = settings.themeMode) {
                                SnackbarHost(
                                    hostState = snackbarHostState,
                                    modifier = Modifier.navigationBarsPadding()
                                )
                            }
                        } else {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier.navigationBarsPadding()
                            )
                        }
                    }
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                    ) {
                        if (!settings.isSetupCompleted) {
                            val guardStatus by viewModel.guardStatus.collectAsStateWithLifecycle()
                            val ttsEngineStatus by viewModel.ttsEngineStatus.collectAsStateWithLifecycle()
                            val bundledTtsStatus by viewModel.bundledTtsStatus.collectAsStateWithLifecycle()
                            val bundledTtsWorkState by viewModel.bundledTtsWorkState.collectAsStateWithLifecycle()

                            SetupWizardScreen(
                                guardStatus = guardStatus,
                                ttsEngineStatus = ttsEngineStatus,
                                bundledTtsStatus = bundledTtsStatus,
                                bundledTtsWorkState = bundledTtsWorkState,
                                onSavePinAndRecovery = viewModel::savePinAndRecovery,
                                onQuickAddContact = viewModel::quickAddContact,
                                onRequestPhonePermissions = requestRuntimePermissions,
                                onExtractAndInstallBundledTts = viewModel::extractAndInstallBundledTts,
                                onInstallPreparedTtsApk = viewModel::installPreparedBundledOrImportedTts,
                                onOpenUnknownSourcesForTts = viewModel::openUnknownSourcesForTts,
                                onReinitializeTtsAndTest = viewModel::reinitializeTtsAndTest,
                                onCompleteSetup = viewModel::completeSetup
                            )
                        } else {
                            when (currentScreen) {
                                AppScreen.HOME -> {
                                    // Scoped collections: Home NEVER observes blockLogs, installedApps,
                                    // pendingContacts, or update states, eliminating wasted Room queries & recompositions.
                                    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
                                    val pinnedApps by viewModel.pinnedApps.collectAsStateWithLifecycle()
                                    val appIcons by viewModel.appIcons.collectAsStateWithLifecycle()
                                    val weChatCallState by viewModel.weChatCallState.collectAsStateWithLifecycle()
                                    val maintenanceRemainingSec by viewModel.maintenanceRemainingSec.collectAsStateWithLifecycle()

                                    LaunchedEffect(Unit) {
                                        delay(8_000L)
                                        CrashLoopBreaker.markHealthyBoot(this@MainActivity)
                                    }

                                    BackHandler(enabled = true) { }
                                    HomeScreen(
                                        settings = settings,
                                        contacts = contacts,
                                        pinnedApps = pinnedApps,
                                        appIcons = appIcons,
                                        weChatCallState = weChatCallState,
                                        maintenanceRemainingSec = maintenanceRemainingSec,
                                        onTimeClicked = viewModel::speakCurrentTime,
                                        onLowBatteryAlert = viewModel::speakLowBatteryAlert,
                                        onRequestOpenAdmin = {
                                            viewModel.stopTts()
                                            if (settings.hasPinConfigured) {
                                                showPinDialog = true
                                            } else {
                                                currentScreen = AppScreen.ADMIN
                                            }
                                        },
                                        onContactAction = viewModel::triggerContactAction,
                                        onLaunchApp = viewModel::launchWhitelistedApp,
                                        onOpenDialer = viewModel::openPhoneDialer,
                                        onDialEmergency = viewModel::dialEmergencyNumber,
                                        onCancelWeChatCall = viewModel::cancelActiveWeChatCall,
                                        onDismissWeChatFailure = viewModel::dismissWeChatFailure,
                                        onRelockMaintenanceNow = viewModel::exitMaintenanceMode
                                    )
                                }

                                AppScreen.ADMIN -> {
                                    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
                                    val pendingContacts by viewModel.pendingContacts.collectAsStateWithLifecycle()
                                    val pinnedApps by viewModel.pinnedApps.collectAsStateWithLifecycle()
                                    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
                                    val blockLogs by viewModel.blockLogs.collectAsStateWithLifecycle()
                                    val guardStatus by viewModel.guardStatus.collectAsStateWithLifecycle()
                                    val maintenanceRemainingSec by viewModel.maintenanceRemainingSec.collectAsStateWithLifecycle()
                                    val ttsEngineStatus by viewModel.ttsEngineStatus.collectAsStateWithLifecycle()
                                    val bundledTtsStatus by viewModel.bundledTtsStatus.collectAsStateWithLifecycle()
                                    val bundledTtsWorkState by viewModel.bundledTtsWorkState.collectAsStateWithLifecycle()
                                    val manualUpdateState by viewModel.manualUpdateState.collectAsStateWithLifecycle()

                                    BackHandler(enabled = true) {
                                        currentScreen = AppScreen.HOME
                                    }
                                    AdminScreen(
                                        settings = settings,
                                        contacts = contacts,
                                        pendingContacts = pendingContacts,
                                        pinnedApps = pinnedApps,
                                        installedApps = installedApps,
                                        blockLogs = blockLogs,
                                        guardStatus = guardStatus,
                                        maintenanceRemainingSec = maintenanceRemainingSec,
                                        ttsEngineStatus = ttsEngineStatus,
                                        bundledTtsStatus = bundledTtsStatus,
                                        bundledTtsWorkState = bundledTtsWorkState,
                                        manualUpdateState = manualUpdateState,
                                        installedCertFingerprint = viewModel.installedCertFingerprint,
                                        onCreateCameraUri = viewModel::createCameraCaptureUri,
                                        onReadPickedContact = viewModel::readPickedSystemContact,
                                        onBackToHome = { currentScreen = AppScreen.HOME },
                                        onRefreshInstalledApps = viewModel::refreshInstalledApps,
                                        onRefreshGuardStatus = viewModel::refreshGuardStatus,
                                        onRefreshBundledTtsStatus = viewModel::refreshBundledTtsStatus,
                                        onSaveContact = viewModel::saveContact,
                                        onApprovePendingContact = viewModel::approvePendingContact,
                                        onToggleAutoApproveWeChatShortcut = viewModel::toggleAutoApproveWeChatShortcut,
                                        onDeleteContact = viewModel::deleteContact,
                                        onMoveContact = viewModel::moveContact,
                                        onTogglePinApp = viewModel::togglePinApp,
                                        onRenamePinnedApp = viewModel::renamePinnedApp,
                                        onUpdateUiSettings = viewModel::updateUiSettings,
                                        onUpdateTtsSettings = viewModel::updateTtsSettings,
                                        onTestTts = viewModel::testTts,
                                        onExtractAndInstallBundledTts = viewModel::extractAndInstallBundledTts,
                                        onImportLocalTtsApk = viewModel::importAndInstallLocalTtsApk,
                                        onInstallPreparedTtsApk = viewModel::installPreparedBundledOrImportedTts,
                                        onSetBundledTtsDefaultWithRoot = viewModel::setBundledTtsAsDefaultWithRoot,
                                        onReinitializeTtsAndTest = viewModel::reinitializeTtsAndTest,
                                        onOpenUnknownSourcesForTts = viewModel::openUnknownSourcesForTts,
                                        onClearBundledTtsCache = viewModel::clearBundledTtsCache,
                                        onResetBundledTtsWorkState = viewModel::resetBundledTtsWorkState,
                                        onToggleAccessibilityGuard = viewModel::toggleAccessibilityGuard,
                                        onEnterMaintenance = viewModel::enterMaintenanceMode,
                                        onExitMaintenance = viewModel::exitMaintenanceMode,
                                        onApplyDpcLockdown = viewModel::applyDpcLockdown,
                                        onToggleDpcHideRiskApp = viewModel::toggleDpcHideRiskApp,
                                        onClearDpcOwner = viewModel::clearDpcOwner,
                                        onApplyRootKeepAlive = viewModel::applyRootKeepAlive,
                                        onToggleRootAutoHeal = viewModel::toggleRootAutoHeal,
                                        onToggleKeepMobileDataOff = viewModel::toggleKeepMobileDataOff,
                                        onToggleRootFreezePkg = viewModel::toggleRootFreezePackage,
                                        onToggleRootPrivateDns = viewModel::toggleRootPrivateDns,
                                        onApplyLunarisOptimization = viewModel::applyLunarisSeniorOptimization,
                                        onRestoreLunarisSettings = viewModel::restoreLunarisOriginalSettings,
                                        onCheckManualUpdate = viewModel::checkManualUpdate,
                                        onDownloadManualUpdate = viewModel::downloadAndVerifyManualUpdate,
                                        onVerifyLocalApkUpdate = viewModel::verifyLocalApkForManualUpdate,
                                        onInstallVerifiedUpdate = viewModel::installVerifiedManualUpdate,
                                        onResetManualUpdate = viewModel::resetManualUpdateState,
                                        onRequestPhonePermissions = requestRuntimePermissions,
                                        onClearBlockLogs = viewModel::clearBlockLogs,
                                        onSaveCustomRulesJson = viewModel::saveCustomRulesJson,
                                        onChangePin = viewModel::changePin,
                                        onExportBackupJson = viewModel::exportBackupJson,
                                        onImportBackupJson = viewModel::importBackupJson,
                                        onShowMessage = viewModel::emitMessage
                                    )
                                }
                            }
                        }

                        if (showPinDialog) {
                            AdminCompactTheme(themeMode = settings.themeMode) {
                                PinLockDialog(
                                    onDismiss = { showPinDialog = false },
                                    onVerifyPin = { pin, cb ->
                                        viewModel.verifyPin(pin) { result ->
                                            cb(result)
                                            if (result is PinVerifyResult.Success) {
                                                showPinDialog = false
                                                currentScreen = AppScreen.ADMIN
                                            }
                                        }
                                    },
                                    onResetPinWithRecovery = { recovery, newPin, cb ->
                                        viewModel.resetPinWithRecovery(recovery, newPin) { ok ->
                                            cb(ok)
                                            if (ok) {
                                                showPinDialog = false
                                                currentScreen = AppScreen.ADMIN
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Zero-Compose, zero-Room, zero-DataStore pure Android native emergency fallback UI.
     * Guarantees an elderly parent living alone can ALWAYS make phone calls, dial 120/110,
     * open WeChat, or recover/switch launcher even if a catastrophic crash loop occurs.
     */
    private fun showNativeEmergencyRecoveryUi() {
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()
        val dialer = PhoneDialer(this)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(AndroidColor.parseColor("#FFF8F0"))
            isFillViewport = true
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(48), dp(20), dp(32))
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val titleView = TextView(this).apply {
            text = "清享桌面安全应急模式"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(AndroidColor.parseColor("#B91C1C"))
            gravity = Gravity.CENTER
        }
        val descView = TextView(this).apply {
            text = "检测到桌面连续异常，已自动切换到保底安全界面。\n您仍可正常打电话、打 120/110 或打开微信。"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(AndroidColor.parseColor("#1F2937"))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(22))
        }
        container.addView(titleView)
        container.addView(descView)

        fun addEmergencyButton(label: String, bgHex: String, onClick: () -> Unit) {
            val btn = Button(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                setTypeface(null, Typeface.BOLD)
                setTextColor(AndroidColor.WHITE)
                isAllCaps = false
                background = GradientDrawable().apply {
                    setColor(AndroidColor.parseColor(bgHex))
                    cornerRadius = dp(18).toFloat()
                }
                minimumHeight = dp(68)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                setOnClickListener { onClick() }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
            container.addView(btn, lp)
        }

        addEmergencyButton("打开电话拨号盘", "#1D4ED8") {
            if (!dialer.openDialerPad()) {
                Toast.makeText(this, "无法打开拨号盘", Toast.LENGTH_SHORT).show()
            }
        }
        addEmergencyButton("紧急急救 120", "#DC2626") {
            dialer.placeCall("120")
        }
        addEmergencyButton("紧急报警 110", "#B91C1C") {
            dialer.placeCall("110")
        }
        addEmergencyButton("打开微信", "#047857") {
            val launch = packageManager.getLaunchIntentForPackage("com.tencent.mm")
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(launch) }
            } else {
                Toast.makeText(this, "未找到微信", Toast.LENGTH_SHORT).show()
            }
        }
        addEmergencyButton("尝试恢复清享桌面", "#0F766E") {
            CrashLoopBreaker.markHealthyBoot(this)
            isInNativeEmergencyMode = false
            (application as? QingxiangApp)?.ensureBackgroundInitialized()
            recreate()
        }
        addEmergencyButton("切换系统默认桌面", "#4B5563") {
            val homeSettings = Intent(Settings.ACTION_HOME_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { startActivity(homeSettings); true }.isFailure) {
                runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        }

        scroll.addView(container)
        scroll.clipToPadding = false
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        // Back must not drop the elder out of the emergency screen
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })
        setContentView(scroll)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (isInNativeEmergencyMode) return
        // Pressing Home button ALWAYS returns to locked elder HomeScreen and clears any stuck overlay
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            currentScreenState.value = AppScreen.HOME
            showPinDialogState.value = false
            viewModel.cancelActiveWeChatCall()
        }
    }

    override fun onStop() {
        super.onStop()
        backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
    }

    override fun onResume() {
        super.onResume()
        if (isInNativeEmergencyMode) return
        // Auto-lock AdminScreen if guardian left the app for > 2 minutes (e.g., returned from settings long ago)
        val stoppedAt = backgroundedAtElapsedMs
        backgroundedAtElapsedMs = 0L
        if (currentScreenState.value == AppScreen.ADMIN &&
            stoppedAt > 0L &&
            (SystemClock.elapsedRealtime() - stoppedAt) > 120_000L
        ) {
            currentScreenState.value = AppScreen.HOME
            showPinDialogState.value = false
        }
        val onElderHome = currentScreenState.value == AppScreen.HOME &&
            viewModel.settings.value?.isSetupCompleted == true
        if (onElderHome) {
            // Lightweight throttled probe on Home; skip heavy TTS APK/PackageManager audit
            viewModel.refreshGuardStatusIfStale(minIntervalMs = 5_000L)
        } else {
            viewModel.refreshGuardStatus(probeRoot = false)
            viewModel.refreshBundledTtsStatus()
        }
    }
}
