package com.qingxiang.launcher.core.tts

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class TtsTimeFormatTest {

    @Test
    fun `formats midnight, noon, and evening spoken announcements naturally`() {
        val midnight = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 25, 0, 0, 0)
        }
        assertEquals(
            "现在是凌晨12点整，今天是12月25日，星期五",
            TtsManager.formatCurrentTimeAnnouncement(midnight)
        )

        val noon = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 25, 12, 5, 0)
        }
        assertEquals(
            "现在是中午12点5分，今天是12月25日，星期五",
            TtsManager.formatCurrentTimeAnnouncement(noon)
        )

        val evening = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 25, 20, 35, 0)
        }
        assertEquals(
            "现在是晚上8点35分，今天是12月25日，星期五",
            TtsManager.formatCurrentTimeAnnouncement(evening)
        )
    }

    @Test
    fun `normalizes short Chinese phrases with terminal punctuation for neural TTS stability`() {
        assertEquals("", TtsManager.normalizeForSpeech("   "))
        assertEquals("正在为您打开微信。", TtsManager.normalizeForSpeech("正在为您打开微信"))
        assertEquals("正在为您打开微信。", TtsManager.normalizeForSpeech("正在为您打开微信。"))
        assertEquals("大儿子打来电话了！", TtsManager.normalizeForSpeech("  大儿子打来电话了！ "))
    }
}
