package com.adawoodjee.notes.poc.ui.voice

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.adawoodjee.notes.poc.ui.theme.NotesTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-mdpi")
class VoiceControlsTest {
    @get:Rule val compose = createComposeRule()
    private var discarded = 0

    private fun show(words: String) {
        compose.setContent {
            NotesTheme {
                VoiceControls(words, "", false, false, 0L, null, {}, { discarded++ }, {})
            }
        }
    }

    private fun drag(x: Float) {
        compose.onNodeWithContentDescription("Paused").performTouchInput {
            swipe(center, center + Offset(x, 0f), 300)
        }
        compose.waitForIdle()
    }

    @Test fun shortDragReturnsAndRightSwipeClosesEmptyDraft() {
        show("")
        drag(35f)
        assertEquals(0, discarded)
        drag(160f)
        assertEquals(1, discarded)
    }

    @Test fun leftSwipeOnPillAsksBeforeDiscardingWords() {
        show("Keep me")
        compose.onNodeWithContentDescription("Collapse dictation controls").performClick()
        drag(-160f)
        compose.onNodeWithText("Discard dictation?").assertIsDisplayed()
        compose.onNodeWithText("Keep").performClick()
        assertEquals(0, discarded)
    }
}
