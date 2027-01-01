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
class WideVisualCheck {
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

    @Test fun preview() {
        val app = compose.activity.application as NotesApplication
        check(app.packageName.endsWith(".dev") && app.vault.getSession() == null)
        UiPreferences(app).rememberOpenNote(null)
        LinkPreviews.seed("https://example.org",
            LinkPreview("Dolomites", android.graphics.Bitmap.createBitmap(64, 36, android.graphics.Bitmap.Config.ARGB_8888)))

        LinkPreviews.fail("https://i.o")
        val noteId = runBlocking {
            val id = app.repository.createBlankNote()
            app.repository.saveNoteBody(
                id,
                "<h1>Link Note</h1><p>Before the preview <a href=\"https://example.org\" data-notes-layout=\"square\">Dolomites</a> After the preview</p><p>Next paragraph</p>" +
                    "<p>Short <a href=\"https://i.o\" data-notes-layout=\"pill\">https://i.o</a> link</p><p>Inline <code>git push origin</code> here</p>" +
                    "<blockquote><p>The mountains are calling and I must go. Every walk begins with a single step.</p><p></p><p>John Muir</p></blockquote>" +
                    "<codeblock><p>fun trail(): List&lt;Point&gt; {</p><p>    return map { it.elevate() }.filter { it.height &gt; 2000 }</p><p></p><p>    // ALPHA omega 0O 1lI</p><p>}</p></codeblock>",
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


        fun shot(name: String) {
            compose.waitForIdle()
            SystemClock.sleep(320)
            val screen = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            app.openFileOutput(name, 0).use { screen.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        compose.runOnIdle {
            val editor = checkNotNull(findEditor(compose.activity.window.decorView))
            editor.requestFocus()
            editor.setSelection(editor.editableText.indexOf("Dolomites") + 9)
            app.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(editor, 0)
        }
        SystemClock.sleep(550)
        shot("wide1.png")
        shot("wide2.png")
        compose.runOnIdle {
            val editor = checkNotNull(findEditor(compose.activity.window.decorView))
            val l = editor.layout
            val row = l.getLineForOffset(editor.editableText.indexOf("Dolomites"))
            tapViewAt(editor,editor.totalPaddingLeft+l.getLineRight(row)/2,
                editor.totalPaddingTop+(l.getLineTop(row)+l.getLineBottom(row))/2f)
        }
        compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("Copy link").fetchSemanticsNodes().isNotEmpty() }
        shot("popup.png")
        SystemClock.sleep(900)
        shot("settled.png")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.runOnIdle {
            val editor = checkNotNull(findEditor(compose.activity.window.decorView))
            var p = editor.parent
            while (p != null && p !is NotesScrollContainer) p = p.parent
            (p as? NotesScrollContainer)?.fullScroll(android.view.View.FOCUS_DOWN)
        }
        SystemClock.sleep(400)
        shot("blocks.png")
        runBlocking { app.repository.deleteNotePermanently(noteId) }
    }

    @Test fun dictation() {
        val app = compose.activity.application as NotesApplication
        check(app.packageName.endsWith(".dev") && app.vault.getSession() == null)
        val dao = app.database.noteDao()
        fun shot(name: String) {
            compose.waitForIdle()
            SystemClock.sleep(320)
            val screen = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            app.openFileOutput(name, 0).use { screen.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        fun draft(words: String): String = runBlocking {
            val id = app.repository.createBlankNote()
            app.repository.saveNoteBody(id, "<html>\n<h1>Dictation</h1>\n</html>")
            dao.beginVoice(com.adawoodjee.notes.data.db.VoiceDraft(id, "shot", words, 6, "old", 0, 0, "stale"))
            id
        }
        val ids = mutableListOf<String>()
        try {
            for ((name, words) in listOf("empty" to "", "words" to "Meet at the trailhead by seven and bring the spare rope, the map and two bottles of water")) {
                val id = draft(words).also(ids::add)
                UiPreferences(app).rememberOpenNote(id)
                compose.activityRule.scenario.recreate()
                compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Paused").fetchSemanticsNodes().isNotEmpty() }
                shot("voice-$name.png")
            }
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            shot("voice-confirm.png")
            compose.onNodeWithText("Keep").performClick()
            compose.onNodeWithContentDescription("Collapse dictation controls").performClick()
            shot("voice-small.png")
        } finally {
            runBlocking { ids.forEach { app.repository.deleteNotePermanently(it) } }
            UiPreferences(app).rememberOpenNote(null)
        }
    }
}
