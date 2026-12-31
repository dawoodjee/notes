package com.adawoodjee.notes.poc.voice

import android.app.Application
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
}
