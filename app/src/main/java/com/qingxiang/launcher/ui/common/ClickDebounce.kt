package com.qingxiang.launcher.ui.common

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * Shared throttle clock across the entire HomeScreen so trembling hands cannot
 * simultaneously trigger two cards or both primary & secondary call buttons.
 */
class GlobalClickThrottle(private val cooldownMs: Long = 800L) {
    private var lastClickElapsedMs: Long = 0L

    fun tryAcquire(): Boolean {
        val now = SystemClock.elapsedRealtime()
        return if (now - lastClickElapsedMs >= cooldownMs) {
            lastClickElapsedMs = now
            true
        } else {
            false
        }
    }
}

@Composable
fun rememberGlobalClickThrottle(cooldownMs: Long = 800L): GlobalClickThrottle {
    return remember(cooldownMs) { GlobalClickThrottle(cooldownMs) }
}

val AVATAR_COLOR_PALETTE: List<Long> = listOf(
    0xFF146C43L, // Deep Jade
    0xFF1557B0L, // Royal Blue
    0xFFB45309L, // Warm Amber
    0xFF9D174DL, // Rose Plum
    0xFF5B21B6L, // Deep Violet
    0xFF0F766EL, // Teal
    0xFFB91C1CL, // Crimson
    0xFF374151L  // Slate
)
