package com.qingxiang.launcher.core.call

import com.qingxiang.launcher.data.db.FamilyContactEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallerNameResolverTest {

    private val family = listOf(
        FamilyContactEntity(
            id = 1,
            displayName = "大儿子",
            phoneNumber = "138-0013-8000",
            wechatSearchName = "张小明",
            wechatBackupName = "Ming"
        ),
        FamilyContactEntity(
            id = 2,
            displayName = "闺女",
            phoneNumber = "+86 13912345678",
            wechatSearchName = "张小红"
        )
    )

    @Test
    fun `normalizes Chinese mobile numbers with country code and separators`() {
        assertEquals("13800138000", CallerNameResolver.normalizePhoneNumber("+86 138-0013-8000"))
        assertEquals("13800138000", CallerNameResolver.normalizePhoneNumber("0086 13800138000"))
        assertEquals("13912345678", CallerNameResolver.normalizePhoneNumber("8613912345678"))
        assertEquals("", CallerNameResolver.normalizePhoneNumber("   "))
    }

    @Test
    fun `prioritizes custom family displayName over system contact name`() {
        val resolved = CallerNameResolver.resolvePhoneCaller(
            incomingNumber = "+86 13800138000",
            familyContacts = family,
            systemContactLookup = { "张小明（通讯录原名）" }
        )
        assertTrue(resolved.isFamilyContact)
        assertEquals("大儿子", resolved.displayName)
        assertEquals(
            "大儿子打来电话了，请注意接听",
            CallerNameResolver.buildPhoneCallAnnouncement(resolved, warnUnknownCaller = true)
        )
    }

    @Test
    fun `falls back to system contact and unknown anti-scam warning`() {
        val sysResolved = CallerNameResolver.resolvePhoneCaller(
            incomingNumber = "13600001111",
            familyContacts = family,
            systemContactLookup = { "社区医生" }
        )
        assertFalse(sysResolved.isFamilyContact)
        assertEquals("社区医生", sysResolved.displayName)

        val unknown = CallerNameResolver.resolvePhoneCaller("17099998888", family)
        assertNull(unknown.displayName)
        assertEquals(
            "有陌生电话打来，请注意防诈骗",
            CallerNameResolver.buildPhoneCallAnnouncement(unknown, warnUnknownCaller = true)
        )
        assertEquals(
            "有电话打来了，请注意接听",
            CallerNameResolver.buildPhoneCallAnnouncement(unknown, warnUnknownCaller = false)
        )
    }

    @Test
    fun `parses WeChat video and voice call notifications and maps custom display name`() {
        val videoByPrimary = CallerNameResolver.parseWeChatIncomingCall(
            title = "张小明",
            text = "邀请你进行视频通话",
            familyContacts = family
        )
        assertNotNull(videoByPrimary)
        assertTrue(videoByPrimary!!.isVideoCall)
        assertTrue(videoByPrimary.matchedFamilyContact)
        assertEquals("大儿子", videoByPrimary.displayName)
        assertEquals(
            "大儿子打来微信视频了，请点击绿色按钮接听",
            CallerNameResolver.buildWeChatCallAnnouncement(videoByPrimary)
        )

        val voiceByBackup = CallerNameResolver.parseWeChatIncomingCall(
            title = "微信",
            text = "Ming 向你发起了语音通话",
            familyContacts = family
        )
        assertNotNull(voiceByBackup)
        assertFalse(voiceByBackup!!.isVideoCall)
        assertEquals("大儿子", voiceByBackup.displayName)
    }

    @Test
    fun `detects ongoing or ended WeChat calls so TTS stops immediately when answered`() {
        assertTrue(CallerNameResolver.isWeChatOngoingOrEndedCall("张小明", "正在视频通话中"))
        assertTrue(CallerNameResolver.isWeChatOngoingOrEndedCall("微信", "语音通话中 00:12"))
        assertTrue(CallerNameResolver.isWeChatOngoingOrEndedCall("张小明", "未接视频通话"))
        assertNull(CallerNameResolver.parseWeChatIncomingCall("张小明", "正在视频通话中", family))
        assertNull(CallerNameResolver.parseWeChatIncomingCall("张小明", "妈，晚上吃什么？", family))
    }
}
