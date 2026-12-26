package com.qingxiang.launcher.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
enum class CallActionType(val label: String) {
    WECHAT_VIDEO("微信视频"),
    WECHAT_VOICE("微信语音"),
    PHONE_CALL("拨打电话")
}

@Entity(tableName = "family_contacts")
data class FamilyContactEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    /** Display name shown on home screen and announced via TTS (decoupled from WeChat name). */
    val displayName: String,
    /** Phone number for direct calling and incoming call caller matching. */
    val phoneNumber: String = "",
    /** Unique WeChat ID (微信号) — immune to nickname changes; prioritized during WeChat search. */
    val wechatId: String = "",
    /** Primary WeChat remark or nickname used by Accessibility automation and incoming call matching. */
    val wechatSearchName: String = "",
    /** Optional fallback WeChat name in case the remark was renamed. */
    val wechatBackupName: String = "",
    /** Official Android LauncherApps pinned shortcut ID from WeChat "Add to Home Screen" (0.1s direct chat). */
    val wechatShortcutId: String = "",
    /** True when received from WeChat "Add to Home Screen" / vCard share and awaiting guardian approval in Admin. */
    val isPendingApproval: Boolean = false,
    /** Local file path under filesDir/avatars/ for custom cropped avatar image. */
    val avatarPath: String? = null,
    /** Fallback high-contrast ARGB background color when no custom photo is set. */
    val avatarBgColor: Long = 0xFF1B6B4AL,
    /** Primary action triggered when tapping the card or main button. */
    val defaultAction: CallActionType = CallActionType.WECHAT_VIDEO,
    /** Optional secondary action shown in dual-button mode. */
    val secondaryAction: CallActionType? = CallActionType.PHONE_CALL,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "whitelist_apps")
data class WhitelistAppEntity(
    @PrimaryKey
    val packageName: String,
    /** Custom label shown on home screen (defaults to system app name, editable by guardian). */
    val displayLabel: String,
    val sortOrder: Int = 0,
    val isPinned: Boolean = true
)

@Entity(tableName = "block_logs")
data class BlockLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val packageName: String,
    val appLabel: String,
    val ruleId: String,
    val reason: String,
    val actionTaken: String
)
