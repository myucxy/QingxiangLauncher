package com.qingxiang.launcher

import android.Manifest
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.SystemClock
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settingsOrNull by viewModel.settings.collectAsStateWithLifecycle()
            val contacts by viewModel.contacts.collectAsStateWithLifecycle()
            val pendingContacts by viewModel.pendingContacts.collectAsStateWithLifecycle()
            val pinnedApps by viewModel.pinnedApps.collectAsStateWithLifecycle()
            val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
            val appIcons by viewModel.appIcons.collectAsStateWithLifecycle()
            val blockLogs by viewModel.blockLogs.collectAsStateWithLifecycle()
            val guardStatus by viewModel.guardStatus.collectAsStateWithLifecycle()
            val ttsEngineStatus by viewModel.ttsEngineStatus.collectAsStateWithLifecycle()
            val bundledTtsStatus by viewModel.bundledTtsStatus.collectAsStateWithLifecycle()
            val bundledTtsWorkState by viewModel.bundledTtsWorkState.collectAsStateWithLifecycle()
            val weChatCallState by viewModel.weChatCallState.collectAsStateWithLifecycle()
            val maintenanceRemainingSec by viewModel.maintenanceRemainingSec.collectAsStateWithLifecycle()
            val manualUpdateState by viewModel.manualUpdateState.collectAsStateWithLifecycle()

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
                                        onCancelWeChatCall = viewModel::cancelActiveWeChatCall,
                                        onDismissWeChatFailure = viewModel::dismissWeChatFailure,
                                        onRelockMaintenanceNow = viewModel::exitMaintenanceMode
                                    )
                                }

                                AppScreen.ADMIN -> {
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Pressing Home button ALWAYS returns to locked elder HomeScreen (prevents leaving Admin open)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            currentScreenState.value = AppScreen.HOME
            showPinDialogState.value = false
        }
    }

    override fun onStop() {
        super.onStop()
        backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
    }

    override fun onResume() {
        super.onResume()
        // Auto-lock AdminScreen if guardian left the app for > 2 minutes (e.g., returned from settings long ago)
        if (currentScreenState.value == AppScreen.ADMIN &&
            backgroundedAtElapsedMs > 0L &&
            (SystemClock.elapsedRealtime() - backgroundedAtElapsedMs) > 120_000L
        ) {
            currentScreenState.value = AppScreen.HOME
            showPinDialogState.value = false
        }
        viewModel.refreshGuardStatus(probeRoot = false)
        viewModel.refreshBundledTtsStatus()
    }
}
