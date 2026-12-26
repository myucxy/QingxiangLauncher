package com.qingxiang.launcher.core.guard

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.qingxiang.launcher.core.accessibility.QingxiangAccessibilityService
import com.qingxiang.launcher.core.call.WeChatCallNotificationListener
import com.qingxiang.launcher.core.guard.dpc.DpcPolicyController
import com.qingxiang.launcher.core.guard.root.RootPolicyController
import com.qingxiang.launcher.core.rom.LunarisSystemBackup
import com.qingxiang.launcher.core.rom.RomHelper
import com.qingxiang.launcher.data.prefs.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class PrivilegeTier(val label: String) {
    ROOT("Root 超级防护"),
    DEVICE_OWNER("Device Owner 强力防护"),
    ACCESSIBILITY_ONLY("无障碍轻量防护"),
    BASIC_UNCONFIGURED("基础模式（尚未开启无障碍）")
}

data class GuardStatusSnapshot(
    val accessibilitySettingEnabled: Boolean = false,
    val accessibilityServiceRunning: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val isDefaultHome: Boolean = false,
    val isDeviceOwner: Boolean = false,
    val isRootAvailable: Boolean = false,
    val rootProbed: Boolean = false,
    val isInMaintenance: Boolean = false,
    val maintenanceRemainingSeconds: Long = 0L
) {
    /** True only when accessibility is both enabled in Settings AND actively connected. */
    val accessibilityEnabled: Boolean
        get() = accessibilitySettingEnabled && accessibilityServiceRunning

    /** True when Android Settings lists the service as on, but the ROM killed the binder (zombie state). */
    val isAccessibilityZombie: Boolean
        get() = accessibilitySettingEnabled && !accessibilityServiceRunning

    val highestTier: PrivilegeTier
        get() = when {
            isRootAvailable -> PrivilegeTier.ROOT
            isDeviceOwner -> PrivilegeTier.DEVICE_OWNER
            accessibilityEnabled -> PrivilegeTier.ACCESSIBILITY_ONLY
            else -> PrivilegeTier.BASIC_UNCONFIGURED
        }
}

/**
 * Unified coordinator orchestrating Accessibility + Device Owner (DPC) + Root tiers
 * and durable maintenance-mode relocking across reboots (including temporary Root unfreeze/refreeze).
 */
