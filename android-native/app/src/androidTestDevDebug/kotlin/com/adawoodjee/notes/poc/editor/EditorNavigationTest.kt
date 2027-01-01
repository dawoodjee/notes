package com.adawoodjee.notes.poc.editor

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.adawoodjee.notes.poc.MainActivity
import com.adawoodjee.notes.poc.NotesApplication
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

/** Run only in a fresh, unsigned-in dev installation. */
class EditorNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun createFindReopenAndLeave() {
        val app = compose.activity.application as NotesApplication
        val prefs = UiPreferences(app)
        check(app.packageName.endsWith(".dev") && app.vault.getSession() == null)
        check(prefs.openNoteId(null) == null)
        fun awaitButton(label: String) {
            compose.waitUntil(8000) {
                compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
            }
        }
        fun awaitKeyboard() {
            compose.waitUntil(5000) {
                var visible = false
                compose.activityRule.scenario.onActivity {
                    val insets = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)
                    visible = insets?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
                }
                visible
            }
        }
        awaitButton("New note")
        compose.onNodeWithContentDescription("New note").performClick()
        awaitButton("Note options")
        compose.waitUntil(5000) {
            var focused = false
            compose.activityRule.scenario.onActivity { focused = it.currentFocus is NotesEditText }
            focused
        }
        awaitKeyboard()
        val id = checkNotNull(prefs.openNoteId(null))
        check(prefs.openNoteId("other") == null)
        compose.runOnIdle {
            val editor = compose.activity.currentFocus as NotesEditText
            check(editor.selectionStart == 0 && editor.selectionEnd == 0)
            editor.editableText.insert(0, "Synthetic title")
        }
        compose.onNodeWithContentDescription("Note options").performClick()
        compose.onNodeWithText("Find").performClick()
        val field = compose.onNodeWithContentDescription("Find in note")
        compose.waitUntil(5000) {
            compose.onAllNodes(hasContentDescription("Find in note") and isFocused()).fetchSemanticsNodes().isNotEmpty()
        }
        awaitKeyboard()
        field.assertIsFocused().performTextInput("title")
        field.assertTextContains("title")
        compose.onNodeWithContentDescription("Done").performClick()
        compose.waitUntil(6000) {
            runBlocking { app.repository.getNote(id)?.title == "Synthetic title" }
        }

        compose.activityRule.scenario.recreate()
        awaitButton("Note options")
        compose.runOnIdle { check(compose.activity.currentFocus !is NotesEditText) }
        compose.onNodeWithContentDescription("Back to notes").performClick()
        awaitButton("New note")
        check(prefs.openNoteId(null) == null)
        runBlocking { app.repository.trashNote(id) }
        prefs.rememberOpenNote(id)
        compose.activityRule.scenario.recreate()
        awaitButton("New note")
        check(prefs.openNoteId(null) == null)
        prefs.rememberOpenNote("missing")
        compose.activityRule.scenario.recreate()
        awaitButton("New note")
        check(prefs.openNoteId(null) == null)
    }
}
