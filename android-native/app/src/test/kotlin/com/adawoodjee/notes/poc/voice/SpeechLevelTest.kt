package com.adawoodjee.notes.poc.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechLevelTest {
    @Test fun followsVoicedAmplitudeAndFallsToZeroWithoutSpeech() {
        val level = SpeechLevel()
        val loud = FloatArray(640) { if (it % 2 == 0) 1f else -1f }
        val quiet = FloatArray(640) { 0.02f }

        assertEquals(0f, level.push(loud, voiced = false), 0f)
        val quietLevel = level.push(quiet, voiced = true)
        val loudLevel = level.push(loud, voiced = true)
        assertTrue(quietLevel > 0f)
        assertTrue(loudLevel > quietLevel && loudLevel < 1f)
        repeat(12) { assertTrue(level.push(loud, voiced = true) in 0f..1f) }

        val release = level.push(loud, voiced = false)
        assertTrue(release > 0f && release < loudLevel)
        repeat(12) { level.push(loud, voiced = false) }
        assertEquals(0f, level.push(loud, voiced = false), 0f)
    }
}
