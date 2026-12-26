package com.qingxiang.launcher.core.guard.dpc

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.UserManager
import com.qingxiang.launcher.core.guard.root.ProtectedPackages

/**
 * Controls Android Enterprise Device Owner (DPC) restrictions.
 * Activated once via: adb shell dpm set-device-owner com.qingxiang.launcher/.core.guard.dpc.QingxiangDeviceAdminReceiver
 */
class DpcPolicyController(private val context: Context) {

    private val dpm: DevicePolicyManager =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    private val adminComponent = QingxiangDeviceAdminReceiver.getComponentName(context)

    fun isDeviceOwner(): Boolean {
        return runCatching { dpm.isDeviceOwnerApp(context.packageName) }.getOrDefault(false)
    }

    fun isDeviceAdminActive(): Boolean {
        return runCatching { dpm.isAdminActive(adminComponent) }.getOrDefault(false)
    }

    fun applyHardLockdown(
        disallowInstall: Boolean = true,
        disallowUnknownSources: Boolean = true,
        disallowUninstall: Boolean = true
    ): Result<String> {
        if (!isDeviceOwner()) {
            return Result.failure(IllegalStateException("尚未激活 Device Owner，请先通过电脑 ADB 授权"))
        }
        return runCatching {
            setRestriction(UserManager.DISALLOW_INSTALL_APPS, disallowInstall)
            setRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, disallowUnknownSources)
            setRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY, disallowUnknownSources)
            setRestriction(UserManager.DISALLOW_UNINSTALL_APPS, disallowUninstall)
            runCatching { dpm.setUninstallBlocked(adminComponent, context.packageName, disallowUninstall) }
            runCatching { dpm.setUninstallBlocked(adminComponent, "com.tencent.mm", disallowUninstall) }
            "Device Owner 底层防安装与防误删策略已生效"
        }
    }

    fun setMaintenanceInstallUnlocked(unlocked: Boolean): Result<String> {
        if (!isDeviceOwner()) {
            return Result.failure(IllegalStateException("未激活 Device Owner"))
        }
        return runCatching {
            setRestriction(UserManager.DISALLOW_INSTALL_APPS, !unlocked)
            setRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, !unlocked)
            setRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY, !unlocked)
            if (unlocked) "维护模式：已临时允许安装与更新应用" else "维护结束：已重新锁死应用安装权限"
        }
    }

    fun setPackageHidden(packageName: String, hidden: Boolean): Result<String> {
        if (!isDeviceOwner()) {
            return Result.failure(IllegalStateException("未激活 Device Owner"))
        }
        if (hidden && ProtectedPackages.isProtectedFromFreeze(packageName)) {
            return Result.failure(IllegalArgumentException("核心系统应用受保护，禁止隐藏: $packageName"))
        }
        return runCatching {
            val ok = dpm.setApplicationHidden(adminComponent, packageName, hidden)
            if (!ok) error("系统拒绝修改 $packageName 的隐藏状态（可能未安装）")
            if (hidden) "已隐藏应用: $packageName" else "已恢复显示应用: $packageName"
        }
    }

    fun isPackageHidden(packageName: String): Boolean {
        if (!isDeviceOwner()) return false
        return runCatching { dpm.isApplicationHidden(adminComponent, packageName) }.getOrDefault(false)
    }

    /**
     * Safely restores ALL hidden packages and removes restrictions before clearing Device Owner,
     * preventing previously hidden system stores/browsers from staying permanently vanished.
     */
    fun applySeniorAntiLostLock(enabled: Boolean): Result<String> {
        if (!isDeviceOwner()) {
            return Result.failure(IllegalStateException("未激活 Device Owner"))
        }
        return runCatching {
            setRestriction(UserManager.DISALLOW_AIRPLANE_MODE, enabled)
            setRestriction(UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS, enabled)
            setRestriction(UserManager.DISALLOW_FACTORY_RESET, enabled)
            if (enabled) "Device Owner 防失联锁（禁飞行模式/禁改流量/防恢复出厂）已开启"
            else "已解除 Device Owner 防失联锁"
        }
    }

    fun setMobileNetworkConfigLocked(locked: Boolean): Result<String> {
        if (!isDeviceOwner()) {
            return Result.failure(IllegalStateException("未激活 Device Owner"))
        }
        return runCatching {
            setRestriction(UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS, locked)
            if (locked) "Device Owner 已锁定移动网络开关（防老人误开流量）"
            else "Device Owner 已解除移动网络开关锁定"
        }
    }

    fun clearDeviceOwnerForUninstall(trackedHiddenPackages: Set<String> = emptySet()): Result<String> {
        if (!isDeviceOwner()) {
            return Result.failure(IllegalStateException("当前未激活 Device Owner"))
        }
        return runCatching {
            val toRestore = trackedHiddenPackages +
                ProtectedPackages.COMMON_AD_RISK_PACKAGES.map { it.packageName }
            for (pkg in toRestore) {
                runCatching {
                    if (dpm.isApplicationHidden(adminComponent, pkg)) {
                        dpm.setApplicationHidden(adminComponent, pkg, false)
                    }
                }
            }
            setMaintenanceInstallUnlocked(true)
            setRestriction(UserManager.DISALLOW_UNINSTALL_APPS, false)
            setRestriction(UserManager.DISALLOW_AIRPLANE_MODE, false)
            setRestriction(UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS, false)
            setRestriction(UserManager.DISALLOW_FACTORY_RESET, false)
            runCatching { dpm.setUninstallBlocked(adminComponent, context.packageName, false) }
            runCatching { dpm.setUninstallBlocked(adminComponent, "com.tencent.mm", false) }
            @Suppress("DEPRECATION")
            dpm.clearDeviceOwnerApp(context.packageName)
            "已恢复所有隐藏应用并安全解除 Device Owner，现在可正常卸载本应用"
        }
    }

    private fun setRestriction(restriction: String, enabled: Boolean) {
        // Avoid redundant DevicePolicyManager disk writes on every Home onResume when state already matches
        val alreadyEnabled = runCatching {
            dpm.getUserRestrictions(adminComponent).getBoolean(restriction, false)
        }.getOrNull()
        if (alreadyEnabled == enabled) return

        if (enabled) {
            dpm.addUserRestriction(adminComponent, restriction)
        } else {
            dpm.clearUserRestriction(adminComponent, restriction)
        }
    }

    companion object {
        const val ADB_ACTIVATE_COMMAND =
            "adb shell dpm set-device-owner com.qingxiang.launcher/.core.guard.dpc.QingxiangDeviceAdminReceiver"
    }
}
