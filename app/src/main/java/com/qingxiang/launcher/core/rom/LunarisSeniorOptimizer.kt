package com.qingxiang.launcher.core.rom

import com.qingxiang.launcher.core.guard.root.ProtectedPackages
import com.qingxiang.launcher.core.guard.root.RootShellExecutor
import com.qingxiang.launcher.core.guard.root.ShellExecutor
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class LunarisOptimizationOptions(
    val globalLargeBoldFont: Boolean = true,
    val antiTremorAndTimeout: Boolean = true,
    val threeButtonNavigation: Boolean = true,
    val minimalQuickSettingsTiles: Boolean = true,
    val weChatAndLauncherKeepAlive: Boolean = true,
    val fixChinaCaptivePortal: Boolean = true,
    /** Localizes LunarisAOSP Recents bottom "Clear all" button to "全部清除" via official FRRO overlay. */
    val localizeRecentsClearAll: Boolean = true,
    /** Disabled by default: overseas adblock DoT servers may fail Wi-Fi check on Chinese ISPs. */
    val privateDnsAdBlock: Boolean = false,
    val dpcAntiLostLock: Boolean = true,
    val silenceNonWhitelistNotifications: Boolean = false
)

@Serializable
data class LunarisSystemBackup(
    val appliedAtEpochMs: Long = 0L,
    val fontScale: String = "1.0",
    val fontWeightAdjustment: String = "0",
    val longPressTimeout: String = "400",
    val screenOffTimeout: String = "60000",
    val accelerometerRotation: String = "1",
    val windowAnimationScale: String = "1.0",
    val transitionAnimationScale: String = "1.0",
    val animatorDurationScale: String = "1.0",
    val sysuiQsTiles: String = "",
    val wasGesturalNav: Boolean = true,
    val navigationBarKeyOrder: String = "0",
    val vibrateWhenRinging: String = "1",
    val captivePortalHttpUrl: String = "",
    val captivePortalHttpsUrl: String = "",
    val privateDnsMode: String = "opportunistic",
    val privateDnsSpecifier: String = "",
    val silencedPackages: Set<String> = emptySet(),
    val dpcAntiLostApplied: Boolean = false,
    val recentsClearAllLocalizedApplied: Boolean = false
) {
    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun toJson(backup: LunarisSystemBackup): String = json.encodeToString(backup)

        fun fromJsonOrNull(raw: String?): LunarisSystemBackup? {
            if (raw.isNullOrBlank()) return null
            return runCatching { json.decodeFromString<LunarisSystemBackup>(raw) }.getOrNull()
        }
    }
}

data class LunarisOptimizeResult(
    val appliedCount: Int,
    val summary: String,
    val backup: LunarisSystemBackup
)

/**
 * Automated senior-friendly system optimizer tailored for LunarisAOSP (Android 15/16).
 * Always snapshots original values before first mutation and supports safe one-tap restore.
 * Every shell value is strictly validated against allowlists to prevent shell injection.
 */
