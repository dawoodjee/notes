package com.adawoodjee.notes.poc.ui.theme

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MidnightScheduleTest {

    private val zone = ZoneId.of("UTC")

    @Test
    fun nightWindowCovers21To06AndExcludesDaytime() {
        for (h in listOf(21, 22, 23, 0, 1, 2, 3, 4, 5)) {
            assertTrue("Expected night at hour $h", MidnightSchedule.isNightWindow(h))
        }
        for (h in 6..20) {
            assertFalse("Expected day at hour $h", MidnightSchedule.isNightWindow(h))
        }
    }

    @Test
    fun nightWindowKeyGroupsLateEveningAndEarlyMorningTogether() {
        val late = ZonedDateTime.of(2026, 12, 30, 22, 30, 0, 0, zone)
        val early = ZonedDateTime.of(2026, 12, 31, 2, 15, 0, 0, zone)
        val morning = ZonedDateTime.of(2026, 12, 31, 6, 0, 0, 0, zone)
        val evening = ZonedDateTime.of(2026, 12, 30, 20, 59, 0, 0, zone)

        assertEquals("2026-12-30", MidnightSchedule.nightWindowKey(late))
        assertEquals("2026-12-30", MidnightSchedule.nightWindowKey(early))
        assertNull(MidnightSchedule.nightWindowKey(morning))
        assertNull(MidnightSchedule.nightWindowKey(evening))
    }

    @Test
    fun evaluateActivatesRespectsDismissalAndRestoresUserThemeAfterNight() {
        // Activates automatically during night when enabled
        assertEquals(
            MidnightSchedule.Action.ActivateMidnight,
            MidnightSchedule.evaluate(
                autoEnabled = true,
                currentPreset = ThemePreset.LIME,
                previousPreset = ThemePreset.LIME,
                wasNightActivated = false,
                dismissedNightKey = null,
                currentNightKey = "2026-12-30",
            ),
        )

        // Respects user dismissing Midnight for the rest of tonight
        assertEquals(
            MidnightSchedule.Action.NoChange,
            MidnightSchedule.evaluate(
                autoEnabled = true,
                currentPreset = ThemePreset.LIME,
                previousPreset = ThemePreset.LIME,
                wasNightActivated = false,
                dismissedNightKey = "2026-12-30",
                currentNightKey = "2026-12-30",
            ),
        )

        // Restores previous theme after 6 AM
        assertEquals(
            MidnightSchedule.Action.RestoreTheme(ThemePreset.LIME),
            MidnightSchedule.evaluate(
                autoEnabled = true,
                currentPreset = ThemePreset.MIDNIGHT,
                previousPreset = ThemePreset.LIME,
                wasNightActivated = true,
                dismissedNightKey = null,
                currentNightKey = null,
            ),
        )

        // Does not disturb manual daytime Midnight
        assertEquals(
            MidnightSchedule.Action.NoChange,
            MidnightSchedule.evaluate(
                autoEnabled = true,
                currentPreset = ThemePreset.MIDNIGHT,
                previousPreset = ThemePreset.MINIMAL,
                wasNightActivated = false,
                dismissedNightKey = null,
                currentNightKey = null,
            ),
        )
    }

    @Test
    fun headerIconVisibilityHonorsToggleAndNightWindow() {
        assertTrue(MidnightSchedule.shouldShowHeaderIcon(iconEnabled = true, inNightWindow = true, currentPreset = ThemePreset.MOSS))
        assertFalse(MidnightSchedule.shouldShowHeaderIcon(iconEnabled = true, inNightWindow = false, currentPreset = ThemePreset.MOSS))
        assertTrue(MidnightSchedule.shouldShowHeaderIcon(iconEnabled = true, inNightWindow = false, currentPreset = ThemePreset.MIDNIGHT))
        assertFalse(MidnightSchedule.shouldShowHeaderIcon(iconEnabled = false, inNightWindow = true, currentPreset = ThemePreset.MIDNIGHT))
    }
}
