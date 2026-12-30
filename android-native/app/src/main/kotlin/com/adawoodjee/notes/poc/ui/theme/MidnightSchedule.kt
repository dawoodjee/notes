package com.adawoodjee.notes.poc.ui.theme

import java.time.ZonedDateTime

/**
 * Pure-Kotlin schedule evaluator for automatic Midnight mode and the quiet late-night header icon.
 * Default window: 21:00 (9 PM) through 06:00 (6 AM) local time.
 */
object MidnightSchedule {

    const val DEFAULT_START_HOUR: Int = 21
    const val DEFAULT_END_HOUR: Int = 6

    sealed interface Action {
        data object ActivateMidnight : Action
        data class RestoreTheme(val preset: ThemePreset) : Action
        data object NoChange : Action
    }

    fun isNightWindow(
        hour: Int,
        startHour: Int = DEFAULT_START_HOUR,
        endHour: Int = DEFAULT_END_HOUR,
    ): Boolean {
        val h = hour.coerceIn(0, 23)
        return if (startHour > endHour) {
            h >= startHour || h < endHour
        } else {
            h in startHour until endHour
        }
    }

    /**
     * Returns a stable key representing the current night window (using the evening's calendar date),
     * so 23:30 and 01:30 of the same night share one key. Returns null outside the night window.
     */
    fun nightWindowKey(
        now: ZonedDateTime,
        startHour: Int = DEFAULT_START_HOUR,
        endHour: Int = DEFAULT_END_HOUR,
    ): String? {
        val hour = now.hour
        if (!isNightWindow(hour, startHour, endHour)) return null
        val anchorDate = if (startHour > endHour && hour < endHour) {
            now.toLocalDate().minusDays(1)
        } else {
            now.toLocalDate()
        }
        return anchorDate.toString()
    }

    fun evaluate(
        autoEnabled: Boolean,
        currentPreset: ThemePreset,
        previousPreset: ThemePreset,
        wasNightActivated: Boolean,
        dismissedNightKey: String?,
        currentNightKey: String?,
    ): Action {
        val inNight = currentNightKey != null
        if (inNight) {
            if (autoEnabled && currentPreset != ThemePreset.MIDNIGHT && dismissedNightKey != currentNightKey) {
                return Action.ActivateMidnight
            }
            return Action.NoChange
        }
        if (currentPreset == ThemePreset.MIDNIGHT && wasNightActivated) {
            val target = if (previousPreset == ThemePreset.MIDNIGHT) ThemePreset.MOSS else previousPreset
            return Action.RestoreTheme(target)
        }
        return Action.NoChange
    }

    fun shouldShowHeaderIcon(
        iconEnabled: Boolean,
        inNightWindow: Boolean,
        currentPreset: ThemePreset,
    ): Boolean = iconEnabled && (inNightWindow || currentPreset == ThemePreset.MIDNIGHT)
}
