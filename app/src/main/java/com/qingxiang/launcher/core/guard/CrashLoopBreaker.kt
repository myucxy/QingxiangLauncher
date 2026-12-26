package com.qingxiang.launcher.core.guard

import android.content.Context

enum class CrashRecoveryLevel {
    NORMAL,
    RESET_SAFE_LAYOUT,
    EMERGENCY_NATIVE_MODE
}

/** Pure-Kotlin policy so crash-loop escalation & decay windows are JVM unit-testable. */
object CrashLoopPolicy {
    const val CRASH_WINDOW_MS = 45_000L
    const val LAYOUT_RESET_THRESHOLD = 2
    const val EMERGENCY_MODE_THRESHOLD = 3

    fun nextCount(previousCount: Int, lastCrashEpochMs: Long, nowEpochMs: Long): Int {
        return if (lastCrashEpochMs > 0L && (nowEpochMs - lastCrashEpochMs) in 0L..CRASH_WINDOW_MS) {
            previousCount + 1
        } else {
            1
        }
    }

    fun evaluateLevel(count: Int, lastCrashEpochMs: Long, nowEpochMs: Long): CrashRecoveryLevel {
        if (count <= 0 || lastCrashEpochMs <= 0L) return CrashRecoveryLevel.NORMAL
        if (nowEpochMs < lastCrashEpochMs || (nowEpochMs - lastCrashEpochMs) > CRASH_WINDOW_MS * 4L) {
            return CrashRecoveryLevel.NORMAL
        }
        return when {
            count >= EMERGENCY_MODE_THRESHOLD -> CrashRecoveryLevel.EMERGENCY_NATIVE_MODE
            count >= LAYOUT_RESET_THRESHOLD -> CrashRecoveryLevel.RESET_SAFE_LAYOUT
            else -> CrashRecoveryLevel.NORMAL
        }
    }
}

/**
 * Last-line fail-safe guard for an elderly user living alone:
 * Tracks rapid consecutive startup crashes in lightweight SharedPreferences (zero Room/DataStore/Compose
 * dependency). If the launcher crashes 3 times inside 45s, MainActivity opens a pure native Android
 * emergency fallback screen (Dialer / 120 / 110 / WeChat / Reset / Home Switcher) so the phone is
 * NEVER soft-bricked into an infinite Home crash loop even when Device Owner is active.
 */
object CrashLoopBreaker {
    private const val PREFS_NAME = "qingxiang_safe_recovery"
    private const val KEY_COUNT = "crash_count"
    private const val KEY_LAST_MS = "last_crash_ms"

    fun installUncaughtHandler(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { recordCrash(appContext) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun recordCrash(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prevCount = prefs.getInt(KEY_COUNT, 0)
        val lastMs = prefs.getLong(KEY_LAST_MS, 0L)
        val next = CrashLoopPolicy.nextCount(prevCount, lastMs, nowMs)
        // Synchronous commit() is intentional inside UncaughtExceptionHandler before process death
        prefs.edit()
            .putInt(KEY_COUNT, next)
            .putLong(KEY_LAST_MS, nowMs)
            .commit()
    }

    fun currentLevel(context: Context, nowMs: Long = System.currentTimeMillis()): CrashRecoveryLevel {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(KEY_COUNT, 0)
        val lastMs = prefs.getLong(KEY_LAST_MS, 0L)
        return CrashLoopPolicy.evaluateLevel(count, lastMs, nowMs)
    }

    fun markHealthyBoot(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_COUNT, 0)
            .putLong(KEY_LAST_MS, 0L)
            .apply()
    }
}