class GuardCoordinator(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    val dpcController: DpcPolicyController,
    val rootController: RootPolicyController
) {
    private val _status = MutableStateFlow(GuardStatusSnapshot())
    val status: StateFlow<GuardStatusSnapshot> = _status.asStateFlow()

    private val healMutex = Mutex()
    private val mobileDataMutex = Mutex()
    private val processStartedElapsedMs: Long = SystemClock.elapsedRealtime()
    @Volatile
    private var lastAutoHealElapsedMs: Long = 0L
    @Volatile
    private var lastSimGuardElapsedMs: Long = 0L
    private var zombieRebindCount: Int = 0
    private var zombieRebindWindowStartMs: Long = 0L

    suspend fun refreshStatus(probeRoot: Boolean = false): GuardStatusSnapshot = withContext(Dispatchers.IO) {
        val currentSettings = settingsRepository.getCurrent()
        val now = System.currentTimeMillis()
        val prev = _status.value
        val shouldProbeRoot = probeRoot || (!prev.rootProbed && currentSettings.guard.rootPreviouslyGranted)
        val isRoot = if (shouldProbeRoot) rootController.isRootAvailable() else prev.isRootAvailable
        val rootProbed = prev.rootProbed || shouldProbeRoot

        if (isRoot && !currentSettings.guard.rootPreviouslyGranted) {
            settingsRepository.updateGuardSettings { it.copy(rootPreviouslyGranted = true) }
        }

        val isDeviceOwner = dpcController.isDeviceOwner()
        if (isRoot && currentSettings.isSetupCompleted &&
            !currentSettings.guard.isInMaintenance(now)
        ) {
            if (currentSettings.guard.rootAutoHealEnabled) {
                autoHealWithRootLocked(
                    isRootAvailable = true,
                    allowZombieRebind = true,
                    reapplyFrozenPackages = emptySet()
                )
            }
            if (currentSettings.guard.keepMobileDataOff) {
                enforceMobileDataOffLocked(
                    isRootAvailable = true,
                    forceApply = false
                )
            }
        } else if (currentSettings.isSetupCompleted &&
            !currentSettings.guard.isInMaintenance(now) &&
            currentSettings.guard.keepMobileDataOff &&
            isDeviceOwner
        ) {
            dpcController.setMobileNetworkConfigLocked(true)
        }

        val snapshot = GuardStatusSnapshot(
            accessibilitySettingEnabled = isAccessibilitySettingEnabled(),
            accessibilityServiceRunning = QingxiangAccessibilityService.instance != null,
            notificationListenerEnabled = isNotificationListenerEnabled(),
            isDefaultHome = isDefaultHomeLauncher(),
            isDeviceOwner = isDeviceOwner,
            isRootAvailable = isRoot,
            rootProbed = rootProbed,
            isInMaintenance = currentSettings.guard.isInMaintenance(now),
            maintenanceRemainingSeconds = currentSettings.guard.remainingMaintenanceSeconds(now)
        )
        _status.value = snapshot
        snapshot
    }

    suspend fun enterMaintenanceMode(durationMinutes: Int): Result<String> = withContext(Dispatchers.IO) {
        val safeMinutes = durationMinutes.coerceIn(1, 60)
        val durationMs = safeMinutes * 60_000L
        val untilEpochMs = System.currentTimeMillis() + durationMs

        val currentGuard = settingsRepository.getCurrent().guard
        val tempUnfrozen = mutableSetOf<String>()

        if (dpcController.isDeviceOwner()) {
            dpcController.setMaintenanceInstallUnlocked(true)
            // Temporarily unlock mobile network config during maintenance in case Wi-Fi is down
            dpcController.setMobileNetworkConfigLocked(false)
        }

        // Temporarily unfreeze Root-frozen stores/installers if guardian needs them during maintenance
        if (_status.value.isRootAvailable && currentGuard.rootFrozenPackages.isNotEmpty()) {
            for (pkg in currentGuard.rootFrozenPackages) {
                if (rootController.unfreezePackage(pkg).isSuccess) {
                    tempUnfrozen.add(pkg)
                }
            }
        }

        settingsRepository.updateGuardSettings {
            it.copy(
                maintenanceDurationMinutes = safeMinutes,
                maintenanceUntilEpochMs = untilEpochMs,
                maintenanceTempUnfrozenPackages = tempUnfrozen
            )
        }
        MaintenanceRelockWorker.scheduleRelock(context, durationMs)
        refreshStatus(probeRoot = false)
        Result.success("已开启 $safeMinutes 分钟维护模式，到期自动重新锁死安装权限")
    }

    suspend fun exitMaintenanceModeAndRelock(): Result<String> = withContext(Dispatchers.IO) {
        val current = settingsRepository.getCurrent()
        val currentGuard = current.guard
        val toRefreeze = currentGuard.maintenanceTempUnfrozenPackages
        val isRoot = if (toRefreeze.isNotEmpty() || currentGuard.keepMobileDataOff) {
            rootController.isRootAvailable()
        } else {
            _status.value.isRootAvailable
        }

        if (dpcController.isDeviceOwner()) {
            dpcController.setMaintenanceInstallUnlocked(false)
            val lunarisAntiLostActive =
                LunarisSystemBackup.fromJsonOrNull(currentGuard.lunarisBackupJson)?.dpcAntiLostApplied == true
            if (current.isSetupCompleted && (currentGuard.keepMobileDataOff || lunarisAntiLostActive)) {
                dpcController.setMobileNetworkConfigLocked(true)
            }
        }

        if (toRefreeze.isNotEmpty() && isRoot) {
            for (pkg in toRefreeze) {
                rootController.freezePackage(pkg)
            }
        }

        settingsRepository.updateGuardSettings {
            it.copy(
                maintenanceUntilEpochMs = 0L,
                maintenanceTempUnfrozenPackages = emptySet()
            )
        }
        if (current.isSetupCompleted && currentGuard.keepMobileDataOff) {
            enforceMobileDataOffLocked(isRootAvailable = isRoot, forceApply = true)
        }
        MaintenanceRelockWorker.cancelRelock(context)
        refreshStatus(probeRoot = false)
        Result.success("已结束维护模式并恢复全面防护")
    }

    /**
     * Reconciles persisted maintenance timestamp and auto-heals Root / DPC guards
     * after app cold start, package update, phone reboot, or periodic watchdog check.
     */
    suspend fun reconcileMaintenanceState() = withContext(Dispatchers.IO) {
        val current = settingsRepository.getCurrent()
        val guard = current.guard
        val now = System.currentTimeMillis()
        val isInActiveMaintenance: Boolean
        if (guard.maintenanceUntilEpochMs > 0L) {
            val remainingSec = guard.remainingMaintenanceSeconds(now)
            if (remainingSec <= 0L) {
                exitMaintenanceModeAndRelock()
                isInActiveMaintenance = false
            } else {
                MaintenanceRelockWorker.scheduleRelock(context, remainingSec * 1_000L)
                isInActiveMaintenance = true
            }
        } else {
            isInActiveMaintenance = false
            if (current.isSetupCompleted && dpcController.isDeviceOwner()) {
                dpcController.applyHardLockdown()
            }
        }

        val shouldProbeRoot = guard.rootPreviouslyGranted && !_status.value.rootProbed
        val isRoot = if (shouldProbeRoot) rootController.isRootAvailable() else _status.value.isRootAvailable
        if (isRoot && current.isSetupCompleted && guard.rootAutoHealEnabled && !isInActiveMaintenance) {
            autoHealWithRootLocked(
                isRootAvailable = true,
                allowZombieRebind = false,
                reapplyFrozenPackages = guard.rootFrozenPackages
            )
        }
        // Android 16 clears `com.android.shell` FRRO overlays on reboot; automatically restore "全部清除"
        if (isRoot && RomHelper.isLunarisAosp(context)) {
            val lunarisBackup = LunarisSystemBackup.fromJsonOrNull(guard.lunarisBackupJson)
            if (lunarisBackup?.recentsClearAllLocalizedApplied == true) {
                rootController.ensureLunarisRecentsLocalized()
            }
        }
        if (current.isSetupCompleted && guard.keepMobileDataOff && !isInActiveMaintenance) {
            enforceMobileDataOffLocked(
                isRootAvailable = isRoot,
                forceApply = true
            )
        }
        // Update snapshot using already-probed Root state without triggering a second `su` probe
        if (shouldProbeRoot) {
            _status.value = _status.value.copy(isRootAvailable = isRoot, rootProbed = true)
        }
        refreshStatus(probeRoot = false)
    }

    /**
     * Triggered immediately when a SIM card is inserted/swapped, carrier config finishes loading,
     * or a cellular network attempts to come online. Ensures newly assigned SIM subscription IDs
     * cannot silently re-enable mobile data after initial no-SIM setup.
     */
    suspend fun onSimOrCellularStateChanged() = withContext(Dispatchers.IO) {
        val current = settingsRepository.getCurrent()
        val guard = current.guard
        if (!current.isSetupCompleted || !guard.keepMobileDataOff || guard.isInMaintenance()) {
            return@withContext
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (lastSimGuardElapsedMs > 0L && (nowElapsed - lastSimGuardElapsedMs) < 1_500L) {
            return@withContext
        }
        lastSimGuardElapsedMs = nowElapsed

        val prev = _status.value
        val shouldProbeRoot = !prev.rootProbed && (guard.rootPreviouslyGranted || prev.isRootAvailable)
        val isRoot = if (shouldProbeRoot) {
            rootController.isRootAvailable().also { probed ->
                _status.value = _status.value.copy(isRootAvailable = probed, rootProbed = true)
            }
        } else {
            prev.isRootAvailable
        }

        // Immediate pass + 2.5s follow-up pass to catch late CarrierConfig/DataNetworkController activation
        enforceMobileDataOffLocked(isRootAvailable = isRoot, forceApply = true)
        delay(2_500L)
        val refreshed = settingsRepository.getCurrent()
        if (refreshed.isSetupCompleted &&
            refreshed.guard.keepMobileDataOff &&
            !refreshed.guard.isInMaintenance()
        ) {
            enforceMobileDataOffLocked(isRootAvailable = isRoot, forceApply = isMobileDataSettingEnabled())
        }
    }

    private suspend fun enforceMobileDataOffLocked(
        isRootAvailable: Boolean,
        forceApply: Boolean
    ) {
        mobileDataMutex.withLock {
            if (dpcController.isDeviceOwner()) {
                dpcController.setMobileNetworkConfigLocked(true)
            }
            if (isRootAvailable && (forceApply || isMobileDataSettingEnabled())) {
                rootController.setMobileDataEnabled(
                    enabled = false,
                    activeSubIds = getActiveSubscriptionIds()
                )
            }
        }
    }

    fun getActiveSubscriptionIds(): List<Int> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }
        return runCatching {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            sm?.activeSubscriptionInfoList
                ?.map { it.subscriptionId }
                ?.filter { it in 1..999 }
                ?.distinct()
                .orEmpty()
        }.getOrDefault(emptyList())
    }

    /** Checks global/dual-SIM/per-subId mobile_data keys, TelephonyManager, and active cellular transport. */
    fun isMobileDataSettingEnabled(): Boolean {
        val activeSubIds = getActiveSubscriptionIds()
        val globalOn = runCatching {
            val cr = context.contentResolver
            val baseOn = Settings.Global.getInt(cr, "mobile_data", 0) != 0 ||
                Settings.Global.getInt(cr, "mobile_data0", 0) != 0 ||
                Settings.Global.getInt(cr, "mobile_data1", 0) != 0 ||
                Settings.Global.getInt(cr, "mobile_data_always_on", 0) != 0
            baseOn || activeSubIds.any { subId ->
                Settings.Global.getInt(cr, "mobile_data$subId", 0) != 0
            }
        }.getOrDefault(false)
        if (globalOn) return true

        val cellularActive = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            @Suppress("DEPRECATION")
            cm?.allNetworks?.any { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } == true
        }.getOrDefault(false)
        if (cellularActive) return true

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return runCatching {
                val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                if (tm?.isDataEnabled == true) return@runCatching true
                activeSubIds.any { subId ->
                    tm?.createForSubscriptionId(subId)?.isDataEnabled == true
                }
            }.getOrDefault(false)
        }
        return false
    }

    /**
     * Automatically heals dropped Accessibility / NotificationListener / Default Home /
     * Battery Whitelist / Core Phone Permissions via Root (throttled to at most once every 30s).
     */
    private suspend fun autoHealWithRootLocked(
        isRootAvailable: Boolean,
        allowZombieRebind: Boolean,
        reapplyFrozenPackages: Set<String>
    ): Boolean {
        if (!isRootAvailable) return false
        return healMutex.withLock {
            val nowElapsed = SystemClock.elapsedRealtime()
            val a11ySetting = isAccessibilitySettingEnabled()
            val a11yRunning = QingxiangAccessibilityService.instance != null
            if (a11yRunning) {
                zombieRebindCount = 0
                zombieRebindWindowStartMs = 0L
            }
            val rawZombie = a11ySetting && !a11yRunning && allowZombieRebind &&
                (nowElapsed - processStartedElapsedMs > 6_000L)
            val canAttemptZombieRebind = if (rawZombie) {
                if (zombieRebindWindowStartMs == 0L || (nowElapsed - zombieRebindWindowStartMs) > 3_600_000L) {
                    zombieRebindWindowStartMs = nowElapsed
                    zombieRebindCount = 0
                }
                zombieRebindCount < 2
            } else {
                false
            }
            val isZombie = rawZombie && canAttemptZombieRebind

            val notifOk = isNotificationListenerEnabled()
            val homeOk = isDefaultHomeLauncher()
            val batteryOk = RomHelper.isIgnoringBatteryOptimizations(context)
            val phonePermsOk = hasAllCorePhonePermissions()
            val needsPermissionHeal = !a11ySetting || isZombie || !notifOk || !homeOk || !batteryOk || !phonePermsOk

            if (!needsPermissionHeal && reapplyFrozenPackages.isEmpty()) {
                return@withLock false
            }
            if (lastAutoHealElapsedMs > 0L && (nowElapsed - lastAutoHealElapsedMs) < 30_000L && reapplyFrozenPackages.isEmpty()) {
                return@withLock false
            }
            lastAutoHealElapsedMs = nowElapsed

            if (needsPermissionHeal) {
                if (isZombie) {
                    zombieRebindCount++
                }
                rootController.applySelfProtectionAndKeepAlive(rebindZombieAccessibility = isZombie)
            }
            for (pkg in reapplyFrozenPackages) {
                rootController.freezePackage(pkg)
            }
            true
        }
    }

    private fun hasAllCorePhonePermissions(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }

    fun isAccessibilitySettingEnabled(): Boolean {
        val expected = ComponentName(context, QingxiangAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.split(":").any { raw ->
            val parsed = ComponentName.unflattenFromString(raw.trim())
            parsed == expected
        }
    }

    fun isNotificationListenerEnabled(): Boolean {
        val expected = ComponentName(context, WeChatCallNotificationListener::class.java)
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        return flat.split(":").any { raw ->
            val parsed = ComponentName.unflattenFromString(raw.trim())
            parsed == expected
        }
    }

    fun isDefaultHomeLauncher(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.resolveActivity(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return resolveInfo?.activityInfo?.packageName == context.packageName
    }
}
