package com.qingxiang.launcher.data.prefs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardSettingsMaintenanceTest {

    @Test
    fun `calculates maintenance mode status, remaining seconds, and clamps backward clock jumps`() {
        val now = 1_700_000_000_000L

        val inactive = GuardSettings(maintenanceUntilEpochMs = 0L)
        assertFalse(inactive.isInMaintenance(now))
        assertEquals(0L, inactive.remainingMaintenanceSeconds(now))

        val expired = GuardSettings(maintenanceUntilEpochMs = now - 1L)
        assertFalse(expired.isInMaintenance(now))
        assertEquals(0L, expired.remainingMaintenanceSeconds(now))

        val exactBoundary = GuardSettings(maintenanceUntilEpochMs = now)
        assertFalse(exactBoundary.isInMaintenance(now))
        assertEquals(0L, exactBoundary.remainingMaintenanceSeconds(now))

        val activeHalfSec = GuardSettings(maintenanceUntilEpochMs = now + 500L)
        assertTrue(activeHalfSec.isInMaintenance(now))
        assertEquals(1L, activeHalfSec.remainingMaintenanceSeconds(now))

        val activeTenMin = GuardSettings(maintenanceDurationMinutes = 10, maintenanceUntilEpochMs = now + 600_000L)
        assertTrue(activeTenMin.isInMaintenance(now))
        assertEquals(600L, activeTenMin.remainingMaintenanceSeconds(now))

        // Backward system clock jump: even if untilEpochMs looks 10 days ahead, clamp to 10m + 1m margin
        val clockJumped = GuardSettings(
            maintenanceDurationMinutes = 10,
            maintenanceUntilEpochMs = now + 864_000_000L
        )
        assertEquals(660L, clockJumped.remainingMaintenanceSeconds(now))
    }

    @Test
    fun `defaults enable auto-approve WeChat shortcuts and keep mobile data off`() {
        val defaults = LauncherSettings()
        assertTrue(defaults.autoApproveWeChatShortcut)
        assertTrue(defaults.guard.keepMobileDataOff)
    }
}
