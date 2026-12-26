package com.qingxiang.launcher.data.prefs

import kotlinx.serialization.Serializable

@Serializable
enum class FontScaleLevel(val label: String, val multiplier: Float) {
    LARGE("大字", 1.0f),
    EXTRA_LARGE("超大字", 1.15f),
    HUGE("特大字", 1.30f)
}

@Serializable
enum class ThemeMode(val label: String) {
    WARM_LIGHT("暖白高对比"),
    HIGH_CONTRAST_DARK("深黑高对比")
}

@Serializable
enum class CardInteractionMode(val label: String) {
    SINGLE_TAP_DEFAULT("单按钮一键直呼（显示 1 个大按钮）"),
    SINGLE_TAP_MINIMAL("纯头像极简（隐藏按钮，点击直接微信视频）"),
    DUAL_BUTTON("双大按钮（微信视频 + 电话/语音）")
}

@Serializable
enum class ClockFormatMode(val label: String) {
    HOUR_12("12小时制（上午/下午）"),
    HOUR_24("24小时制")
}

@Serializable
enum class HomeSectionOrder(val label: String) {
    CONTACTS_FIRST("亲友通话在前"),
    APPS_FIRST("常用软件在前")
}

@Serializable
enum class HomeScrollDirection(val label: String) {
    VERTICAL("上下滑动"),
    HORIZONTAL("左右滑动翻页")
}

@Serializable
data class TtsSettings(
    val masterEnabled: Boolean = true,
    val speakOnTap: Boolean = true,
    val speakTimeOnTap: Boolean = true,
    val speakPhoneIncoming: Boolean = true,
    val speakUnknownCallerWarning: Boolean = true,
    val speakWeChatIncoming: Boolean = true,
    val speechRate: Float = 0.9f,
    val nightDndEnabled: Boolean = true,
    val nightDndStartHour: Int = 22,
    val nightDndEndHour: Int = 7
)

@Serializable
data class GuardSettings(
    val accessibilityBlockInstaller: Boolean = true,
    val accessibilityBlockDownloadPopup: Boolean = true,
    val accessibilitySkipAds: Boolean = true,
    val maintenanceDurationMinutes: Int = 10,
    val maintenanceUntilEpochMs: Long = 0L,
    val customWeChatRuleJson: String = "",
    val customGuardRulesJson: String = "",
    val dpcHiddenPackages: Set<String> = emptySet(),
    val rootFrozenPackages: Set<String> = emptySet(),
    val maintenanceTempUnfrozenPackages: Set<String> = emptySet(),
    val rootPrivateDnsEnabled: Boolean = false,
    val rootPrivateDnsHost: String = "dns.alidns.com",
    val rootPreviouslyGranted: Boolean = false,
    val rootAutoHealEnabled: Boolean = true,
    val keepMobileDataOff: Boolean = true,
    val lunarisBackupJson: String = ""
) {
    fun isInMaintenance(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        return remainingMaintenanceSeconds(nowEpochMs) > 0L
    }

    /**
     * Clamps remaining duration against maintenanceDurationMinutes + 60s margin
     * so backward system clock jumps cannot keep maintenance mode unlocked forever.
     */
    fun remainingMaintenanceSeconds(nowEpochMs: Long = System.currentTimeMillis()): Long {
        if (maintenanceUntilEpochMs <= 0L) return 0L
        val diffMs = maintenanceUntilEpochMs - nowEpochMs
        if (diffMs <= 0L) return 0L
        val maxAllowedMs = (maintenanceDurationMinutes.coerceIn(1, 60) * 60_000L) + 60_000L
        val clampedMs = diffMs.coerceAtMost(maxAllowedMs)
        return (clampedMs + 999L) / 1000L
    }
}

data class LauncherSettings(
    val isSetupCompleted: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val recoveryHash: String = "",
    val recoverySalt: String = "",
    val pinFailedAttempts: Int = 0,
    val pinLockedUntilEpochMs: Long = 0L,
    val fontScale: FontScaleLevel = FontScaleLevel.EXTRA_LARGE,
    val themeMode: ThemeMode = ThemeMode.WARM_LIGHT,
    val cardInteractionMode: CardInteractionMode = CardInteractionMode.SINGLE_TAP_DEFAULT,
    val clockFormatMode: ClockFormatMode = ClockFormatMode.HOUR_12,
    val homeSectionOrder: HomeSectionOrder = HomeSectionOrder.CONTACTS_FIRST,
    val homeScrollDirection: HomeScrollDirection = HomeScrollDirection.VERTICAL,
    val autoApproveWeChatShortcut: Boolean = true,
    val tts: TtsSettings = TtsSettings(),
    val guard: GuardSettings = GuardSettings()
) {
    val hasPinConfigured: Boolean
        get() = pinHash.isNotBlank() && pinSalt.isNotBlank()

    fun pinLockoutRemainingSeconds(nowEpochMs: Long = System.currentTimeMillis()): Long {
        val diff = pinLockedUntilEpochMs - nowEpochMs
        return if (diff > 0L) (diff + 999L) / 1000L else 0L
    }
}
