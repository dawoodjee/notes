package com.adawoodjee.notes.poc.editor

import android.graphics.Bitmap
import android.os.SystemClock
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

/** Style cycles and indent changes must refresh the mounted editor, not only a reload. */
class AttachedLinkRefreshTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun findEditor(root: View): NotesEditText? {
        if (root is NotesEditText) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) findEditor(root.getChildAt(i))?.let { return it }
        }
        return null
    }

    @Test fun cycleAndIndentRefreshWithoutReopen() {
        val app = compose.activity.application as NotesApplication
        check(app.packageName.endsWith(".dev") && app.vault.getSession() == null)
        UiPreferences(app).rememberOpenNote(null)
        LinkPreviews.seed("https://example.org",
            LinkPreview("Example", Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)))
        val noteId = runBlocking {
            val id = app.repository.createBlankNote()
            app.repository.saveNoteBody(
                id,
                "<h1>Refresh</h1><p>Before <a href=\"https://example.org\" data-notes-layout=\"square\">Example</a> after</p><p>Next paragraph</p>",
            )
            id
        }
        compose.waitUntil(8000) { compose.onAllNodesWithText("Refresh").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Refresh").performClick()
        compose.waitUntil(8000) { compose.onAllNodesWithContentDescription("Note options").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        SystemClock.sleep(600)

        // Ink size is 0 for TITLE/URL labels, which render as plain text by design.
        fun metrics(): Triple<Int, Float, Int> = compose.runOnIdle {
            val editor = checkNotNull(findEditor(compose.activity.window.decorView))
            val ed = editor.editableText
            val l = checkNotNull(editor.layout)
            val size = ed.getSpans(0, ed.length, LinkInk::class.java).firstOrNull()?.let {
                it.getSize(editor.paint, ed, ed.getSpanStart(it), ed.getSpanEnd(it), null)
            } ?: 0
            var maxLine = 0f
            for (i in 0 until l.lineCount) {
                maxLine = maxOf(maxLine, (l.getLineBottom(i) - l.getLineTop(i)).toFloat())
            }
            Triple(size, maxLine, editor.width - editor.totalPaddingLeft - editor.totalPaddingRight)
        }
        fun cycle(delta: Int) {
            compose.runOnIdle {
                val editor = checkNotNull(findEditor(compose.activity.window.decorView))
                val ed = editor.editableText
                val t = checkNotNull(editor.findLinkAtOffset(ed, ed.indexOf("Example") + 2))
                editor.cycleLink(t, delta)
            }
            compose.waitForIdle()
            SystemClock.sleep(800)
        }
        try {
            val (wideSize, _, available) = metrics()
            check(wideSize > available * 0.9) { "wide card not rendered: $wideSize of $available" }
            cycle(1)
            val (titleSize, maxAfterShrink, _) = metrics()
            val limit = 100 * compose.activity.resources.displayMetrics.density
            check(titleSize == 0) { "TITLE label should render as plain text, got ink $titleSize" }
            check(maxAfterShrink < limit) { "stale tall line after shrinking: $maxAfterShrink" }
            cycle(-1)
            val (wideAgain, _, _) = metrics()
            check(wideAgain > available * 0.9) { "wide card did not return: $wideAgain" }
            compose.runOnIdle {
                val editor = checkNotNull(findEditor(compose.activity.window.decorView))
                editor.setSelection(editor.editableText.indexOf("Example"))
                editor.toggleList("ul")
            }
            compose.waitForIdle()
            SystemClock.sleep(800)
            val (bulletedSize, _, _) = metrics()
            check(bulletedSize in 1 until wideAgain) { "card kept stale width after indent: $bulletedSize" }
        } finally {
            runBlocking { app.repository.deleteNotePermanently(noteId) }
            UiPreferences(app).rememberOpenNote(null)
        }
    }
}
