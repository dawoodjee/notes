package com.adawoodjee.notes.poc.editor

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.adawoodjee.notes.poc.MainActivity
import com.adawoodjee.notes.poc.NotesApplication
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

/** Run only in a fresh, unsigned-in dev installation. */
class LinkTapDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun findEditor(root: View): NotesEditText? {
        if (root is NotesEditText) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findEditor(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun tapViewAt(view: View, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, x, y, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    @Test fun tapLinkShowsOptionsEditAndRemoveWithoutTriggeringWhitespace() {
        val app = compose.activity.application as NotesApplication
        check(app.packageName.endsWith(".dev") && app.vault.getSession() == null)
        UiPreferences(app).rememberOpenNote(null)

        val noteId = runBlocking {
            val id = app.repository.createBlankNote()
            app.repository.saveNoteBody(
                id,
                "<h1>Link Note</h1><p>Visit <a href=\"https://example.com\">Example</a></p>",
            )
            id
        }

        compose.waitUntil(8000) {
            compose.onAllNodesWithText("Link Note").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Link Note").performClick()
        compose.waitUntil(8000) {
            compose.onAllNodesWithContentDescription("Note options").fetchSemanticsNodes().isNotEmpty()
        }

        // Wait for layout and tap empty whitespace to the right of the link line -> sheet must NOT open.
        compose.runOnIdle {
            val editor = checkNotNull(findEditor(compose.activity.window.decorView))
            val l = checkNotNull(editor.layout)
            val ed = checkNotNull(editor.editableText)
            val offset = ed.toString().indexOf("Example") + 2
            val line = l.getLineForOffset(offset)
            val y = editor.totalPaddingTop + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
            val rightOfLine = editor.totalPaddingLeft + l.getLineRight(line) + 60f
            tapViewAt(editor, rightOfLine, y)
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Copy link").assertDoesNotExist()

        // Clear focus (reading mode) and tap directly on the link -> sheet opens without keyboard.
        compose.runOnIdle {
            val editor = checkNotNull(findEditor(compose.activity.window.decorView))
            editor.clearFocus()
            val l = checkNotNull(editor.layout)
            val ed = checkNotNull(editor.editableText)
            val offset = ed.toString().indexOf("Example") + 2
            val line = l.getLineForOffset(offset)
            val x = editor.totalPaddingLeft + l.getPrimaryHorizontal(offset)
            val y = editor.totalPaddingTop + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
            tapViewAt(editor, x, y)
        }
        compose.waitUntil(5000) {
            compose.onAllNodesWithContentDescription("Copy link").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("example.com").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithContentDescription("Start dictation").assertDoesNotExist()
        compose.onNodeWithContentDescription("Text styles").assertDoesNotExist()
        for (style in listOf("Title", "URL", "Pill", "Wide")) {
            compose.onNodeWithText(style).assertIsDisplayed().performClick()
        }
        compose.onNodeWithText("Title").assertIsDisplayed()
        compose.onNodeWithText("Edit link").assertDoesNotExist()
        compose.onNodeWithContentDescription("More link options").performClick()
        compose.onNodeWithText("Edit link").assertIsDisplayed()
        compose.onNodeWithText("Remove link").assertIsDisplayed()

        // Edit the link text and URL
        compose.onNodeWithText("Edit link").performClick()
        compose.onNodeWithText("Example").performTextClearance()
        compose.onNodeWithText("Text").performTextInput("Docs")
        compose.onNodeWithText("https://example.com").performTextClearance()
        compose.onNodeWithText("URL").performTextInput("https://docs.example.com")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            val editor = checkNotNull(findEditor(compose.activity.window.decorView))
            check(SpannableHtmlBridge.toHtml(editor.editableText!!).contains("<a href=\"https://docs.example.com\">Docs</a>"))
        }

        compose.runOnIdle {
            checkNotNull(findEditor(compose.activity.window.decorView)).requestFocus()
        }
        compose.waitUntil(5000) {
            compose.onAllNodesWithContentDescription("Text styles").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Start dictation").assertIsDisplayed()
        // Tap updated link and remove it -> text stays, link span is gone
        compose.runOnIdle {
            val editor = checkNotNull(findEditor(compose.activity.window.decorView))
            val l = checkNotNull(editor.layout)
            val ed = checkNotNull(editor.editableText)
            val offset = ed.toString().indexOf("Docs") + 1
            val line = l.getLineForOffset(offset)
            val x = editor.totalPaddingLeft + l.getPrimaryHorizontal(offset)
            val y = editor.totalPaddingTop + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
            tapViewAt(editor, x, y)
        }
        compose.waitUntil(5000) {
            compose.onAllNodesWithContentDescription("More link options").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Start dictation").assertDoesNotExist()
        compose.onNodeWithContentDescription("Text styles").assertDoesNotExist()
        compose.onNodeWithContentDescription("More link options").performClick()
        compose.onNodeWithText("Remove link").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            val editor = checkNotNull(findEditor(compose.activity.window.decorView))
            val html = SpannableHtmlBridge.toHtml(editor.editableText!!)
            check(!html.contains("<a "))
            check(html.contains("Visit Docs"))
        }

        // Clean up note
        runBlocking { app.repository.deleteNotePermanently(noteId) }
    }
}
