package com.qingxiang.launcher.core.guard

import org.junit.Assert.assertEquals
import org.junit.Test

class CrashLoopPolicyTest {

    @Test
    fun `escalates from NORMAL to RESET_SAFE_LAYOUT at 2 crashes and EMERGENCY_NATIVE_MODE at 3 crashes within window`() {
        val t0 = 1_000_000L
        val c1 = CrashLoopPolicy.nextCount(0, 0L, t0)
        assertEquals(1, c1)
        assertEquals(CrashRecoveryLevel.NORMAL, CrashLoopPolicy.evaluateLevel(c1, t0, t0 + 1_000L))

        val t1 = t0 + 10_000L
        val c2 = CrashLoopPolicy.nextCount(c1, t0, t1)
        assertEquals(2, c2)
        assertEquals(CrashRecoveryLevel.RESET_SAFE_LAYOUT, CrashLoopPolicy.evaluateLevel(c2, t1, t1 + 1_000L))

        val t2 = t1 + 10_000L
        val c3 = CrashLoopPolicy.nextCount(c2, t1, t2)
        assertEquals(3, c3)
        assertEquals(CrashRecoveryLevel.EMERGENCY_NATIVE_MODE, CrashLoopPolicy.evaluateLevel(c3, t2, t2 + 1_000L))
    }

    @Test
    fun `resets crash count when gap exceeds crash window`() {
        val t0 = 1_000_000L
        val tLater = t0 + CrashLoopPolicy.CRASH_WINDOW_MS + 1_000L
        val count = CrashLoopPolicy.nextCount(previousCount = 2, lastCrashEpochMs = t0, nowEpochMs = tLater)
        assertEquals(1, count)
        assertEquals(CrashRecoveryLevel.NORMAL, CrashLoopPolicy.evaluateLevel(count, tLater, tLater + 500L))
    }

    @Test
    fun `decays stale emergency state back to NORMAL after extended quiet period`() {
        val t0 = 1_000_000L
        val staleNow = t0 + CrashLoopPolicy.CRASH_WINDOW_MS * 4L + 1L
        assertEquals(
            CrashRecoveryLevel.NORMAL,
            CrashLoopPolicy.evaluateLevel(count = 3, lastCrashEpochMs = t0, nowEpochMs = staleNow)
        )
    }

    @Test
    fun `handles backward clock jump safely without locking into emergency mode`() {
        val t0 = 1_000_000L
        assertEquals(
            CrashRecoveryLevel.NORMAL,
            CrashLoopPolicy.evaluateLevel(count = 3, lastCrashEpochMs = t0, nowEpochMs = t0 - 5_000L)
        )
        assertEquals(
            1,
            CrashLoopPolicy.nextCount(previousCount = 2, lastCrashEpochMs = t0, nowEpochMs = t0 - 5_000L)
        )
    }
}