class LunarisSeniorOptimizer(
    private val appPackageName: String,
    private val shell: ShellExecutor = RootShellExecutor()
) {
    companion object {
        private val SAFE_NUMERIC_REGEX = Regex("^[0-9]+(\\.[0-9]+)?$")
        private val SAFE_QS_TILES_REGEX = Regex("^[a-zA-Z0-9_,./():-]+$")
        private val SAFE_HTTP_URL_REGEX = Regex("^https?://[a-zA-Z0-9._:/-]+$")
        private val SAFE_DNS_MODES = setOf("off", "opportunistic", "hostname")
        const val RECENTS_CLEAR_ALL_OVERLAY_NAME = "qingxiang_recents_zh"
        const val RECENTS_CLEAR_ALL_OVERLAY_ID = "com.android.shell:$RECENTS_CLEAR_ALL_OVERLAY_NAME"

        /** Communication & core packages whose notifications must NEVER be silenced. */
        val ESSENTIAL_NOTIFICATION_PACKAGES: Set<String> = setOf(
            "com.tencent.mm",
            "com.qingxiang.launcher",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.incallui",
            "com.android.mms",
            "com.android.messaging",
            "com.google.android.apps.messaging",
            "com.android.deskclock",
            "com.google.android.deskclock",
            "com.android.settings",
            "com.android.systemui",
            "com.k2fsa.sherpa.onnx.tts.engine"
        )
    }

    suspend fun captureSystemBackup(): LunarisSystemBackup {
        val overlayList = shell.execRoot("cmd overlay list android").stdout
        val isGestural = overlayList.contains("[x] com.android.internal.systemui.navbar.gestural")

        return LunarisSystemBackup(
            appliedAtEpochMs = System.currentTimeMillis(),
            fontScale = readSettingOrDefault("system", "font_scale", "1.0"),
            fontWeightAdjustment = readSettingOrDefault("secure", "font_weight_adjustment", "0"),
            longPressTimeout = readSettingOrDefault("secure", "long_press_timeout", "400"),
            screenOffTimeout = readSettingOrDefault("system", "screen_off_timeout", "60000"),
            accelerometerRotation = readSettingOrDefault("system", "accelerometer_rotation", "1"),
            windowAnimationScale = readSettingOrDefault("global", "window_animation_scale", "1.0"),
            transitionAnimationScale = readSettingOrDefault("global", "transition_animation_scale", "1.0"),
            animatorDurationScale = readSettingOrDefault("global", "animator_duration_scale", "1.0"),
            sysuiQsTiles = readSettingOrDefault("secure", "sysui_qs_tiles", ""),
            wasGesturalNav = isGestural,
            navigationBarKeyOrder = readSettingOrDefault("secure", "navigationbar_key_order", "0"),
            vibrateWhenRinging = readSettingOrDefault("system", "vibrate_when_ringing", "1"),
            captivePortalHttpUrl = readSettingOrDefault("global", "captive_portal_http_url", ""),
            captivePortalHttpsUrl = readSettingOrDefault("global", "captive_portal_https_url", ""),
            privateDnsMode = readSettingOrDefault("global", "private_dns_mode", "opportunistic"),
            privateDnsSpecifier = readSettingOrDefault("global", "private_dns_specifier", "")
        )
    }

    suspend fun applyRootOptimizations(
        options: LunarisOptimizationOptions,
        existingBackup: LunarisSystemBackup?,
        privateDnsHost: String = "dns.adguard-dns.com",
        candidatePackagesToSilence: List<String> = emptyList(),
        whitelistedPackages: Set<String> = emptySet(),
        dpcAntiLostApplied: Boolean = false
    ): Result<LunarisOptimizeResult> {
        if (!ProtectedPackages.isValidPackageName(appPackageName)) {
            return Result.failure(IllegalArgumentException("非法应用包名"))
        }

        // Preserve original pre-optimization snapshot across repeated Apply clicks
        var backup = existingBackup ?: captureSystemBackup()
        val commands = mutableListOf<Pair<String, String>>()

        if (options.globalLargeBoldFont) {
            commands.add("全局大字(1.3x)" to "settings put system font_scale 1.30")
            commands.add("全局粗体" to "settings put secure font_weight_adjustment 300")
        }

        if (options.antiTremorAndTimeout) {
            commands.add("长按防手抖(1秒)" to "settings put secure long_press_timeout 1000")
            commands.add("延长息屏(2分钟)" to "settings put system screen_off_timeout 120000")
            commands.add("锁定竖屏" to "settings put system accelerometer_rotation 0")
            commands.add("减弱窗口动画" to "settings put global window_animation_scale 0.5")
            commands.add("减弱切换动画" to "settings put global transition_animation_scale 0.5")
            commands.add("减弱控件动画" to "settings put global animator_duration_scale 0.5")
        }

        if (options.threeButtonNavigation) {
            commands.add("传统三键导航" to "cmd overlay enable com.android.internal.systemui.navbar.threebutton")
            commands.add("返回键放右侧" to "settings put secure navigationbar_key_order 1")
        }

        if (options.minimalQuickSettingsTiles) {
            commands.add("精简下拉快捷开关" to "settings put secure sysui_qs_tiles flashlight")
        }

        if (options.weChatAndLauncherKeepAlive) {
            commands.add("解锁受限制设置" to "appops set $appPackageName ACCESS_RESTRICTED_SETTINGS allow")
            commands.add("桌面防休眠" to "dumpsys deviceidle whitelist +$appPackageName")
            commands.add("桌面后台保活" to "cmd appops set $appPackageName RUN_ANY_IN_BACKGROUND allow")
            commands.add("微信防休眠" to "dumpsys deviceidle whitelist +com.tencent.mm")
            commands.add("微信后台保活" to "cmd appops set com.tencent.mm RUN_ANY_IN_BACKGROUND allow")
            commands.add("离线TTS防休眠" to "dumpsys deviceidle whitelist +com.k2fsa.sherpa.onnx.tts.engine")
            commands.add("离线TTS后台播放" to "cmd appops set com.k2fsa.sherpa.onnx.tts.engine RUN_ANY_IN_BACKGROUND allow")
            commands.add("关闭勿扰模式" to "cmd notification set_dnd off")
            commands.add("开启来电震动" to "settings put system vibrate_when_ringing 1")
        }

        if (options.fixChinaCaptivePortal) {
            commands.add("开启网络检测" to "settings put global captive_portal_mode 1")
            commands.add("国内HTTP检测" to "settings put global captive_portal_http_url http://connect.rom.miui.com/generate_204")
            commands.add("国内HTTPS检测" to "settings put global captive_portal_https_url https://connect.rom.miui.com/generate_204")
            commands.add("国内备用检测" to "settings put global captive_portal_fallback_url http://connectivitycheck.platform.hicloud.com/generate_204")
        }

        var localizedRecentsOk = false
        if (options.localizeRecentsClearAll) {
            commands.add(
                "生成最近任务汉化叠层" to
                    "cmd overlay fabricate --target com.android.launcher3 --name $RECENTS_CLEAR_ALL_OVERLAY_NAME com.android.launcher3:string/recents_clear_all_title 0x03 '全部清除'"
            )
            commands.add(
                "启用最近任务汉化叠层" to
                    "cmd overlay enable $RECENTS_CLEAR_ALL_OVERLAY_ID"
            )
        }

        if (options.privateDnsAdBlock) {
            val host = privateDnsHost.trim()
            if (!ProtectedPackages.isValidDnsHostname(host)) {
                return Result.failure(IllegalArgumentException("非法私人 DNS 域名: $host"))
            }
            commands.add("开启广告过滤DNS模式" to "settings put global private_dns_mode hostname")
            commands.add("设置广告过滤DNS" to "settings put global private_dns_specifier $host")
        }

        val newlySilenced = mutableSetOf<String>()
        if (options.silenceNonWhitelistNotifications) {
            val safeKeep = ESSENTIAL_NOTIFICATION_PACKAGES + whitelistedPackages + appPackageName
            for (pkg in candidatePackagesToSilence) {
                if (pkg in safeKeep) continue
                if (!ProtectedPackages.isValidPackageName(pkg)) continue
                if (ProtectedPackages.isProtectedFromFreeze(pkg)) continue
                commands.add("静音通知:$pkg" to "cmd appops set $pkg POST_NOTIFICATION ignore")
                commands.add("禁悬浮窗:$pkg" to "cmd appops set $pkg SYSTEM_ALERT_WINDOW deny")
                newlySilenced.add(pkg)
            }
        }

        var succeeded = 0
        val failedLabels = mutableListOf<String>()
        for ((label, cmd) in commands) {
            val res = shell.execRoot(cmd)
            if (res.isSuccess) {
                succeeded++
                if (label == "启用最近任务汉化叠层") {
                    localizedRecentsOk = true
                }
            } else {
                failedLabels.add(label)
            }
        }

        backup = backup.copy(
            appliedAtEpochMs = System.currentTimeMillis(),
            silencedPackages = backup.silencedPackages + newlySilenced,
            dpcAntiLostApplied = backup.dpcAntiLostApplied || dpcAntiLostApplied,
            recentsClearAllLocalizedApplied = backup.recentsClearAllLocalizedApplied || localizedRecentsOk
        )

        val summary = if (failedLabels.isEmpty()) {
            "LunarisAOSP 适老化优化已全部生效（$succeeded 项）"
        } else {
            "已生效 $succeeded 项，${failedLabels.size} 项跳过（${failedLabels.take(3).joinToString("、")}）"
        }
        return Result.success(LunarisOptimizeResult(succeeded, summary, backup))
    }

    suspend fun restoreFromBackup(backup: LunarisSystemBackup): Result<String> {
        val commands = mutableListOf<String>()

        if (SAFE_NUMERIC_REGEX.matches(backup.fontScale)) {
            commands.add("settings put system font_scale ${backup.fontScale}")
        }
        if (SAFE_NUMERIC_REGEX.matches(backup.fontWeightAdjustment)) {
            commands.add("settings put secure font_weight_adjustment ${backup.fontWeightAdjustment}")
        }
        if (SAFE_NUMERIC_REGEX.matches(backup.longPressTimeout)) {
            commands.add("settings put secure long_press_timeout ${backup.longPressTimeout}")
        }
        if (SAFE_NUMERIC_REGEX.matches(backup.screenOffTimeout)) {
            commands.add("settings put system screen_off_timeout ${backup.screenOffTimeout}")
        }
        if (backup.accelerometerRotation == "0" || backup.accelerometerRotation == "1") {
            commands.add("settings put system accelerometer_rotation ${backup.accelerometerRotation}")
        }
        if (SAFE_NUMERIC_REGEX.matches(backup.windowAnimationScale)) {
            commands.add("settings put global window_animation_scale ${backup.windowAnimationScale}")
        }
        if (SAFE_NUMERIC_REGEX.matches(backup.transitionAnimationScale)) {
            commands.add("settings put global transition_animation_scale ${backup.transitionAnimationScale}")
        }
        if (SAFE_NUMERIC_REGEX.matches(backup.animatorDurationScale)) {
            commands.add("settings put global animator_duration_scale ${backup.animatorDurationScale}")
        }
        if (backup.vibrateWhenRinging == "0" || backup.vibrateWhenRinging == "1") {
            commands.add("settings put system vibrate_when_ringing ${backup.vibrateWhenRinging}")
        }

        if (backup.sysuiQsTiles.isNotBlank() && SAFE_QS_TILES_REGEX.matches(backup.sysuiQsTiles)) {
            // Single-quoted safely (SAFE_QS_TILES_REGEX forbids single quotes) so custom(pkg/.Tile) works in sh
            commands.add("settings put secure sysui_qs_tiles '${backup.sysuiQsTiles}'")
        } else {
            commands.add("settings delete secure sysui_qs_tiles")
        }

        if (backup.wasGesturalNav) {
            commands.add("cmd overlay enable com.android.internal.systemui.navbar.gestural")
        }
        if (backup.navigationBarKeyOrder == "0" || backup.navigationBarKeyOrder == "1") {
            commands.add("settings put secure navigationbar_key_order ${backup.navigationBarKeyOrder}")
        }

        if (backup.captivePortalHttpUrl.isNotBlank() && SAFE_HTTP_URL_REGEX.matches(backup.captivePortalHttpUrl)) {
            commands.add("settings put global captive_portal_http_url ${backup.captivePortalHttpUrl}")
        } else {
            commands.add("settings delete global captive_portal_http_url")
        }
        if (backup.captivePortalHttpsUrl.isNotBlank() && SAFE_HTTP_URL_REGEX.matches(backup.captivePortalHttpsUrl)) {
            commands.add("settings put global captive_portal_https_url ${backup.captivePortalHttpsUrl}")
        } else {
            commands.add("settings delete global captive_portal_https_url")
        }

        val dnsMode = backup.privateDnsMode.lowercase()
        if (dnsMode in SAFE_DNS_MODES) {
            commands.add("settings put global private_dns_mode $dnsMode")
        } else {
            commands.add("settings put global private_dns_mode opportunistic")
        }
        if (dnsMode == "hostname" && ProtectedPackages.isValidDnsHostname(backup.privateDnsSpecifier)) {
            commands.add("settings put global private_dns_specifier ${backup.privateDnsSpecifier}")
        }

        if (backup.recentsClearAllLocalizedApplied) {
            commands.add("cmd overlay disable $RECENTS_CLEAR_ALL_OVERLAY_ID")
        }

        for (pkg in backup.silencedPackages) {
            if (ProtectedPackages.isValidPackageName(pkg)) {
                commands.add("cmd appops set $pkg POST_NOTIFICATION allow")
                commands.add("cmd appops set $pkg SYSTEM_ALERT_WINDOW default")
            }
        }

        var restored = 0
        for (cmd in commands) {
            if (shell.execRoot(cmd).isSuccess) restored++
        }
        return Result.success("已还原 LunarisAOSP 原始系统设置（恢复 $restored/${commands.size} 项）")
    }

    private suspend fun readSettingOrDefault(namespace: String, key: String, fallback: String): String {
        val res = shell.execRoot("settings get $namespace $key")
        val value = res.stdout.trim()
        return if (res.isSuccess && value.isNotBlank() && value != "null") value else fallback
    }
}
