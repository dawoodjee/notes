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
import org.junit.Assert.assertNull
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

    @Test
    fun toggleHighlightAppliesClearsSameHueSwitchesDifferentHueAndSupportsPendingCursor() {
        val initial = "<html>\n<h1>Notes</h1>\n<p>Colour palette test</p>\n</html>"
        editText.loadHtml(initial)

        val paletteStart = editText.text.toString().indexOf("palette")
        val paletteEnd = paletteStart + "palette".length
        editText.setSelection(paletteStart, paletteEnd)
        assertNull(editText.currentStyleState().activeHighlightHue)

        // 1. Toggle PURPLE applies purple highlight
        editText.toggleHighlight(HighlightHue.PURPLE)
        assertEquals(HighlightHue.PURPLE, editText.currentStyleState().activeHighlightHue)
        assertEquals(
            "<html>\n<h1>Notes</h1>\n<p>Colour <span style=\"color: #A740DB; background-color: #A740DB33\">palette</span> test</p>\n</html>",
            editText.flushHtmlNow(),
        )

        // 2. Toggle different hue (MINT) switches highlight hue without leaving duplicate spans
        editText.setSelection(paletteStart, paletteEnd)
        editText.toggleHighlight(HighlightHue.MINT)
        assertEquals(HighlightHue.MINT, editText.currentStyleState().activeHighlightHue)
        assertEquals(
            "<html>\n<h1>Notes</h1>\n<p>Colour <span style=\"color: #00817B; background-color: #00817B33\">palette</span> test</p>\n</html>",
            editText.flushHtmlNow(),
        )

        // 3. applyHighlight(MINT) when already MINT keeps MINT (does not clear)
        editText.setSelection(paletteStart, paletteEnd)
        editText.applyHighlight(HighlightHue.MINT)
        assertEquals(HighlightHue.MINT, editText.currentStyleState().activeHighlightHue)

        // 4. Toggle same hue (MINT) clears highlight back to plain text
        editText.setSelection(paletteStart, paletteEnd)
        editText.toggleHighlight(HighlightHue.MINT)
        assertNull(editText.currentStyleState().activeHighlightHue)
        assertEquals(initial, editText.flushHtmlNow())

        // 5. Collapsed cursor pending highlight toggle applies on subsequent typed text
        val endPos = editText.editableText.length
        editText.setSelection(endPos)
        editText.toggleHighlight(HighlightHue.BLUE)
        assertEquals(HighlightHue.BLUE, editText.currentStyleState().activeHighlightHue)
        editText.editableText.insert(editText.selectionStart, "!")
        assertEquals(
            "<html>\n<h1>Notes</h1>\n<p>Colour palette test<span style=\"color: #006EE7; background-color: #006EE733\">!</span></p>\n</html>",
            editText.flushHtmlNow(),
        )
    }

    @Test
    fun toggleInlineCodeAndSetSoftKeyboardHiddenPreserveFocusAndSelection() {
        val initial = "<html>\n<h1>Code</h1>\n<p>Run gradlew test</p>\n</html>"
        editText.loadHtml(initial)

        val cmdStart = editText.text.toString().indexOf("gradlew")
        val cmdEnd = cmdStart + "gradlew".length
        editText.requestFocus()
        editText.setSelection(cmdStart, cmdEnd)
        assertTrue(editText.hasFocus())

        editText.toggleInlineCode()
        assertTrue(editText.currentStyleState().inlineCode)
        assertEquals(
            "<html>\n<h1>Code</h1>\n<p>Run <code>gradlew</code> test</p>\n</html>",
            editText.flushHtmlNow(),
        )

        // Swapping to format sheet hides soft keyboard WITHOUT clearing focus or losing selection
        editText.setSoftKeyboardHidden(true)
        assertFalse(editText.showSoftInputOnFocus)
        assertTrue("Focus must be preserved when hiding IME for format sheet", editText.hasFocus())
        assertEquals(cmdStart, editText.selectionStart)
        assertEquals(cmdEnd, editText.selectionEnd)

        // Swapping back to keyboard re-enables showSoftInputOnFocus and keeps focus + selection
        editText.setSoftKeyboardHidden(false)
        assertTrue(editText.showSoftInputOnFocus)
        assertTrue(editText.hasFocus())
        assertEquals(cmdStart, editText.selectionStart)
        assertEquals(cmdEnd, editText.selectionEnd)

        // Toggle inline code off restores original HTML
        editText.toggleInlineCode()
        assertFalse(editText.currentStyleState().inlineCode)
        assertEquals(initial, editText.flushHtmlNow())

        // Verify content insets preserve 22dp horizontal padding and set parent clipToPadding = false
        val parentFrame = android.widget.FrameLayout(context).apply {
            clipToPadding = true
            addView(editText)
        }
        val expectedHorizontalPx = Math.round(22f * context.resources.displayMetrics.density)
        editText.setContentInsets(topPx = 64, bottomPx = 120)
        assertFalse(parentFrame.clipToPadding)
        assertEquals(expectedHorizontalPx, editText.paddingLeft)
        assertEquals(expectedHorizontalPx, editText.paddingRight)
        assertEquals(64, editText.paddingTop)
        assertEquals(120, editText.paddingBottom)
    }
}
