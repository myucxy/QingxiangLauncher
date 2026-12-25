package com.qingxiang.launcher.core.tts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NightDndPolicyTest {

    @Test
    fun `handles overnight midnight wrap-around window 22 to 7`() {
        assertTrue(NightDndPolicy.isInNightDnd(22, enabled = true, startHour = 22, endHour = 7))
        assertTrue(NightDndPolicy.isInNightDnd(23, enabled = true, startHour = 22, endHour = 7))
        assertTrue(NightDndPolicy.isInNightDnd(0, enabled = true, startHour = 22, endHour = 7))
        assertTrue(NightDndPolicy.isInNightDnd(6, enabled = true, startHour = 22, endHour = 7))

        assertFalse(NightDndPolicy.isInNightDnd(7, enabled = true, startHour = 22, endHour = 7))
        assertFalse(NightDndPolicy.isInNightDnd(12, enabled = true, startHour = 22, endHour = 7))
        assertFalse(NightDndPolicy.isInNightDnd(21, enabled = true, startHour = 22, endHour = 7))
    }

    @Test
    fun `handles same-day window and disabled state`() {
        assertTrue(NightDndPolicy.isInNightDnd(13, enabled = true, startHour = 13, endHour = 15))
        assertTrue(NightDndPolicy.isInNightDnd(14, enabled = true, startHour = 13, endHour = 15))
        assertFalse(NightDndPolicy.isInNightDnd(15, enabled = true, startHour = 13, endHour = 15))
        assertFalse(NightDndPolicy.isInNightDnd(23, enabled = false, startHour = 22, endHour = 7))
        assertFalse(NightDndPolicy.isInNightDnd(10, enabled = true, startHour = 10, endHour = 10))
    }
}
