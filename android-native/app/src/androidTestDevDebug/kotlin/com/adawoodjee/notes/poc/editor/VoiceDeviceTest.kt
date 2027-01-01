package com.adawoodjee.notes.poc.editor

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.adawoodjee.notes.data.db.VoiceDraft
import com.adawoodjee.notes.poc.MainActivity
import com.adawoodjee.notes.poc.NotesApplication
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

class VoiceDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun recoverReviewAndInsertOnce() {
        val app = compose.activity.application as NotesApplication
        check(app.packageName.endsWith(".dev") && app.vault.getSession() == null)
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val available = android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(app)
            android.util.Log.i("NotesVoiceTest", "On-device recognition available = $available")
        }
        val prefs = UiPreferences(app)
        val dao = app.database.noteDao()
        val id = runBlocking {
            val id = app.repository.createBlankNote()
            app.repository.saveNoteBody(id, "<html>\n<h1>Original</h1>\n</html>")
            dao.beginVoice(VoiceDraft(id, "fixture", "Voice sample", 6, "old", 0, 0, "stale"))
            id
        }
        fun waitFor(label: String) {
            compose.waitUntil(10000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        }
        try {
            prefs.rememberOpenNote(id)
            compose.activityRule.scenario.recreate()
            waitFor("Voice sample")
            compose.onNodeWithText("Draft recovered. Check the last words.").assertDoesNotExist()
            compose.onNodeWithContentDescription("Collapse dictation controls").performClick()
            compose.onNodeWithText("Draft recovered. Check the last words.").assertDoesNotExist()
            compose.onNodeWithContentDescription("Review").assertDoesNotExist()
            compose.onNodeWithContentDescription("Expand dictation controls").performClick()
            compose.onNodeWithText("Voice sample").performClick()
            compose.onNode(hasSetTextAction()).performTextReplacement("Revised phrase")
            compose.onNodeWithText("Insert").performClick()
            waitFor("Insert here")
            compose.onNodeWithText("Insert here").performClick()
            compose.waitUntil(8000) { runBlocking { dao.voiceDraft(id) == null } }
            val body = runBlocking { checkNotNull(dao.getNoteById(id)).bodyHtml }
            check("Original" in body && "Voice sample" !in body && body.split("Revised phrase").size == 2)
            compose.onNodeWithContentDescription("Start dictation").assertExists()
        } finally {
            prefs.rememberOpenNote(null)
        }
    }

    @Test fun swipeDownDismissesEmptyAndConfirmsWithWords() {
        val app = compose.activity.application as NotesApplication
        check(app.packageName.endsWith(".dev") && app.vault.getSession() == null)
        val prefs = UiPreferences(app)
        val dao = app.database.noteDao()
        val id = runBlocking {
            val id = app.repository.createBlankNote()
            app.repository.saveNoteBody(id, "<html>\n<h1>Swipe</h1>\n</html>")
            dao.beginVoice(VoiceDraft(id, "fixture", "", 0, "old", 0, 0, "stale"))
            id
        }
        fun waitFor(label: String) {
            compose.waitUntil(10000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        }
        fun swipeAway(x: Float = 0f) {
            compose.onNodeWithContentDescription("Paused").performTouchInput {
                swipe(start = center, end = center + androidx.compose.ui.geometry.Offset(x, if (x == 0f) 500f else 0f),
                    durationMillis = 400)
            }
        }
        try {
            prefs.rememberOpenNote(id)
            compose.activityRule.scenario.recreate()
            waitFor("Swipe to close")
            val centres = listOf("Paused", "Resume", "Collapse dictation controls").map {
                compose.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot.center.y
            } + compose.onNodeWithText("Swipe to close").fetchSemanticsNode().boundsInRoot.center.y
            check(centres.max() - centres.min() <= 2f) { "controls are not on one line: $centres" }
            swipeAway()
            compose.waitUntil(8000) { runBlocking { dao.voiceDraft(id) == null } }
            compose.onNodeWithContentDescription("Start dictation").assertExists()
            runBlocking { dao.beginVoice(VoiceDraft(id, "fixture2", "Words here", 4, "old", 0, 0, "stale")) }
            compose.activityRule.scenario.recreate()
            waitFor("Words here")
            swipeAway()
            waitFor("Discard dictation?")
            compose.onNodeWithText("Keep").performClick()
            waitFor("Words here")
            swipeAway(500f)
            waitFor("Discard dictation?")
            compose.onNodeWithText("Keep").performClick()
            waitFor("Words here")
            compose.onNodeWithContentDescription("Collapse dictation controls").performClick()
            swipeAway(-500f)
            waitFor("Discard dictation?")
            compose.onNodeWithText("Discard").performClick()
            compose.waitUntil(8000) { runBlocking { dao.voiceDraft(id) == null } }
        } finally {
            prefs.rememberOpenNote(null)
        }
    }
}
