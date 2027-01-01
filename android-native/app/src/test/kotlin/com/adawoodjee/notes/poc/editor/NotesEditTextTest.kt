package com.adawoodjee.notes.poc.editor

import com.adawoodjee.notes.poc.ui.theme.LinkStyle
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Spanned
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import android.text.style.UpdateLayout
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import androidx.test.core.app.ApplicationProvider
import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.DocUnit
import com.adawoodjee.notes.core.document.FindReplace
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.TextBlockSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class NotesEditTextTest {

    private lateinit var context: Context
    private lateinit var editText: NotesEditText

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        editText = NotesEditText(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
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

    private fun typeAtCursor(input: String) {
        editText.editableText.insert(editText.selectionStart, input)
    }

    private fun lineKinds() = SpannableHtmlBridge.toDocLines(editText.editableText).map { it.kind }

    @Test
    fun dashSpaceStartsListAndEmptyReturnExitsBetweenStyledNeighbors() {
        editText.loadHtml("<html>\n<h1>Title</h1>\n<br>\n<p><b>After</b></p>\n</html>")
        editText.setSelection(6)
        typeAtCursor("-")
        typeAtCursor(" ")
        assertEquals("dash", editText.currentStyleState().listKind)
        assertEquals(6, editText.selectionStart)
        typeAtCursor("One")
        typeAtCursor("\n")
        assertEquals(listOf("h1", "dash", "dash", "p"), lineKinds())
        typeAtCursor("\n")
        assertEquals(listOf("h1", "dash", "p", "p"), lineKinds())
        assertEquals("Title\nOne\n\nAfter", editText.text.toString())
        val saved = editText.flushHtmlNow()
        assertTrue(saved.contains("<b>After</b>"))
        editText.loadHtml(saved)
        assertEquals(listOf("h1", "dash", "p", "p"), lineKinds())
    }

    @Test
    fun literalHyphensPasteAndEditingSpacesDoNotReformatProse() {
        for (value in listOf("well-known", "a-b", " -", "--", "x -", "1-2")) {
            editText.loadHtml("<html>\n<p>$value</p>\n</html>")
            val position = value.lastIndexOf('-') + 1
            editText.setSelection(position)
            typeAtCursor(" ")
            editText.editableText.delete(position, position + 1)
            assertEquals(value, editText.text.toString())
            assertNull(editText.currentStyleState().listKind)
        }
        editText.setSelection(0)
        typeAtCursor("- pasted ")
        assertEquals("- pasted 1-2", editText.text.toString())
    }

    @Test
    fun dashShortcutAtStartOfExistingContentPreservesMarksAndUndo() {
        editText.loadHtml("<html>\n<p><b>Milk</b></p>\n</html>")
        editText.setSelection(0)
        typeAtCursor("- ")
        assertEquals(listOf("dash"), lineKinds())
        assertEquals("Milk", editText.text.toString())
        assertTrue(editText.flushHtmlNow().contains("<b>Milk</b>"))
        editText.undo()
        assertEquals("- Milk", editText.text.toString())
        assertNull(editText.currentStyleState().listKind)
        editText.redo()
        assertEquals(listOf("dash"), lineKinds())
    }

    @Test
    fun backspaceAtMarkerOutdentsThenUnlistsWithoutJoiningNeighbors() {
        for (kind in listOf("ul", "dash", "ol", "checkbox")) {
            editText.loadHtml("<html>\n<p>Before</p>\n<p>Middle</p>\n<p>After</p>\n</html>")
            editText.setSelection(7)
            editText.toggleList(kind)
            editText.indentList()
            val connection = editText.onCreateInputConnection(android.view.inputmethod.EditorInfo())!!
            connection.deleteSurroundingText(1, 0)
            assertEquals(kind, editText.currentStyleState().listKind)
            assertEquals(0, editText.currentStyleState().listLevel)
            connection.deleteSurroundingTextInCodePoints(1, 0)
            assertNull(editText.currentStyleState().listKind)
            assertEquals("Before\nMiddle\nAfter", editText.text.toString())
        }
    }

    @Test
    fun whitespaceOnlyItemsExitAndMixedListNeighborsRemainIndependent() {
        for (kind in listOf("ul", "dash", "ol", "checkbox")) {
            editText.loadHtml("<html>\n<p>A</p>\n<br>\n<p>B</p>\n</html>")
            editText.setSelection(0)
            editText.toggleList("ol")
            editText.setSelection(3)
            editText.toggleList("checkbox")
            editText.setSelection(2)
            editText.toggleList(kind)
            typeAtCursor("  ")
            typeAtCursor("\n")
            assertEquals("A\n\nB", editText.text.toString())
            assertEquals(listOf("ol", "p", "checkbox"), lineKinds())
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun finalEmptyListMarkerDrawsWithoutAddingPlaceholderText() {
        for (kind in listOf("dash", "ul", "ol", "checkbox")) {
            editText.loadHtml("<html>\n<p>First</p>\n<br>\n</html>")
            editText.setSelection(editText.length())
            editText.toggleList(kind)
            editText.isCursorVisible = false
            editText.measure(MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY))
            editText.layout(0, 0, 600, 300)
            val bitmap = Bitmap.createBitmap(600, 300, Bitmap.Config.ARGB_8888)
            editText.draw(Canvas(bitmap))
            val top = editText.totalPaddingTop + editText.layout.getLineTop(1)
            val bottom = editText.totalPaddingTop + editText.layout.getLineBottom(1)
            assertTrue("Missing final $kind", (top until bottom).any { y ->
                (0 until 150).any { x -> bitmap.getPixel(x, y) != 0 }
            })
            assertEquals("First\n", editText.text.toString())
            assertEquals(kind, lineKinds().last())
        }
    }

    @Test
    fun emptyDashSurvivesSaveAndBackspaceDoesNotTouchNextBullet() {
        editText.loadHtml("<html>\n<p>A</p>\n<br>\n<p>B</p>\n</html>")
        editText.setSelection(3)
        editText.toggleList("ul")
        editText.setSelection(2)
        typeAtCursor("- ")
        editText.loadHtml(editText.flushHtmlNow())
        assertEquals(listOf("p", "dash", "ul"), lineKinds())
        editText.setSelection(2)
        val del = android.view.KeyEvent.KEYCODE_DEL
        editText.onKeyDown(del, android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, del))
        assertEquals(listOf("p", "p", "ul"), lineKinds())
        assertEquals("A\n\nB", editText.text.toString())
    }

    @Test
    fun splittingDashAndEditingItsLeadingSpacesKeepsOnlyOneMarkerPerLine() {
        editText.loadHtml("<html>\n<p>OneTwo</p>\n<p>Next</p>\n</html>")
        editText.setSelection(3)
        editText.toggleList("dash")
        typeAtCursor("\n")
        typeAtCursor(" ")
        editText.editableText.delete(4, 5)
        assertEquals("One\nTwo\nNext", editText.text.toString())
        assertEquals(listOf("dash", "dash", "p"), lineKinds())
        assertEquals(2, editText.editableText.getSpans(0, 7, ListLineSpan::class.java).size)
        editText.setSelection(4)
        typeAtCursor("- ")
        assertEquals("One\n- Two\nNext", editText.text.toString())
        assertEquals(listOf("dash", "dash", "p"), lineKinds())
    }

    @Test
    fun deletingSeparatorBetweenDifferentListsKeepsOnlyLeftMarker() {
        editText.loadHtml("<html>\n<p>A</p>\n<p>B</p>\n<p>C</p>\n</html>")
        editText.setSelection(0)
        editText.toggleList("dash")
        editText.setSelection(2)
        editText.toggleList("ol")
        editText.editableText.delete(1, 2)
        assertEquals("AB\nC", editText.text.toString())
        assertEquals(listOf("dash", "p"), lineKinds())
        assertEquals(1, editText.editableText.getSpans(0, 2, ListLineSpan::class.java).size)
    }

    @Test
    fun selectingThroughNewlineExcludesFollowingParagraphFromList() {
        editText.loadHtml("<html>\n<p>A</p>\n<p>B</p>\n<p>C</p>\n</html>")
        editText.setSelection(0, 4)
        editText.toggleList("dash")
        assertEquals(listOf("dash", "dash", "p"), lineKinds())
        editText.toggleList("ul")
        assertEquals(listOf("ul", "ul", "p"), lineKinds())
        editText.toggleList("ul")
        assertEquals(listOf("p", "p", "p"), lineKinds())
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

    @Test
    fun highlightMarkSpanUpdateDrawStateSetsTextColorOnlyWithoutBgColorAndIsNonMetric() {
        val (fg, bg) = HighlightPalette.styleColors(HighlightHue.PURPLE)
        val span = HighlightMarkSpan(
            bgColor = bg,
            textColor = fg,
            sourceMark = HighlightPalette.toMark(HighlightHue.PURPLE),
        )
        val rawSpan: Any = span
        assertFalse(rawSpan is MetricAffectingSpan)
        assertFalse(rawSpan is UpdateLayout)

        val paint = TextPaint().apply {
            color = 0xFF112233.toInt()
            bgColor = 0
        }
        span.updateDrawState(paint)

        assertEquals("HighlightMarkSpan must not set TextPaint.bgColor", 0, paint.bgColor)
        assertEquals("HighlightMarkSpan must apply foreground textColor", fg, paint.color)
        assertEquals(bg, span.bgColor)
        assertEquals(HighlightHue.PURPLE, HighlightPalette.hueOfSpan(span))

        // Background-only highlight span keeps existing paint.color and leaves paint.bgColor == 0
        val bgOnlySpan = HighlightMarkSpan(bgColor = bg, textColor = null)
        val paint2 = TextPaint().apply {
            color = 0xFF445566.toInt()
            bgColor = 0
        }
        bgOnlySpan.updateDrawState(paint2)
        assertEquals(0, paint2.bgColor)
        assertEquals(0xFF445566.toInt(), paint2.color)
        assertEquals(HighlightHue.PURPLE, HighlightPalette.hueOfSpan(bgOnlySpan))
    }

    @Test
    fun computeCenteredHighlightVerticalBoundsMaintainsSymmetricPaddingRegardlessOfLineOrBlockSpacing() {
        // 1. Pure math symmetry around glyph ascent (-30f) and descent (+8f) with padY = 4f
        val (top, bottom) = computeCenteredHighlightVerticalBounds(
            lineTop = 0f,
            lineBaseline = 40f,
            lineAscent = -30f,
            fontAscent = -30f,
            fontDescent = 8f,
            padY = 4f,
        )
        val glyphTop = 40f - 30f
        val glyphBottom = 40f + 8f
        assertEquals(4f, glyphTop - top, 0.001f)
        assertEquals(4f, bottom - glyphBottom, 0.001f)

        // 2. Scales descent proportionally for HeadingSpan (e.g. h1 = 28/17 scale)
        val h1Scale = 28f / 17f
        val (h1Top, h1Bottom) = computeCenteredHighlightVerticalBounds(
            lineTop = 0f,
            lineBaseline = 70f,
            lineAscent = -30f * h1Scale,
            fontAscent = -30f,
            fontDescent = 8f,
            padY = 4f,
        )
        assertEquals(4f, (70f - 30f * h1Scale) - h1Top, 0.01f)
        assertEquals(4f, h1Bottom - (70f + 8f * h1Scale), 0.01f)

        // 3. Clamps cleanly against lineTop floor when baseline + ascent - padY < lineTop
        val (clampedTop, _) = computeCenteredHighlightVerticalBounds(
            lineTop = 10f,
            lineBaseline = 40f,
            lineAscent = -28f, // 40 - 28 - 4 = 8 < 10
            fontAscent = -28f,
            fontDescent = 7f,
            padY = 4f,
        )
        assertEquals(10f, clampedTop, 0.001f)

        // 4. Real Layout verification: BlockSpacingSpan + lineSpacingExtra inflate layout.getLineDescent,
        //    yet computeCenteredHighlightVerticalBounds produces identical pill height with or without BlockSpacingSpan.
        editText.loadHtml(
            """
            <html>
            <h1><span style="color: #A740DB; background-color: #A740DB33">Title</span></h1>
            <p><span style="color: #00817B; background-color: #00817B33">Body</span></p>
            <p>Trailing line</p>
            </html>
            """.trimIndent(),
        )
        editText.measure(
            MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        editText.layout(0, 0, 600, editText.measuredHeight)

        val fm = Paint.FontMetrics()
        editText.paint.getFontMetrics(fm)
        val padY = NotesEditText.HIGHLIGHT_PAD_Y_DP * editText.styleColors.density

        val layoutWithSpacing = editText.layout
        assertNotNull(layoutWithSpacing)
        val h1BoundsWithSpacing = computeCenteredHighlightVerticalBounds(
            lineTop = 0f,
            lineBaseline = layoutWithSpacing.getLineBaseline(0).toFloat(),
            lineAscent = layoutWithSpacing.getLineAscent(0).toFloat(),
            fontAscent = fm.ascent,
            fontDescent = fm.descent,
            padY = padY,
        )
        val h1HeightWithSpacing = h1BoundsWithSpacing.second - h1BoundsWithSpacing.first

        editText.blockSpacingEnabled = false
        editText.measure(
            MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        editText.layout(0, 0, 600, editText.measuredHeight)

        val layoutWithoutSpacing = editText.layout
        val h1BoundsWithoutSpacing = computeCenteredHighlightVerticalBounds(
            lineTop = 0f,
            lineBaseline = layoutWithoutSpacing.getLineBaseline(0).toFloat(),
            lineAscent = layoutWithoutSpacing.getLineAscent(0).toFloat(),
            fontAscent = fm.ascent,
            fontDescent = fm.descent,
            padY = padY,
        )
        val h1HeightWithoutSpacing = h1BoundsWithoutSpacing.second - h1BoundsWithoutSpacing.first
        assertEquals(h1HeightWithoutSpacing, h1HeightWithSpacing, 0.01f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun softWrappedHighlightsNeverCollapseOrInvertAndDrawOntoCanvasCleanly() {
        val longUnbroken = "supercalifragilisticexpialidocious1234567890abcdefghijklmnop"
        val html = """
            <html>
            <p>Prefix <span style="color: #006EE7; background-color: #006EE733">$longUnbroken</span></p>
            <p><span style="color: #DD002A; background-color: #DD002A33">wrapped multi word highlighted phrase across lines</span></p>
            </html>
        """.trimIndent()

        editText.loadHtml(html)
        val narrowWidth = 220
        editText.measure(
            MeasureSpec.makeMeasureSpec(narrowWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        editText.layout(0, 0, narrowWidth, editText.measuredHeight)

        val layout = editText.layout
        assertNotNull(layout)
        assertTrue("Expected narrow width to force soft-wrapping across >= 3 lines", layout.lineCount >= 3)

        val ed = editText.editableText
        val spans = ed.getSpans(0, ed.length, HighlightMarkSpan::class.java)
            .sortedBy { ed.getSpanStart(it) }
        assertEquals(2, spans.size)

        val padX = NotesEditText.HIGHLIGHT_PAD_X_DP * editText.styleColors.density
        for (span in spans) {
            val sStart = ed.getSpanStart(span)
            val sEnd = ed.getSpanEnd(span)
            val firstLine = layout.getLineForOffset(sStart)
            val lastLine = layout.getLineForOffset(sEnd - 1)
            assertTrue("Expected highlight span to wrap across multiple visual lines", lastLine > firstLine)

            for (line in firstLine..lastLine) {
                val hBounds = computeHighlightHorizontalBounds(layout, line, sStart, sEnd, padX)
                assertNotNull("Expected non-null horizontal bounds on wrapped line $line", hBounds)
                assertTrue(
                    "Wrapped pill on line $line must have positive width beyond 2*padX, got $hBounds",
                    hBounds!!.second - hBounds.first > 2f * padX,
                )
            }
        }

        // Smoke-draw full canvas & clipped canvas to verify custom highlight pill rendering path
        val bitmap = Bitmap.createBitmap(
            narrowWidth,
            editText.measuredHeight.coerceAtLeast(64),
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(bitmap)
        editText.draw(canvas)
    }

    @Test
    fun undoRestoresNativeRangeAfterMultilineReplacement() {
        editText.loadHtml("<html>\n<p>First</p>\n<p>Second</p>\n<p>Third</p>\n</html>")
        editText.setSelection(14, 2)
        val before = editText.selectionStart to editText.selectionEnd
        assertEquals(setOf(2, 14), setOf(before.first, before.second))
        editText.editableText.replace(2, 14, "A\nB")
        editText.undo()
        assertEquals("First\nSecond\nThird", editText.text.toString())
        assertEquals(before, editText.selectionStart to editText.selectionEnd)
    }

    @Test
    fun returnBeforeCheckedTaskLeavesTheCheckOnItsText() {
        val original = "<html>\n<ul data-type=\"checkbox\">\n<li checked>Milk</li>\n<li>Eggs</li>\n</ul>\n</html>"
        editText.loadHtml(original)
        editText.setSelection(0)
        typeAtCursor("\n")
        val saved = editText.flushHtmlNow()
        assertEquals(original.replace("<li checked>", "<li></li>\n<li checked>"), saved)
        assertEquals(1, editText.selectionStart)
        editText.undo()
        assertEquals(original, editText.flushHtmlNow())
        editText.redo()
        assertEquals(saved, SpannableHtmlBridge.toHtml(editText.editableText))
    }

    @Test
    fun pasteAtStartKeepsCheckedItemAndBlankBulletIndependent() {
        val original = "<html>\n<ul data-type=\"checkbox\">\n<li checked>Milk</li>\n<li></li>\n</ul>\n</html>"
        editText.loadHtml(original)
        editText.setSelection(0)
        typeAtCursor("Bread\n\n")
        val saved = editText.flushHtmlNow()
        assertEquals(original.replace("<li checked>", "<li>Bread</li>\n<li></li>\n<li checked>"), saved)
        editText.loadHtml(saved)
        assertEquals(saved, SpannableHtmlBridge.toHtml(editText.editableText))
    }

    @Test
    fun replacingWholeListRowPreservesTheNextParagraphAndUndoRange() {
        val prefix = "<html>\n<ul data-type=\"dash\">\n<li>Old</li>\n</ul>\n"
        for (next in listOf("<h2>Title</h2>", "<p>Body</p>", "<ul data-type=\"checkbox\">\n<li checked>Task</li>\n</ul>")) {
            val original = "$prefix$next\n</html>"
            editText.loadHtml(original)
            editText.setSelection(0, 4)
            editText.editableText.replace(0, 4, "New\n")
            assertEquals(original.replace("Old", "New"), editText.flushHtmlNow())
            editText.undo()
            assertEquals(original, editText.flushHtmlNow())
            assertEquals(0 to 4, editText.selectionStart to editText.selectionEnd)
            editText.redo()
            assertEquals(original.replace("Old", "New"), SpannableHtmlBridge.toHtml(editText.editableText))
        }
    }

    @Test
    fun singleLineSelectionReplacementIsSeparateFromPendingTyping() {
        editText.loadHtml("<html>\n<p>Buy tea</p>\n</html>")
        editText.setSelection(7)
        typeAtCursor(" now")
        editText.setSelection(4, 7)
        editText.editableText.replace(4, 7, "milk")
        editText.undo()
        assertEquals("Buy tea now", editText.text.toString())
        assertEquals(4 to 7, editText.selectionStart to editText.selectionEnd)
        editText.undo()
        assertEquals("Buy tea", editText.text.toString())
        editText.redo()
        editText.redo()
        assertEquals("Buy milk now", editText.text.toString())
    }

    @Test
    fun pastedDashSpaceStaysLiteralAndUndoesSeparately() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("test", "- "))
        editText.loadHtml("<html>\n<p>Milk</p>\n</html>")
        editText.setSelection(0)
        assertTrue(editText.onTextContextMenuItem(android.R.id.paste))
        assertEquals("- Milk", editText.text.toString())
        assertEquals(listOf("p"), lineKinds())
        editText.undo()
        assertEquals("Milk", editText.text.toString())
        editText.redo()
        assertEquals("- Milk", editText.text.toString())
    }

    @Test
    fun immediateReturnUndoesOnlyTheBreakThenTheTyping() {
        editText.loadHtml("<html>\n<ul data-type=\"dash\">\n<li>First</li>\n</ul>\n</html>")
        editText.setSelection(5)
        typeAtCursor(" item")
        typeAtCursor("\n")
        val continued = editText.flushHtmlNow()
        assertEquals(listOf("dash", "dash"), lineKinds())
        editText.undo()
        assertEquals("First item", editText.text.toString())
        assertEquals(10, editText.selectionStart)
        editText.undo()
        assertEquals("First", editText.text.toString())
        editText.redo()
        editText.redo()
        assertEquals(continued, editText.flushHtmlNow())
    }

    @Test
    fun multilinePasteIntoCheckedItemKeepsIndependentMarkersAndUndo() {
        val original = "<html>\n<ul data-type=\"checkbox\">\n<li checked>First</li>\n<li checked>Last</li>\n</ul>\n</html>"
        editText.loadHtml(original)
        editText.setSelection(5)
        typeAtCursor("\nSecond\n\nFourth")
        val text = editText.editableText
        val lines = SpannableHtmlBridge.toDocLines(text)
        assertEquals(List(5) { "checkbox" }, lines.map { it.kind })
        assertEquals(listOf(true, false, false, false, true), lines.map { it.checked })
        assertEquals(5, text.getSpans(0, text.length, ListLineSpan::class.java).size)
        val pasted = editText.flushHtmlNow()
        editText.undo()
        assertEquals(original, editText.flushHtmlNow())
        editText.redo()
        assertEquals(pasted, SpannableHtmlBridge.toHtml(editText.editableText))
    }

    @Test
    fun incrementalSnapshotsMatchFullExportAcrossSelectionFormattingAndStructuralEdits() {
        val lines = List(560) { i ->
            DocLine(kind = if (i in 8..52) "ol" else "p", units = listOf(DocUnit("Row $i " + "abc ".repeat(16))))
        }
        editText.loadLines(lines)
        fun position(i: Int) = editText.text.toString().indexOf("Row $i ")
        fun verify() {
            val text = editText.editableText as DocumentEditable
            val reference = SpannableHtmlBridge.toHtml(text)
            assertEquals(reference, text.snapshotHtml())
            assertEquals(reference, editText.flushHtmlNow())
        }
        verify()
        editText.setSelection(position(50) + 3, position(9) + 1)
        editText.toggleBold()
        verify()
        editText.setSelection(position(10) + 3)
        typeAtCursor("🙂")
        verify()
        editText.setSelection(position(49))
        typeAtCursor("\n")
        verify()
        val text = editText.editableText
        val numbers = text.getSpans(0, text.length, NumberedListSpan::class.java).sortedBy { text.getSpanStart(it) }
        assertEquals((1..46).toList(), numbers.map { it.number })
        text.replace(position(11) + 3, position(50) + 1, "joined\nnext")
        verify()
        editText.undo()
        verify()
        editText.redo()
        verify()
        editText.setSelection(position(550))
        editText.toggleList("dash")
        verify()
        editText.setSelection(position(555))
        typeAtCursor("end")
        editText.setSelection(position(1))
        typeAtCursor("start")
        verify()
        val saved = editText.flushHtmlNow()
        editText.loadHtml(saved)
        verify()
    }

    @Test
    fun cachePreservesSpansCrossingGroupsAndJoiningListsAtAnEdge() {
        val text = android.text.SpannableStringBuilder((0..64).joinToString("\n") { "Line $it" })
        val cache = ParagraphSnapshot()
        fun start(i: Int) = text.toString().indexOf("Line $i")
        fun end(i: Int) = SpannableHtmlBridge.findParagraphEnd(text, start(i))
        fun verify() = assertEquals(SpannableHtmlBridge.toHtml(text), cache.html(text))
        text.setSpan(HeadingSpan(2), start(8), end(14), Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        text.setSpan(BoldMarkSpan(), start(8), end(15), Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        verify()
        val pos = start(12)
        text.insert(pos, "🙂")
        cache.changed(pos, pos + 2, text.length)
        verify()
        for (i in listOf(30, 31, 29, 32, 28)) {
            text.setSpan(DashListSpan(0, 0, 1f), start(i), end(i), Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            cache.changed(start(i), end(i), text.length)
            verify()
        }
    }

    @Test
    fun paragraphCacheHandlesRandomBatchEditsIncludingFinalEmptyLines() {
        val random = kotlin.random.Random(16)
        val buffer = android.text.SpannableStringBuilder("one\ntwo\nthree\n")
        val cache = ParagraphSnapshot()
        repeat(200) {
            assertEquals(SpannableHtmlBridge.toHtml(buffer), cache.html(buffer))
            repeat(random.nextInt(1, 5)) {
                val start = random.nextInt(buffer.length + 1)
                val end = random.nextInt(start, buffer.length + 1)
                val insert = listOf("", "\n", "x\ny\n", "a&b", "\n\n", "test").random(random)
                buffer.replace(start, end, insert)
                cache.changed(start, start + insert.length, buffer.length)
            }
        }
    }

    @Test
    fun noteBodySkipsAutofillButRetainsKeyboardSuggestions() {
        assertEquals(android.view.View.AUTOFILL_TYPE_NONE, editText.autofillType)
        assertEquals(android.view.View.IMPORTANT_FOR_AUTOFILL_NO, editText.importantForAutofill)
        assertEquals(0, editText.inputType and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        assertTrue(editText.isEnabled)
    }

    @Test
    fun distantWatcherDispatchPreservesRangePriorityAndNestedChanges() {
        val text = DocumentEditable("First\nSecond\n" + "body\n".repeat(7000))
        val marker = Any()
        val nested = Any()
        val events = mutableListOf<String>()
        fun observer(name: String) = object : android.text.SpanWatcher {
            override fun onSpanChanged(s: android.text.Spannable, what: Any, a: Int, b: Int, c: Int, d: Int) {
                if (what !== marker) return
                events.add(name)
                if (name == "high") {
                    s.setSpan(nested, c, d, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    s.removeSpan(nested)
                }
            }
            override fun onSpanAdded(s: android.text.Spannable, what: Any, a: Int, b: Int) {
                if (what === nested) events.add("+$name")
            }
            override fun onSpanRemoved(s: android.text.Spannable, what: Any, a: Int, b: Int) {
                if (what === nested) events.add("-$name")
            }
        }
        val flags = Spanned.SPAN_INCLUSIVE_INCLUSIVE
        text.setSpan(marker, 8, 10, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE or Spanned.SPAN_COMPOSING)
        text.setSpan(observer("low"), 0, text.length, flags)
        text.setSpan(observer("high"), 0, text.length, flags or (1 shl Spanned.SPAN_PRIORITY_SHIFT))
        text.insert(1, "x")
        assertEquals(listOf("high", "+high", "+low", "-high", "-low", "low"), events)
        events.clear()
        text.setSpan(observer("local"), 7, 18, flags)
        text.setSpan(observer("outside"), 100, 200, flags)
        text.insert(0, "y")
        assertEquals(listOf("high", "+high", "+low", "+local", "-high", "-low", "-local", "low", "local"), events)
    }

    @Test
    fun largeEditsSkipDistantStyleReflowButKeepLocalAndSelectionNotifications() {
        val text = DocumentEditable("First line\nSecond line\n" + "Body\n".repeat(7000))
        val local = BoldMarkSpan()
        val distant = HeadingSpan(2)
        val selection = Any()
        text.setSpan(local, 3, 8, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        text.setSpan(distant, 11, 22, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        text.setSpan(selection, 15, 15, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        val changes = mutableListOf<Any>()
        val listener = object : android.text.SpanWatcher {
            override fun onSpanChanged(s: android.text.Spannable, what: Any, a: Int, b: Int, c: Int, d: Int) {
                changes.add(what)
            }
            override fun onSpanAdded(s: android.text.Spannable, what: Any, a: Int, b: Int) = Unit
            override fun onSpanRemoved(s: android.text.Spannable, what: Any, a: Int, b: Int) = Unit
        }
        text.setSpan(listener, 0, text.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        text.insert(1, "🙂")
        assertTrue(local in changes)
        assertTrue(selection in changes)
        assertFalse(distant in changes)
        assertEquals(13, text.getSpanStart(distant))
        text.delete(1, 3)
        assertEquals(11, text.getSpanStart(distant))
        assertFalse(distant in changes)
        text.insert(14, "x")
        assertTrue(distant in changes)
        assertEquals(23, text.getSpanEnd(distant))
        org.junit.Assert.assertSame(listener, text.getSpans(0, text.length, android.text.SpanWatcher::class.java).single())
    }

    @Test
    fun editMiddleOfFiveThousandLinesPreservesFormattingAcrossUndoRedoAndReload() {
        val source = buildString {
            append("<html>\n<h1>Title</h1>\n")
            for (i in 1 until 5000) append("<p>Line $i <b>bold</b></p>\n")
            append("</html>")
        }
        val controller = SegmentEditorController()
        val colors = editText.styleColors
        val spacing = editText.blockSpacingEnabled
        val document = kotlinx.coroutines.runBlocking {
            controller.prepareDocument(source, colors, spacing)
        }
        controller.loadInitialBlock(editText, (document.segments.single() as TextBlockSegment).lines)
        editText.requestFocus()
        val offset = editText.text.toString().indexOf("Line 2500 ")
        assertTrue(offset > 0)
        editText.setSelection(offset)
        editText.editableText.insert(offset, "Edited ")
        val expected = source.replace("Line 2500 ", "Edited Line 2500 ")
        assertEquals(expected, editText.flushHtmlNow())
        editText.undo()
        assertEquals(source, editText.flushHtmlNow())
        editText.redo()
        assertEquals(expected, editText.flushHtmlNow())
        val reopened = NotesEditText(context)
        reopened.loadHtml(editText.flushHtmlNow())
        assertEquals(expected, SpannableHtmlBridge.toHtml(reopened.editableText))
    }

    @Test
    fun shrinkingViewportKeepsVisibleCaretAboveControlsWithoutFollowingAnOffscreenCaret() {
        val host = NotesScrollContainer(context).apply { attachEditor(editText) }
        editText.loadLines(List(80) { DocLine(kind = "p", units = listOf(DocUnit("x"))) })
        fun resize(height: Int) {
            host.measure(
                MeasureSpec.makeMeasureSpec(500, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
            )
            host.layout(0, 0, 500, height)
        }
        resize(500)
        editText.requestFocus()
        val layout = editText.layout
        val line = layout.getLineForVertical(390)
        val offset = layout.getLineStart(line)
        editText.setSelection(offset)
        host.scrollTo(0, 0)
        resize(220)
        val bottom = editText.totalPaddingTop + layout.getLineBottom(line)
        assertTrue("Caret obscured by keyboard", bottom <= host.scrollY + host.height)
        assertEquals(offset, editText.selectionEnd)

        // Reading elsewhere in the document must not snap back to the cursor.
        host.scrollTo(0, 600)
        resize(180)
        assertEquals(600, host.scrollY)
        assertEquals(offset, editText.selectionEnd)
    }

    @Test
    fun notesScrollContainerPreservesFocusSelectionAndScrollAndSupportsLiveBlockSpacingToggle() {
        val scrollContainer = NotesScrollContainer(context).apply {
            reduceMotion = true
            setTrackInsets(topPx = 48, bottomPx = 96)
            attachEditor(editText)
        }

        assertTrue(scrollContainer.isFillViewport)
        assertFalse(scrollContainer.clipToPadding)
        assertFalse(editText.isVerticalScrollBarEnabled)
        assertFalse(editText.isNestedScrollingEnabled)

        val lines = buildList {
            add(DocLine(kind = "h1", units = "Long Document".map { DocUnit(it.toString()) }))
            add(DocLine(kind = "h2", units = "Section".map { DocUnit(it.toString()) }))
            add(DocLine(kind = "h3", units = "Subsection".map { DocUnit(it.toString()) }))
            for (i in 1..60) {
                add(DocLine(kind = "p", units = "Paragraph line number $i with text".map { DocUnit(it.toString()) }))
            }
        }
        editText.loadLines(lines)

        val viewportWidth = 500
        val viewportHeight = 400
        scrollContainer.measure(
            MeasureSpec.makeMeasureSpec(viewportWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(viewportHeight, MeasureSpec.EXACTLY),
        )
        scrollContainer.layout(0, 0, viewportWidth, viewportHeight)
        assertTrue("Expected hosted editor to exceed viewport height", editText.height > viewportHeight)

        // Toggle blockSpacingEnabled dynamically and verify BlockSpacingSpans clear & restore
        assertTrue(
            editText.editableText.getSpans(0, editText.editableText.length, BlockSpacingSpan::class.java).isNotEmpty(),
        )
        editText.blockSpacingEnabled = false
        assertEquals(
            0,
            editText.editableText.getSpans(0, editText.editableText.length, BlockSpacingSpan::class.java).size,
        )
        editText.blockSpacingEnabled = true
        assertEquals(
            3, // h1, h2, h3
            editText.editableText.getSpans(0, editText.editableText.length, BlockSpacingSpan::class.java).size,
        )

        // Focus, select, and scroll container
        editText.requestFocus()
        editText.setSelection(5, 13)
        scrollContainer.scrollTo(0, 240)

        assertTrue(editText.hasFocus())
        assertEquals(5, editText.selectionStart)
        assertEquals(13, editText.selectionEnd)
        assertEquals(240, scrollContainer.scrollY)
        assertEquals(240, editText.currentVerticalScrollY())
        assertEquals(1f, scrollContainer.scrollbarAlphaFactor, 0.001f)

        // Draw container while scrolled (exercises overlay scrollbar + clipped highlight drawing)
        val bmp = Bitmap.createBitmap(viewportWidth, viewportHeight, Bitmap.Config.ARGB_8888)
        scrollContainer.draw(Canvas(bmp))

        // 1. Theme update preserves NestedScrollView.scrollY, focus, and selection (including onPreDraw)
        val darkColors = editText.styleColors.copy(
            foreground = 0xFFECEEE8.toInt(),
            background = 0xFF171815.toInt(),
        )
        editText.updateThemeColors(darkColors)
        editText.onPreDraw()
        assertTrue(editText.hasFocus())
        assertEquals(5, editText.selectionStart)
        assertEquals(13, editText.selectionEnd)
        assertEquals(240, scrollContainer.scrollY)

        // 2. Remote update preserves NestedScrollView.scrollY, focus, and selection (including onPreDraw)
        val remoteLines = lines.toMutableList().apply {
            this[10] = DocLine(kind = "p", units = "Updated remote line 10".map { DocUnit(it.toString()) })
        }
        assertTrue(editText.applyRemoteUpdate(remoteLines))
        editText.onPreDraw()
        assertTrue(editText.hasFocus())
        assertEquals(5, editText.selectionStart)
        assertEquals(13, editText.selectionEnd)
        assertEquals(240, scrollContainer.scrollY)
    }

    @Test
    fun findMatchesDrawAndScrollWithoutStealingFocusAndReplaceDocumentHtmlUndoesInOneStep() {
        val scrollContainer = NotesScrollContainer(context).apply {
            reduceMotion = true
            setTrackInsets(topPx = 60, bottomPx = 100)
            attachEditor(editText)
        }

        val lines = buildList {
            add(DocLine(kind = "h1", units = "Searchable Document".map { DocUnit(it.toString()) }))
            for (i in 1..45) {
                val text = if (i == 35) "Target needle on line thirty-five" else "Filler line $i"
                add(DocLine(kind = "p", units = text.map { DocUnit(it.toString()) }))
            }
            add(DocLine(kind = "p", units = "Second needle at bottom".map { DocUnit(it.toString()) }))
        }
        editText.loadLines(lines)

        val viewportWidth = 500
        val viewportHeight = 400
        scrollContainer.measure(
            MeasureSpec.makeMeasureSpec(viewportWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(viewportHeight, MeasureSpec.EXACTLY),
        )
        scrollContainer.layout(0, 0, viewportWidth, viewportHeight)

        // Ensure editText is NOT focused (simulating focus being inside the Find bar input!)
        editText.clearFocus()
        assertFalse(editText.hasFocus())

        val matches = FindReplace.findMatches(editText.plainText(), "needle")
        assertEquals(2, matches.size)
        editText.setFindMatches(matches, activeIndex = 0)
        editText.scrollToFindMatch(matches[0])

        assertTrue("Expected scrollContainer to scroll down to center match", scrollContainer.scrollY > 0)
        assertFalse("scrollToFindMatch must NEVER steal focus from the Find bar", editText.hasFocus())

        // Draw onto canvas to exercise active & inactive find match pill rendering path
        val bmp = Bitmap.createBitmap(viewportWidth, viewportHeight, Bitmap.Config.ARGB_8888)
        scrollContainer.draw(Canvas(bmp))

        // Replace All via FindReplace.replaceInHtml + replaceDocumentHtml -> undoable in ONE step!
        val beforeHtml = editText.flushHtmlNow()
        val replaced = FindReplace.replaceInHtml(
            html = beforeHtml,
            query = "needle",
            replacement = "gem <1>",
            occurrence = null,
        )
        assertEquals(2, replaced.count)

        val scrollBeforeReplace = scrollContainer.scrollY
        editText.replaceDocumentHtml(replaced.html)
        editText.onPreDraw()
        assertEquals("Vertical scroll must be preserved across replaceDocumentHtml", scrollBeforeReplace, scrollContainer.scrollY)
        assertTrue(editText.plainText().contains("Target gem <1> on line thirty-five"))
        assertTrue(editText.plainText().contains("Second gem <1> at bottom"))
        assertTrue(editText.canUndo)

        // Single undo() restores both replacements at once!
        editText.undo()
        assertEquals(beforeHtml, editText.flushHtmlNow())
        assertTrue(editText.canRedo)

        editText.redo()
        assertEquals(replaced.html, editText.flushHtmlNow())

        editText.clearFindMatches()
    }

    @Test
    fun exportAndRestoreUndoHistoryJsonPreservesStepsAndHandlesExternalEdits() {
        val v0 = "<html>\n<h1>Note</h1>\n<p>First</p>\n</html>"
        editText.loadHtml(v0)

        // Make two distinct edits
        editText.setSelection(editText.editableText.length)
        editText.editableText.insert(editText.selectionStart, " second")
        val v1 = editText.flushHtmlNow()

        val secondStart = editText.plainText().indexOf("second")
        editText.setSelection(secondStart, secondStart + "second".length)
        editText.toggleBold()
        val v2 = editText.flushHtmlNow()

        val exportedJson = editText.exportUndoHistoryJson()
        assertTrue(exportedJson.isNotBlank())

        // Reopen on a fresh NotesEditText with the same HTML -> restores full undo history
        val reopened = NotesEditText(context)
        reopened.loadHtml(v2)
        assertFalse(reopened.canUndo)
        reopened.restoreUndoHistoryJson(exportedJson)
        assertTrue(reopened.canUndo)

        reopened.undo()
        assertEquals(v1, reopened.flushHtmlNow())
        reopened.undo()
        assertEquals(v0, reopened.flushHtmlNow())

        // Reopen when another device modified the note externally -> external version is undoable!
        val externalV3 = "<html>\n<h1>Note</h1>\n<p>Edited on another device</p>\n</html>"
        val reopenedExternal = NotesEditText(context)
        reopenedExternal.loadHtml(externalV3)
        reopenedExternal.restoreUndoHistoryJson(exportedJson)
        assertTrue(reopenedExternal.canUndo)
        reopenedExternal.undo()
        assertEquals(v2, reopenedExternal.flushHtmlNow())
        reopenedExternal.redo()
        assertEquals(externalV3, reopenedExternal.flushHtmlNow())
    }

    @Test fun starAndPointersAreUndoable() {
        for (prefix in listOf("*", "👉", "👈🏽", "☝️", "🫵")) {
            editText.loadHtml("<html>\n<p>Head</p>\n<br>\n</html>")
            editText.setSelection(5)
            typeAtCursor(prefix)
            typeAtCursor(" ")
            assertEquals("ul", editText.currentStyleState().listKind)
            editText.undo()
            assertEquals("Head\n$prefix ", editText.text.toString())
        }
    }

    @Test fun ruleFourthOrSpaceAndImmediateBackspace() {
        for (trigger in listOf("-", " ", "\n")) {
            editText.loadHtml("<html>\n<p>Before</p>\n<br>\n<p>After</p>\n</html>")
            editText.setSelection(7)
            repeat(3) { typeAtCursor("-") }
            assertFalse("<hr>" in editText.flushHtmlNow())
            typeAtCursor(trigger)
            assertTrue(editText.flushHtmlNow(), "<hr>" in editText.flushHtmlNow())
            val key = android.view.KeyEvent.KEYCODE_DEL
            editText.onKeyDown(key, android.view.KeyEvent(0, key))
            assertEquals("Before\n---$trigger\nAfter", editText.text.toString())
            typeAtCursor(" ")
            assertFalse("<hr>" in editText.flushHtmlNow())
        }
    }

    @Test fun ruleDoesNotReplaceProseOrLists() {
        for (html in listOf("<p>text</p>", "<ul><li>text</li></ul>")) {
            editText.loadHtml("<html>\n$html\n</html>")
            editText.setSelection(editText.length())
            typeAtCursor("----")
            typeAtCursor(" ")
            assertFalse("<hr>" in editText.flushHtmlNow())
        }
    }

    @Test fun restoredLinkDoesNotAbsorbAdjacentTextOrLineBreaks() {
        for (tail in listOf("", " tail")) {
            val link = "<a href=\"https://example.org\" data-notes-layout=\"square\">Site</a>"
            editText.loadHtml("<html>\n<p>See $link$tail</p>\n</html>")
            editText.setSelection(8)
            typeAtCursor("R")
            editText.setSelection(4)
            typeAtCursor("L")
            assertEquals("Site", editText.findLinkAtOffset(editText.editableText, 5)?.text)
            assertNull(editText.findLinkAtOffset(editText.editableText, 9))
            editText.setSelection(9)
            typeAtCursor("\n")
            assertEquals("Site", editText.findLinkAtOffset(editText.editableText, 5)?.text)
            assertEquals("See LSite\nR$tail", editText.text.toString())
        }
    }

    @Test fun spaceLinksDomainAndStyleSurvivesReloadAndUndo() {
        val prefs = UiPreferences(context)
        assertFalse(prefs.showEditDate)
        prefs.linkStyle = LinkStyle.TITLE
        editText.loadHtml("<html>\n<p>Visit </p>\n</html>")
        editText.setSelection(editText.length())
        typeAtCursor("dolomites.org,")
        typeAtCursor(" ")
        val ed = editText.editableText
        val start = ed.indexOf("dolomites")
        val hit = checkNotNull(editText.findLinkAtOffset(ed, start))
        assertEquals("https://dolomites.org", hit.url)
        assertEquals("dolomites.org", hit.text)
        assertEquals(LinkStyle.TITLE, hit.layout)
        val url = checkNotNull(editText.cycleLink(hit, 1))
        assertEquals(LinkStyle.URL, url.layout)
        val pill = checkNotNull(editText.cycleLink(url, 1))
        assertEquals(LinkStyle.PILL, prefs.linkStyle)
        val html = editText.flushHtmlNow()
        assertTrue(html, "data-notes-layout=\"pill\"" in html)
        editText.undo()
        assertEquals(LinkStyle.URL, editText.findLinkAtOffset(editText.editableText, start)?.layout)
        editText.loadHtml(html)
        assertEquals(pill.layout, editText.findLinkAtOffset(editText.editableText, start)?.layout)
        editText.setSelection(editText.length())
        typeAtCursor(" https://example.org")
        typeAtCursor(" ")
        assertEquals(LinkStyle.PILL, editText.findLinkAtOffset(editText.editableText, editText.length()-3)?.layout)
        prefs.linkStyle = LinkStyle.TITLE
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun horizontalSwipePrioritizesBulletAndCyclesFreeLink() {
        val anchor = "<a href=\"https://example.org\">Explore the Dolomites</a>"
        val d = context.resources.displayMetrics.density
        editText.onLinkTapped = { error("Swipe must not open popup") }
        for (bullet in listOf(true, false)) {
            val body = if (bullet) "<ul><li>First</li><li>$anchor</li></ul>" else "<p>$anchor</p>"
            editText.loadHtml("<html>\n$body\n</html>")
            editText.setSelection(0)
            editText.measure(MeasureSpec.makeMeasureSpec((360*d).toInt(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            editText.layout(0, 0, editText.measuredWidth, editText.measuredHeight)
            val offset = editText.editableText.indexOf("Dolomites")
            val layout = editText.layout
            val line = layout.getLineForOffset(offset)
            val x = editText.totalPaddingLeft + layout.getPrimaryHorizontal(offset)
            val y = editText.totalPaddingTop + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f
            val dx = if (bullet) 80*d else -80*d
            for ((action, motion) in listOf(0 to 0f, 2 to dx/2, 1 to dx)) {
                val event = android.view.MotionEvent.obtain(0, 60, action, x + motion, y, 0)
                editText.dispatchTouchEvent(event)
                event.recycle()
            }
            val link = checkNotNull(editText.findLinkAtOffset(editText.editableText, offset))
            assertEquals(if (bullet) LinkStyle.TITLE else LinkStyle.URL, link.layout)
            assertEquals(if (bullet) 1 else 0, SpannableHtmlBridge.toDocLines(editText.editableText).last().level)
        }
        UiPreferences(context).linkStyle = LinkStyle.TITLE
    }

    @Test fun ruleRoundTripAndUndo() {
        for (prefix in listOf("---", "_____")) {
            editText.loadHtml("<html>\n<p>Before</p>\n<br>\n<p>After</p>\n</html>")
            editText.setSelection(7)
            typeAtCursor(prefix)
            typeAtCursor("\n")
            val html = editText.flushHtmlNow()
            assertTrue(html, "<hr>" in html && "After" in html)
            editText.undo()
            assertEquals("Before\n$prefix\n\nAfter", editText.text.toString())
            editText.loadHtml(html)
            assertEquals(1, editText.editableText.getSpans(0, editText.length(), RuleInk::class.java).size)
            assertEquals(html, SpannableHtmlBridge.toHtml(editText.editableText))
        }
    }

    @Test fun checkboxGutterTogglesStrikeAndPersists() {
        editText.loadHtml("<html>\n<h1>Tasks</h1>\n<ul data-type=\"checkbox\">\n<li>Buy milk</li>\n</ul>\n</html>")
        editText.measure(MeasureSpec.makeMeasureSpec(700, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        editText.layout(0, 0, 700, editText.measuredHeight)
        val span = editText.editableText.getSpans(0, editText.length(), CheckboxListSpan::class.java).single()
        val x = editText.totalPaddingLeft + span.getLeadingMargin(true) / 2f
        val y = editText.totalPaddingTop + editText.layout.getLineBaseline(1).toFloat()
        for (done in listOf(true, false)) {
            for (action in listOf(0, 1)) {
                val event = android.view.MotionEvent.obtain(0, 40, action, x, y, 0)
                editText.dispatchTouchEvent(event)
                event.recycle()
            }
            assertEquals(done, span.checked)
            assertEquals(done, TextPaint().also(span::updateDrawState).isStrikeThruText)
            assertEquals(done, "<li checked>" in editText.flushHtmlNow())
        }
    }
}
