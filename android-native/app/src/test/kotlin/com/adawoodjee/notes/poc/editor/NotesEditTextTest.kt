package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.content.Context
import android.text.Spanned
import android.view.inputmethod.BaseInputConnection
import androidx.test.core.app.ApplicationProvider
import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.DocUnit
import com.adawoodjee.notes.core.document.HtmlCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class NotesEditTextTest {

    private lateinit var context: Context
    private lateinit var editText: NotesEditText

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        editText = NotesEditText(context).apply {
            reduceMotion = true
        }
    }

    @Test
    fun loadsHtmlAndFlushHtmlNowRoundtripsWithoutSpuriousDirtyEvents() {
        var dirtySignals = 0
        editText.onContentDirty = { dirtySignals++ }

        val html = """
            <html>
            <h1>Grocery List</h1>
            <p>Pick up <b>fresh</b> produce:</p>
            <ul data-type="checkbox">
            <li checked>Avocados</li>
            <li>Limes</li>
            </ul>
            </html>
        """.trimIndent()

        editText.loadHtml(html)

        assertEquals("loadHtml must not emit spurious dirty callbacks", 0, dirtySignals)
        assertFalse(editText.canUndo)
        assertFalse(editText.canRedo)
        assertEquals(html, editText.flushHtmlNow())
    }

    @Test
    fun toggleBoldAppliesAndRemovesBoldSpanAndSupportsUndoRedo() {
        val initial = "<html>\n<h1>Title</h1>\n<p>Hello world</p>\n</html>"
        editText.loadHtml(initial)

        val textStr = editText.text.toString()
        val worldStart = textStr.indexOf("world")
        val worldEnd = worldStart + "world".length
        editText.setSelection(worldStart, worldEnd)

        editText.toggleBold()
        val boldHtml = editText.flushHtmlNow()
        assertEquals("<html>\n<h1>Title</h1>\n<p>Hello <b>world</b></p>\n</html>", boldHtml)
        assertTrue(editText.currentStyleState().bold)
        assertTrue(editText.canUndo)

        // Undo restores unbolded state
        editText.undo()
        assertEquals(initial, editText.flushHtmlNow())
        assertTrue(editText.canRedo)

        // Redo reapplies bold
        editText.redo()
        assertEquals(boldHtml, editText.flushHtmlNow())

        // Toggling bold again removes bold cleanly
        val afterRedoStr = editText.text.toString()
        val s = afterRedoStr.indexOf("world")
        editText.setSelection(s, s + "world".length)
        editText.toggleBold()
        assertEquals(initial, editText.flushHtmlNow())
    }

    @Test
    fun toggleCheckboxListIndentOutdentAndSetBlockStyleWorkCleanly() {
        val initial = "<html>\n<h1>Tasks</h1>\n<p>Buy milk</p>\n</html>"
        editText.loadHtml(initial)

        val milkPos = editText.text.toString().indexOf("Buy milk")
        editText.setSelection(milkPos + 2)

        editText.toggleList("checkbox")
        assertEquals(
            "<html>\n<h1>Tasks</h1>\n<ul data-type=\"checkbox\">\n<li>Buy milk</li>\n</ul>\n</html>",
            editText.flushHtmlNow(),
        )
        assertEquals("checkbox", editText.currentStyleState().listKind)
        assertEquals(0, editText.currentStyleState().listLevel)

        editText.indentList()
        editText.indentList()
        assertEquals(2, editText.currentStyleState().listLevel)
        assertEquals(
            "<html>\n<h1>Tasks</h1>\n<ul data-indent=\"2\" data-type=\"checkbox\">\n<li>Buy milk</li>\n</ul>\n</html>",
            editText.flushHtmlNow(),
        )

        editText.outdentList()
        assertEquals(1, editText.currentStyleState().listLevel)

        editText.setBlockStyle("h2")
        assertEquals(2, editText.currentStyleState().headingLevel)
        assertEquals("<html>\n<h1>Tasks</h1>\n<h2>Buy milk</h2>\n</html>", editText.flushHtmlNow())

        editText.undo()
        assertEquals(1, editText.currentStyleState().listLevel)
        assertEquals("checkbox", editText.currentStyleState().listKind)
    }

    @Test
    fun smartEnterExitsEmptyListContinuesNonEmptyListAndClearsHeadingOnNextLine() {
        editText.loadHtml("<html>\n<h1>Title</h1>\n</html>")

        // Enter at end of h1 creates plain <p> on next line (no stuck heading)
        editText.setSelection(editText.text!!.length)
        editText.editableText.insert(editText.selectionStart, "\n")
        assertEquals(0, editText.currentStyleState().headingLevel)
        editText.editableText.insert(editText.selectionStart, "First task")

        // Turn second line into checked checkbox and press Enter -> new line is unchecked checkbox
        editText.toggleList("checkbox")
        val cbSpan = editText.editableText
            .getSpans(0, editText.editableText.length, CheckboxListSpan::class.java)
            .single()
        cbSpan.checked = true

        editText.setSelection(editText.editableText.length)
        editText.editableText.insert(editText.selectionStart, "\n")
        assertEquals("checkbox", editText.currentStyleState().listKind)
        assertEquals(
            "<html>\n<h1>Title</h1>\n<ul data-type=\"checkbox\">\n<li checked>First task</li>\n<li></li>\n</ul>\n</html>",
            editText.flushHtmlNow(),
        )

        // Indent empty checkbox to level 1, then press Enter -> outdents to level 0
        editText.indentList()
        assertEquals(1, editText.currentStyleState().listLevel)
        editText.editableText.insert(editText.selectionStart, "\n")
        assertEquals(0, editText.currentStyleState().listLevel)
        assertEquals("checkbox", editText.currentStyleState().listKind)

        // Press Enter again on level-0 empty checkbox -> exits list to plain <p> (<br>)
        editText.editableText.insert(editText.selectionStart, "\n")
        assertEquals(null, editText.currentStyleState().listKind)
        assertEquals(
            "<html>\n<h1>Title</h1>\n<ul data-type=\"checkbox\">\n<li checked>First task</li>\n</ul>\n<br>\n</html>",
            editText.flushHtmlNow(),
        )
    }

    @Test
    fun applyRemoteUpdateUpdatesWhenIdleAndSkipsWhenComposingOrActivelyTyping() {
        editText.loadHtml("<html>\n<h1>Local</h1>\n<p>Body</p>\n</html>")
        editText.setSelection(3)

        val remoteLines = listOf(
            DocLine(kind = "h1", units = "Remote".map { DocUnit(it.toString()) }),
            DocLine(kind = "p", units = "Updated body".map { DocUnit(it.toString()) }),
        )

        // Idle and not composing => succeeds and preserves clamped selection
        assertTrue(editText.isUserTypingIdle())
        assertFalse(editText.isComposing())
        assertTrue(editText.applyRemoteUpdate(remoteLines))
        assertEquals("<html>\n<h1>Remote</h1>\n<p>Updated body</p>\n</html>", editText.flushHtmlNow())
        assertEquals(3, editText.selectionStart)

        // Active IME composition => refuses remote update
        val composingMarker = Any()
        editText.editableText.setSpan(composingMarker, 0, 6, Spanned.SPAN_COMPOSING or Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        assertTrue(editText.isComposing())

        val newerLines = listOf(
            DocLine(kind = "h1", units = "Blocked".map { DocUnit(it.toString()) }),
        )
        assertFalse(editText.applyRemoteUpdate(newerLines))
        BaseInputConnection.removeComposingSpans(editText.editableText)
        assertFalse(editText.isComposing())

        // User just typed (< 1500ms idle) => refuses remote update
        editText.editableText.insert(editText.editableText.length, "!")
        assertFalse(editText.isUserTypingIdle(1500L))
        assertFalse(editText.applyRemoteUpdate(newerLines))
    }
}
