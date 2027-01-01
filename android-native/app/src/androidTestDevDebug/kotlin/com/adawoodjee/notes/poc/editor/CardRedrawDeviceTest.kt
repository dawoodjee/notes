package com.adawoodjee.notes.poc.editor

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import com.adawoodjee.notes.poc.MainActivity
import com.adawoodjee.notes.poc.NotesApplication
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Compares pixels, because the layout can be right while Android still shows cached text in
 * its old place. Uses the real clock: Compose's test rule holds frames back.
 */
class CardRedrawDeviceTest {
    @get:Rule val rule = ActivityScenarioRule(MainActivity::class.java)
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as NotesApplication
    private val url = "https://redraw.example.org"

    private fun find(root: View): NotesEditText? {
        if (root is NotesEditText) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i))?.let { return it }
        return null
    }

    private fun <T> editor(block: (NotesEditText) -> T): T? {
        var result: T? = null
        rule.scenario.onActivity { find(it.window.decorView)?.takeIf { e -> e.layout != null }?.let { e -> result = block(e) } }
        return result
    }

    private fun reopen() {
        rule.scenario.recreate()
        val end = SystemClock.uptimeMillis() + 8000
        while (editor { true } == null) { check(SystemClock.uptimeMillis() < end); SystemClock.sleep(50) }
        SystemClock.sleep(900)
    }

    private fun capture(): Bitmap {
        SystemClock.sleep(900)
        return inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
    }

    private fun differences(a: Bitmap, b: Bitmap): Int {
        var count = 0
        for (y in a.height / 8 until a.height * 3 / 4 step 2) for (x in 0 until a.width * 9 / 10 step 2) {
            if (a.getPixel(x, y) != b.getPixel(x, y)) count++
        }
        return count
    }

    private fun liveMatchesReopened(body: String, vararg changes: (NotesEditText) -> Unit) {
        check(app.packageName.endsWith(".dev") && app.vault.getSession() == null)
        val prefs = UiPreferences(app)
        val id = runBlocking {
            app.repository.createBlankNote().also { app.repository.saveNoteBody(it, "<html>\n<h1>Redraw</h1>\n$body\n</html>") }
        }
        try {
            prefs.rememberOpenNote(id)
            reopen()
            lateinit var live: Bitmap
            for (change in changes) { editor(change); live = capture() }
            SystemClock.sleep(600)
            reopen()
            assertEquals("pixels that only a reopen corrects", 0, differences(live, capture()))
        } finally {
            LinkPreviews.evict(url)
            prefs.rememberOpenNote(null)
            runBlocking { app.repository.deleteNotePermanently(id) }
        }
    }

    private fun arrive(title: String, image: Bitmap?): (NotesEditText) -> Unit = {
        LinkPreviews.seed(url, LinkPreview(title, image))
        it.refreshLinks(url)
    }

    @Test fun textMovesWhenALatePreviewGrowsTheCard() = liveMatchesReopened(
        "<p><a href=\"$url\" data-notes-layout=\"square\">$url</a></p>\n" + "<p>Text below the card</p>\n".repeat(40),
        arrive("Alps", null),
        arrive("Alps", Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888)),
    )

    @Test fun textMovesWhenABlockStyleChangesHeight() = liveMatchesReopened(
        "<p>Style me</p>\n" + "<p>Text below</p>\n".repeat(40),
        { it.setSelection(it.editableText.indexOf("Style")); it.setBlockStyle("h2") },
        { it.setBlockStyle("h1") },
        { it.clearFocus() },
    )
}
