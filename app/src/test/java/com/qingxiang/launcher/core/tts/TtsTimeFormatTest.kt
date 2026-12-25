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
}
