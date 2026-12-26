package com.qingxiang.launcher.core.rom

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

enum class RomBrand(val displayName: String, val keepAliveTips: List<String>) {
    LUNARIS_AOSP(
        displayName = "LunarisAOSP (Android 15/16)",
        keepAliveTips = listOf(
            "已检测到 LunarisAOSP，可使用上方专属【LunarisAOSP 一键适老化优化】自动切换三键导航、全局大字粗体、精简快捷开关与微信防休眠",
            "类原生自带 Google 语音引擎在国内离线可能无声，建议安装离线中文 TTS（如讯飞语记 / MultiTTS / Sherpa-ONNX）并在系统文字转语音中设为首选",
            "Android 15/16 若无障碍/通知开关变灰，点下方【允许受限制的设置】（Root 模式点一键保活可自动放行）",
            "若激活 Device Owner，请先临时移除 Google 账号，激活后再重新登录；Root 模式下可直接冻结 Play 商店与 Chrome"
        )
    ),
    XIAOMI(
        displayName = "小米 / 红米 (MIUI / HyperOS)",
        keepAliveTips = listOf(
            "应用设置 → 权限管理 → 开启【自启动】与【后台弹出界面】",
            "省电策略设为【无限制】，并在多任务页长按卡片【加锁】",
            "若要激活 Device Owner，请先临时退出小米账号，激活后再重新登录"
        )
    ),
    OPPO_FAMILY(
        displayName = "OPPO / 一加 / 真我 (ColorOS)",
        keepAliveTips = listOf(
            "应用管理 → 耗电管理 → 允许【完全后台行为】与【自启动】",
            "关闭【睡眠待机优化】，并在最近任务页锁定本应用卡片",
            "若系统拦截三方桌面设默认，请在默认应用设置中手动选择【清享桌面】"
        )
    ),
    VIVO_FAMILY(
        displayName = "vivo / iQOO (OriginOS)",
        keepAliveTips = listOf(
            "i管家 → 应用管理 → 权限管理 → 开启【自启动】与【后台弹出界面】",
            "电池设置 → 后台耗电管理 → 允许【后台高耗电】",
            "如系统提示安全风险，请在无障碍设置中勾选信任【清享桌面】"
        )
    ),
    OTHER(
        displayName = "通用安卓设备",
        keepAliveTips = listOf(
            "在系统默认应用中将【清享桌面】设为默认主屏幕应用",
            "在电池优化中将【清享桌面】设为不优化 / 无限制",
            "开启无障碍服务与通知使用权以启用微信直呼与来电播报"
        )
    )
}

object RomHelper {

    private val LUNARIS_SYSTEM_PROPS = listOf(
        "ro.lunaris.version",
        "ro.lunaris.build.version",
        "ro.lunaris.display.version",
        "ro.lunaris.maintainer",
        "ro.lunaris.device",
        "ro.lunaris.buildtype"
    )

    private val LUNARIS_SIGNATURE_PACKAGES = listOf(
        "org.lunaris.settings",
        "org.lunaris.monet",
        "com.lunaris.singularity",
        "io.lunaris.settings"
    )

    fun isLunarisAosp(context: Context? = null): Boolean {
        return detectBrand(context) == RomBrand.LUNARIS_AOSP
    }

    fun detectBrand(context: Context? = null): RomBrand {
        val hasLunarisPkg = context?.let { hasLunarisSignaturePackage(it) } ?: false
        return detectBrandFromProps(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            display = Build.DISPLAY.orEmpty(),
            fingerprint = Build.FINGERPRINT.orEmpty(),
            hasLunarisSystemPackage = hasLunarisPkg,
            propReader = ::readSystemProperty
        )
    }

