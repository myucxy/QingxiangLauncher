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
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupContactItem(
    val displayName: String,
    val phoneNumber: String = "",
    val wechatId: String = "",
    val wechatSearchName: String = "",
    val wechatBackupName: String = "",
    val avatarBgColor: Long = 0xFF1B6B4AL,
    val defaultAction: CallActionType = CallActionType.WECHAT_VIDEO,
    val secondaryAction: CallActionType? = CallActionType.PHONE_CALL,
    val sortOrder: Int = 0
)

@Serializable
data class BackupAppItem(
    val packageName: String,
    val displayLabel: String,
    val sortOrder: Int = 0
)

/**
 * Portable JSON backup format. Intentionally excludes PIN/recovery hashes and
 * device-local avatar file paths for security and cross-device portability.
 */
@Serializable
data class BackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAt: Long = System.currentTimeMillis(),
    val fontScale: FontScaleLevel = FontScaleLevel.EXTRA_LARGE,
    val themeMode: ThemeMode = ThemeMode.WARM_LIGHT,
    val cardInteractionMode: CardInteractionMode = CardInteractionMode.SINGLE_TAP_DEFAULT,
    val clockFormatMode: ClockFormatMode = ClockFormatMode.HOUR_12,
    val homeSectionOrder: HomeSectionOrder = HomeSectionOrder.CONTACTS_FIRST,
    val homeScrollDirection: HomeScrollDirection = HomeScrollDirection.VERTICAL,
    val autoApproveWeChatShortcut: Boolean = true,
    val tts: TtsSettings = TtsSettings(),
    val customWeChatRuleJson: String = "",
    val customGuardRulesJson: String = "",
    val contacts: List<BackupContactItem> = emptyList(),
    val whitelistApps: List<BackupAppItem> = emptyList()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

object BackupCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportToJson(
        settings: LauncherSettings,
        contacts: List<FamilyContactEntity>,
        apps: List<WhitelistAppEntity>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): String {
        val payload = BackupPayload(
            exportedAt = nowEpochMs,
            fontScale = settings.fontScale,
            themeMode = settings.themeMode,
            cardInteractionMode = settings.cardInteractionMode,
            clockFormatMode = settings.clockFormatMode,
            homeSectionOrder = settings.homeSectionOrder,
            homeScrollDirection = settings.homeScrollDirection,
            autoApproveWeChatShortcut = settings.autoApproveWeChatShortcut,
            tts = settings.tts,
            customWeChatRuleJson = settings.guard.customWeChatRuleJson,
            customGuardRulesJson = settings.guard.customGuardRulesJson,
            contacts = contacts.map {
                BackupContactItem(
                    displayName = it.displayName,
                    phoneNumber = it.phoneNumber,
                    wechatId = it.wechatId,
                    wechatSearchName = it.wechatSearchName,
                    wechatBackupName = it.wechatBackupName,
                    avatarBgColor = it.avatarBgColor,
                    defaultAction = it.defaultAction,
                    secondaryAction = it.secondaryAction,
                    sortOrder = it.sortOrder
                )
            },
            whitelistApps = apps.map {
                BackupAppItem(
                    packageName = it.packageName,
                    displayLabel = it.displayLabel,
                    sortOrder = it.sortOrder
                )
            }
        )
        return json.encodeToString(payload)
    }

    fun importFromJson(rawJson: String): Result<BackupPayload> = runCatching {
        val parsed = json.decodeFromString<BackupPayload>(rawJson)
        require(parsed.schemaVersion in 1..BackupPayload.CURRENT_SCHEMA_VERSION) {
            "不支持的备份版本: v${parsed.schemaVersion}"
        }
        parsed
    }
}
