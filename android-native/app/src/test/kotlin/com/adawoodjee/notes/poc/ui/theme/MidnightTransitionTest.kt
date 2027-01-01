package com.adawoodjee.notes.poc.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MidnightTransitionTest {

    @Test
    fun lerpNotesColorsInterpolatesBetweenLightAndMidnight() {
        assertEquals(MossLightColors, lerpNotesColors(MossLightColors, MidnightColors, 0f))
        assertEquals(MidnightColors, lerpNotesColors(MossLightColors, MidnightColors, 1f))

        val mid = lerpNotesColors(MossLightColors, MidnightColors, 0.4f)
        assertFalse(mid.isDark)
        assertTrue(mid.background.red < MossLightColors.background.red)
        assertTrue(mid.background.red > MidnightColors.background.red)

        val pastHalf = lerpNotesColors(MossLightColors, MidnightColors, 0.6f)
        assertTrue(pastHalf.isDark)
    }
}
