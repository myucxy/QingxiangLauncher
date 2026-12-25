package com.qingxiang.launcher.core.tts

import com.qingxiang.launcher.data.prefs.TtsSettings

/**
 * Pure policy for evaluating whether incoming call TTS should be muted during night DND hours.
 */
object NightDndPolicy {

    fun isInNightDnd(
        currentHourOfDay: Int,
        enabled: Boolean,
        startHour: Int,
        endHour: Int
    ): Boolean {
        if (!enabled) return false
        val hour = currentHourOfDay.coerceIn(0, 23)
        val start = startHour.coerceIn(0, 23)
        val end = endHour.coerceIn(0, 23)
        if (start == end) return false
        return if (start < end) {
            hour in start until end
        } else {
            // Spans midnight, e.g., 22:00 -> 07:00
            hour >= start || hour < end
        }
    }

    fun isInNightDnd(currentHourOfDay: Int, settings: TtsSettings): Boolean {
        return isInNightDnd(
            currentHourOfDay = currentHourOfDay,
            enabled = settings.nightDndEnabled,
            startHour = settings.nightDndStartHour,
            endHour = settings.nightDndEndHour
        )
    }
}
