package com.adawoodjee.notes.poc.voice

import android.app.Application
import com.adawoodjee.notes.poc.ui.theme.SilenceTimeout
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import org.robolectric.RuntimeEnvironment
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StreamingTranscriptTest {
    @Test fun partialReplacementDoesNotDuplicateCommits() {
        val draft = StreamingTranscript()
        draft.accept(JSONArray("""[{"type":"partial","open":[{"text":"This"}],"tail":[{"text":"might"}]}]"""))
        assertEquals("This might", draft.text)
        draft.accept(JSONArray("""[{"type":"commit","words":[{"text":"This"}]},{"type":"partial","open":[],"tail":[{"text":"works"}]}]"""))
        assertEquals("This works", draft.text)
        draft.accept(JSONArray("""[{"type":"commit","words":[{"text":"works"},{"text":"!","join":true}]},{"type":"partial","open":[],"tail":[]}]"""))
        assertEquals("This works!", draft.text)
    }

    @Test fun sixtySecondsOfConsecutiveSilence() {
        val silence = SilenceWindow()
        repeat(1499) { assertFalse(silence.push(false)) }
        assertFalse(silence.push(true))
        repeat(1499) { assertFalse(silence.push(false)) }
        assertTrue(silence.push(false))
    }

    @Test fun everySilenceChoicePersistsAndCountsFortyMillisecondFrames() {
        val app = RuntimeEnvironment.getApplication()
        val settings = UiPreferences(app)
        assertEquals(60, settings.silenceTimeout.seconds)
        assertEquals(listOf(15, 30, 60, 120, 300), SilenceTimeout.entries.map { it.seconds })
        for (option in SilenceTimeout.entries) {
            settings.silenceTimeout = option
            val seconds = UiPreferences(app).silenceTimeout.seconds
            assertEquals(option.seconds, seconds)
            val window = SilenceWindow(seconds)
            repeat(seconds * 25 - 1) { assertFalse(window.push(false)) }
            assertTrue(window.push(false))
        }
        val prefs = app.getSharedPreferences("notes_poc_ui_prefs", 0)
        prefs.edit().putInt("silence_seconds", Int.MAX_VALUE).apply()
        assertEquals(60, settings.silenceTimeout.seconds)
        prefs.edit().putString("silence_seconds", "bad").apply()
        assertEquals(60, settings.silenceTimeout.seconds)
    }
}