    /**
     * Strictly distinguishes genuine LunarisAOSP from generic LineageOS/crDroid/OEM ROMs
     * so LunarisAOSP-exclusive UI options ONLY appear on actual LunarisAOSP systems.
     */
    internal fun detectBrandFromProps(
        manufacturer: String,
        brand: String,
        display: String,
        fingerprint: String,
        hasLunarisSystemPackage: Boolean = false,
        propReader: (String) -> String = { "" }
    ): RomBrand {
        val hasLunarisProp = LUNARIS_SYSTEM_PROPS.any { key -> propReader(key).isNotBlank() }
        val modVersion = propReader("ro.modversion")
        val buildDisplayId = propReader("ro.build.display.id")
        val buildSignature = "$display $fingerprint $modVersion $buildDisplayId".lowercase()

        if (hasLunarisProp || hasLunarisSystemPackage || buildSignature.contains("lunaris")) {
            return RomBrand.LUNARIS_AOSP
        }

        val hw = "$manufacturer $brand".lowercase()
        return when {
            hw.contains("xiaomi") || hw.contains("redmi") || hw.contains("poco") -> RomBrand.XIAOMI
            hw.contains("oppo") || hw.contains("oneplus") || hw.contains("realme") -> RomBrand.OPPO_FAMILY
            hw.contains("vivo") || hw.contains("iqoo") -> RomBrand.VIVO_FAMILY
            else -> RomBrand.OTHER
        }
    }

    private fun hasLunarisSignaturePackage(context: Context): Boolean {
        val pm = context.packageManager
        for (pkg in LUNARIS_SIGNATURE_PACKAGES) {
            val found = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
            if (found) return true
        }
        return false
    }

    private fun readSystemProperty(key: String): String {
        return runCatching {
            val cls = Class.forName("android.os.SystemProperties")
            val get = cls.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String).orEmpty()
        }.getOrDefault("")
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openAccessibilitySettings(context: Context) {
        startSafely(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun openNotificationListenerSettings(context: Context) {
        startSafely(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openDefaultHomeSettings(context: Context) {
        startSafely(context, Intent(Settings.ACTION_HOME_SETTINGS))
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val directIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        if (!startSafely(context, directIntent)) {
            startSafely(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    fun openTtsSettings(context: Context) {
        if (!startSafely(context, Intent("com.android.settings.TTS_SETTINGS"))) {
            startSafely(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        startSafely(context, intent)
    }

    /**
     * Opens LunarisAOSP's built-in Launcher3 SettingsActivity (exported via APPLICATION_PREFERENCES)
     * so guardians can toggle off Recents Screenshot / Lens buttons cleanly using native ROM settings.
     */
    fun openLunarisRecentsSettings(context: Context): Boolean {
        val viaPrefAction = Intent(Intent.ACTION_APPLICATION_PREFERENCES).apply {
            setClassName("com.android.launcher3", "com.android.launcher3.settings.SettingsActivity")
        }
        if (startSafely(context, viaPrefAction)) return true
        val direct = Intent().apply {
            setClassName("com.android.launcher3", "com.android.launcher3.settings.SettingsActivity")
        }
        return startSafely(context, direct)
    }

    fun openVendorAutoStartSettings(context: Context) {
        val candidates = when (detectBrand(context)) {
            RomBrand.XIAOMI -> listOf(
                Intent().setComponent(
                    ComponentName(
                        "com.miui.securitycenter",
                        "com.miui.permcenter.autostart.AutoStartManagementActivity"
                    )
                )
            )
            RomBrand.OPPO_FAMILY -> listOf(
                Intent().setComponent(
                    ComponentName(
                        "com.coloros.safecenter",
                        "com.coloros.safecenter.permission.startup.StartupAppListActivity"
                    )
                ),
                Intent().setComponent(
                    ComponentName(
                        "com.oplus.safecenter",
                        "com.oplus.safecenter.permission.startup.StartupAppListActivity"
                    )
                )
            )
            RomBrand.VIVO_FAMILY -> listOf(
                Intent().setComponent(
                    ComponentName(
                        "com.iqoo.secure",
                        "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"
                    )
                ),
                Intent().setComponent(
                    ComponentName(
                        "com.vivo.permissionmanager",
                        "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                    )
                )
            )
            RomBrand.LUNARIS_AOSP,
            RomBrand.OTHER -> emptyList()
        }

        for (intent in candidates) {
            if (startSafely(context, intent)) return
        }
        openAppDetailsSettings(context)
    }

    private fun startSafely(context: Context, intent: Intent): Boolean {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
