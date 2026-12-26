package com.qingxiang.launcher.data.repo

import com.qingxiang.launcher.data.db.CallActionType
import com.qingxiang.launcher.data.db.FamilyContactEntity
import com.qingxiang.launcher.data.db.WhitelistAppEntity
import com.qingxiang.launcher.data.prefs.CardInteractionMode
import com.qingxiang.launcher.data.prefs.ClockFormatMode
import com.qingxiang.launcher.data.prefs.FontScaleLevel
import com.qingxiang.launcher.data.prefs.HomeScrollDirection
import com.qingxiang.launcher.data.prefs.HomeSectionOrder
import com.qingxiang.launcher.data.prefs.LauncherSettings
import com.qingxiang.launcher.data.prefs.ThemeMode
import com.qingxiang.launcher.data.prefs.TtsSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    @Test
    fun `exports and imports settings cleanly while excluding PIN secrets and local avatar paths`() {
        val settings = LauncherSettings(
            isSetupCompleted = true,
            pinHash = "SECRET_PIN_HASH",
            pinSalt = "SECRET_PIN_SALT",
            recoveryHash = "SECRET_RECOVERY_HASH",
            recoverySalt = "SECRET_RECOVERY_SALT",
            fontScale = FontScaleLevel.HUGE,
            themeMode = ThemeMode.HIGH_CONTRAST_DARK,
            cardInteractionMode = CardInteractionMode.DUAL_BUTTON,
            clockFormatMode = ClockFormatMode.HOUR_12,
            homeSectionOrder = HomeSectionOrder.APPS_FIRST,
            homeScrollDirection = HomeScrollDirection.HORIZONTAL,
            tts = TtsSettings(
                masterEnabled = true,
                speakPhoneIncoming = false,
                speakWeChatIncoming = true,
                speechRate = 0.8f
            )
        )
        val contacts = listOf(
            FamilyContactEntity(
                id = 1,
                displayName = "大儿子",
                phoneNumber = "13800138000",
                wechatId = "zhangxiaoming_wx",
                wechatSearchName = "张小明",
                wechatBackupName = "Ming",
                avatarPath = "/data/user/0/com.qingxiang.launcher/files/avatars/secret.jpg",
                defaultAction = CallActionType.WECHAT_VIDEO,
                secondaryAction = CallActionType.PHONE_CALL,
                sortOrder = 0
            )
        )
        val apps = listOf(
            WhitelistAppEntity(packageName = "com.tencent.mm", displayLabel = "微信", sortOrder = 0)
        )

        val json = BackupCodec.exportToJson(settings, contacts, apps, nowEpochMs = 1_700_000_000L)

        // Security assertion: secrets & device-specific local paths must NEVER leak into exported JSON
        assertFalse(json.contains("SECRET_PIN_HASH"))
        assertFalse(json.contains("SECRET_RECOVERY_HASH"))
        assertFalse(json.contains("secret.jpg"))

        val imported = BackupCodec.importFromJson(json).getOrThrow()
        assertEquals(FontScaleLevel.HUGE, imported.fontScale)
        assertEquals(ThemeMode.HIGH_CONTRAST_DARK, imported.themeMode)
        assertEquals(CardInteractionMode.DUAL_BUTTON, imported.cardInteractionMode)
        assertEquals(ClockFormatMode.HOUR_12, imported.clockFormatMode)
        assertEquals(HomeSectionOrder.APPS_FIRST, imported.homeSectionOrder)
        assertEquals(HomeScrollDirection.HORIZONTAL, imported.homeScrollDirection)
        assertEquals(false, imported.tts.speakPhoneIncoming)
        assertEquals(1, imported.contacts.size)
        assertEquals("大儿子", imported.contacts.first().displayName)
        assertEquals("zhangxiaoming_wx", imported.contacts.first().wechatId)
        assertEquals("Ming", imported.contacts.first().wechatBackupName)
        assertEquals(1, imported.whitelistApps.size)
        assertEquals("com.tencent.mm", imported.whitelistApps.first().packageName)
    }

    @Test
    fun `persists minimal avatar-only card mode and auto-approve WeChat shortcut flag`() {
        val settings = LauncherSettings(
            cardInteractionMode = CardInteractionMode.SINGLE_TAP_MINIMAL,
            autoApproveWeChatShortcut = false
        )
        val json = BackupCodec.exportToJson(settings, emptyList(), emptyList(), nowEpochMs = 1_700_000_000L)
        val imported = BackupCodec.importFromJson(json).getOrThrow()
        assertEquals(CardInteractionMode.SINGLE_TAP_MINIMAL, imported.cardInteractionMode)
        assertFalse(imported.autoApproveWeChatShortcut)
    }

    @Test
    fun `rejects malformed JSON and unsupported future schema versions`() {
        assertTrue(BackupCodec.importFromJson("{bad json").isFailure)
        assertTrue(BackupCodec.importFromJson("""{"schemaVersion": 99}""").isFailure)
    }
}
