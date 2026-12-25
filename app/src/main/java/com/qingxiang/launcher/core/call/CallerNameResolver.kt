package com.qingxiang.launcher.core.call

import com.qingxiang.launcher.data.db.FamilyContactEntity

data class ResolvedPhoneCaller(
    val displayName: String?,
    val isFamilyContact: Boolean
)

data class WeChatIncomingCallInfo(
    val displayName: String,
    val isVideoCall: Boolean,
    val matchedFamilyContact: Boolean
)

/**
 * Pure matching logic for resolving caller display names for both telephony and WeChat calls.
 * Always prioritizes the guardian-defined FamilyContactEntity.displayName.
 */
object CallerNameResolver {

    private val VIDEO_CALL_KEYWORDS = listOf(
        "邀请你进行视频通话",
        "邀请你视频通话",
        "向你发起了视频通话",
        "收到了一条视频通话邀请",
        "视频通话来电",
        "打来视频电话",
        "invited you to a video call"
    )

    private val VOICE_CALL_KEYWORDS = listOf(
        "邀请你进行语音通话",
        "邀请你语音通话",
        "向你发起了语音通话",
        "收到了一条语音通话邀请",
        "语音通话来电",
        "打来语音电话",
        "invited you to a voice call"
    )

    private val ONGOING_OR_ENDED_CALL_KEYWORDS = listOf(
        "通话中",
        "正在视频通话",
        "正在语音通话",
        "未接",
        "已取消",
        "已挂断",
        "对方已取消",
        "in a call",
        "ongoing call"
    )

    fun normalizePhoneNumber(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.length == 13 && digits.startsWith("861") -> digits.substring(2)
            digits.startsWith("0086") && digits.length >= 15 -> digits.substring(4)
            else -> digits
        }
    }

    fun resolvePhoneCaller(
        incomingNumber: String?,
        familyContacts: List<FamilyContactEntity>,
        systemContactLookup: (String) -> String? = { null }
    ): ResolvedPhoneCaller {
        val normalizedIncoming = normalizePhoneNumber(incomingNumber)
        if (normalizedIncoming.isBlank()) {
            return ResolvedPhoneCaller(displayName = null, isFamilyContact = false)
        }

        val matchedFamily = familyContacts.firstOrNull { contact ->
            val normalizedContact = normalizePhoneNumber(contact.phoneNumber)
            normalizedContact.isNotBlank() && (
                normalizedContact == normalizedIncoming ||
                    (normalizedContact.length >= 11 && normalizedIncoming.endsWith(normalizedContact)) ||
                    (normalizedIncoming.length >= 11 && normalizedContact.endsWith(normalizedIncoming))
                )
        }
        if (matchedFamily != null) {
            return ResolvedPhoneCaller(displayName = matchedFamily.displayName, isFamilyContact = true)
        }

        val systemName = incomingNumber?.let(systemContactLookup)?.trim()?.takeIf { it.isNotEmpty() }
        return ResolvedPhoneCaller(displayName = systemName, isFamilyContact = false)
    }

    fun buildPhoneCallAnnouncement(
        caller: ResolvedPhoneCaller,
        warnUnknownCaller: Boolean
    ): String {
        return when {
            !caller.displayName.isNullOrBlank() -> "${caller.displayName}打来电话了，请注意接听"
            warnUnknownCaller -> "有陌生电话打来，请注意防诈骗"
            else -> "有电话打来了，请注意接听"
        }
    }

    fun isWeChatOngoingOrEndedCall(title: String?, text: String?): Boolean {
        val combined = "${title.orEmpty()} ${text.orEmpty()}"
        return ONGOING_OR_ENDED_CALL_KEYWORDS.any { combined.contains(it, ignoreCase = true) }
    }

    fun parseWeChatIncomingCall(
        title: String?,
        text: String?,
        familyContacts: List<FamilyContactEntity>
    ): WeChatIncomingCallInfo? {
        val safeTitle = title?.trim().orEmpty()
        val safeText = text?.trim().orEmpty()
        val combined = "$safeTitle $safeText"
        if (combined.isBlank()) return null

        // Ongoing or missed call notifications must NEVER be treated as incoming rings
        if (isWeChatOngoingOrEndedCall(safeTitle, safeText)) return null

        val isVideo = VIDEO_CALL_KEYWORDS.any { combined.contains(it, ignoreCase = true) }
        val isVoice = !isVideo && VOICE_CALL_KEYWORDS.any { combined.contains(it, ignoreCase = true) }
        if (!isVideo && !isVoice) return null

        val extractedRawName = extractCallerNameFromNotification(safeTitle, safeText)
        val matchedFamily = findMatchingFamilyForWeChat(extractedRawName, familyContacts)

        val finalDisplayName = matchedFamily?.displayName
            ?: extractedRawName.takeIf { it.isNotBlank() }
            ?: "微信好友"

        return WeChatIncomingCallInfo(
            displayName = finalDisplayName,
            isVideoCall = isVideo,
            matchedFamilyContact = matchedFamily != null
        )
    }

    fun buildWeChatCallAnnouncement(info: WeChatIncomingCallInfo): String {
        val callType = if (info.isVideoCall) "微信视频" else "微信语音"
        return "${info.displayName}打来${callType}了，请点击绿色按钮接听"
    }

    private fun extractCallerNameFromNotification(title: String, text: String): String {
        if (title.isNotBlank() && title != "微信" && !title.equals("WeChat", ignoreCase = true)) {
            return title.removeSuffix(":").removeSuffix("：").trim()
        }
        val allKeywords = VIDEO_CALL_KEYWORDS + VOICE_CALL_KEYWORDS
        for (keyword in allKeywords) {
            val idx = text.indexOf(keyword, ignoreCase = true)
            if (idx > 0) {
                return text.substring(0, idx).trim().removeSuffix(":").removeSuffix("：").trim()
            }
        }
        return ""
    }

    private fun findMatchingFamilyForWeChat(
        rawName: String,
        familyContacts: List<FamilyContactEntity>
    ): FamilyContactEntity? {
        if (rawName.isBlank()) return null
        val target = rawName.trim()
        return familyContacts.firstOrNull { contact ->
            (contact.wechatId.isNotBlank() && contact.wechatId.equals(target, ignoreCase = true)) ||
                (contact.wechatSearchName.isNotBlank() && contact.wechatSearchName.equals(target, ignoreCase = true)) ||
                (contact.wechatBackupName.isNotBlank() &&
                    contact.wechatBackupName.equals(target, ignoreCase = true)) ||
                contact.displayName.equals(target, ignoreCase = true)
        }
    }
}
