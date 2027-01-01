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
class LineSwipeDeviceTest {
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

    private fun swipeHorizontal(view: View, startX: Float, endX: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, startX, y, 0)
        view.dispatchTouchEvent(down)
        down.recycle()
        val steps = 4
        for (i in 1..steps) {
            val t = now + i * 25L
            val x = startX + (endX - startX) * (i.toFloat() / steps)
            val move = MotionEvent.obtain(now, t, MotionEvent.ACTION_MOVE, x, y, 0)
            view.dispatchTouchEvent(move)
            move.recycle()
        }
        val up = MotionEvent.obtain(now, now + 120L, MotionEvent.ACTION_UP, endX, y, 0)
        view.dispatchTouchEvent(up)
        up.recycle()
    }

    @Test fun swipeIndentsBulletsAndSwitchesLayoutForNonBullets() {
        val app = compose.activity.application as NotesApplication
        check(app.packageName.endsWith(".dev") && app.vault.getSession() == null)
        UiPreferences(app).rememberOpenNote(null)

        val noteId = runBlocking {
            val id = app.repository.createBlankNote()
            app.repository.saveNoteBody(
                id,
                "<h1>Swipe Note</h1><p>Plain line</p><ul><li>Bullet one</li><li><a href=\"https://example.org\">Bullet two</a></li></ul>",
            )
            id
        }

        compose.waitUntil(8000) {
            compose.onAllNodesWithText("Swipe Note").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Swipe Note").performClick()
        compose.waitUntil(8000) {
            compose.onAllNodesWithContentDescription("Note options").fetchSemanticsNodes().isNotEmpty()
        }

        compose.runOnIdle {
            val editor = checkNotNull(findEditor(compose.activity.window.decorView))
            editor.clearFocus()
            val d = editor.resources.displayMetrics.density
            val l = checkNotNull(editor.layout)
            val ed = checkNotNull(editor.editableText)

            fun lineCenterY(marker: String): Float {
                val off = ed.toString().indexOf(marker)
                val line = l.getLineForOffset(off)
                return editor.totalPaddingTop + (l.getLineTop(line) + l.getLineBottom(line)) / 2f
            }

            // 1. Swipe right on Plain line -> blockquote (without focusing keyboard)
            val plainY = lineCenterY("Plain line")
            swipeHorizontal(editor, 100f * d, 220f * d, plainY)
            check(SpannableHtmlBridge.toDocLines(editor.editableText!!)[1].box == "blockquote")
            check(!editor.isFocused)

            // 2. Swipe left twice on Plain line -> p -> h3
            swipeHorizontal(editor, 220f * d, 100f * d, plainY)
            val plainLine = SpannableHtmlBridge.toDocLines(editor.editableText!!)[1]
            check(plainLine.kind == "p" && plainLine.box.isEmpty())
            swipeHorizontal(editor, 220f * d, 100f * d, plainY)
            check(SpannableHtmlBridge.toDocLines(editor.editableText!!)[1].kind == "h3")

            // 3. Swipe right on Bullet two -> level 1; swipe left -> level 0
            val bulletY = lineCenterY("Bullet two")
            swipeHorizontal(editor, 65f * d, 185f * d, bulletY)
            check(SpannableHtmlBridge.toDocLines(editor.editableText!!)[3].level == 1)
            check(editor.editableText.getSpans(0, editor.length(), LinkMarkSpan::class.java).single().layout.name == "TITLE")
            swipeHorizontal(editor, 220f * d, 100f * d, bulletY)
            check(SpannableHtmlBridge.toDocLines(editor.editableText!!)[3].level == 0)

            // 4. Swipe starting inside 24dp left edge must NOT trigger swipe
            swipeHorizontal(editor, 8f * d, 140f * d, bulletY)
            check(SpannableHtmlBridge.toDocLines(editor.editableText!!)[3].level == 0)
        }

        runBlocking { app.repository.deleteNotePermanently(noteId) }
    }
}
