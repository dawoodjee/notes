package com.adawoodjee.notes.poc.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View.MeasureSpec
import android.view.inputmethod.EditorInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.adawoodjee.notes.poc.ui.theme.LinkStyle
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class LinkPresentationDeviceTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val context = runner.targetContext

    @Test fun cachedPreviewHasAnOfflineTitleAndImage() {
        val file = LinkPreviewCache.file(context.cacheDir, "https://example.invalid/test")
        try {
            val sample = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            LinkPreviewCache.write(file, LinkPreview("Alpine trail", sample))
            val preview = checkNotNull(LinkPreviewCache.read(file))
            assertEquals("Alpine trail", preview.title)
            assertEquals(32, preview.image?.width)
            check(!file.readBytes().decodeToString().contains("Alpine trail"))
        } finally {
            file.delete()
        }
    }

    @Test fun keyboardShortcutsAndAllFourLayouts() = runner.runOnMainSync {
        val editor = NotesEditText(context).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        }
        val prefs = UiPreferences(context)
        val before = prefs.linkStyle
        val input = checkNotNull(editor.onCreateInputConnection(EditorInfo()))
        try {
            prefs.linkStyle = LinkStyle.TITLE
            editor.loadHtml("<html>\n<br>\n</html>")
            repeat(4) { check(input.commitText("-", 1)) }
            check("<hr>" in editor.flushHtmlNow())
            check(input.deleteSurroundingText(1, 0))
            assertEquals("----", editor.text.toString())
            editor.loadHtml("<html>\n<br>\n</html>")
            check(input.commitText("dolomites.org", 1))
            check(input.commitText(" ", 1))
            var target = checkNotNull(editor.findLinkAtOffset(editor.editableText, 2))
            val canvas = Canvas(Bitmap.createBitmap(900, 1000, Bitmap.Config.ARGB_8888))
            for (style in LinkStyle.entries) {
                assertEquals(style, target.layout)
                editor.measure(MeasureSpec.makeMeasureSpec(900, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                editor.layout(0, 0, 900, editor.measuredHeight)
                editor.draw(canvas)
                if (style == LinkStyle.PILL || style == LinkStyle.SQUARE) {
                    check(editor.editableText.getSpans(0, editor.length(), LinkInk::class.java).size == 1)
                }
                target = checkNotNull(editor.cycleLink(target, 1))
            }
            assertEquals(LinkStyle.TITLE, target.layout)
        } finally {
            prefs.linkStyle = before
            input.closeConnection()
        }
    }

    @Test fun widePreviewEditsAndReflowsBetweenParagraphs() = runner.runOnMainSync {
        val editor = NotesEditText(context).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        }
        val prefs = UiPreferences(context)
        val old = prefs.linkStyle
        val input = checkNotNull(editor.onCreateInputConnection(EditorInfo()))
        val density = editor.resources.displayMetrics.density
        fun checkLayout(widthDp: Int) {
            val width = (widthDp*density).toInt()
            repeat(2) {
                editor.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                editor.layout(0, 0, width, editor.measuredHeight)
            }
            val ed = editor.editableText
            val ink = ed.getSpans(0, ed.length, LinkInk::class.java).single()
            val start = ed.getSpanStart(ink)
            val end = ed.getSpanEnd(ink)
            val layout = checkNotNull(editor.layout)
            val row = layout.getLineForOffset(start)
            val card = ink.getSize(editor.paint, ed, start, end, null)
            val h = (card - 8*density)*9/16
            val above = layout.getLineBaseline(row) - layout.getLineTop(row)
            check(above >= h + 3*density) { "Preview height $h exceeds line ascent $above" }
            check(layout.getLineBottom(row) - layout.getLineBaseline(row) >= 4*density)
            check(card <= layout.width)
            // A caret beside the card runs nearly its full height; Android leaves line
            // spacing out of the caret, and that spacing is part of the card's row. A character that
            // cannot fit beside the wide card wraps below it, and the caret at
            // that boundary follows the text onto the next line.
            for (edge in listOf(start, end)) {
                val path = android.graphics.Path()
                layout.getCursorPath(edge, path, ed)
                val rect = android.graphics.RectF()
                path.computeBounds(rect, true)
                val edgeRow = layout.getLineForOffset(edge)
                if (edgeRow == row) {
                    check(rect.height() >= h * .85f) { "Caret at $edge is only ${rect.height()} high for card $h" }
                } else {
                    check(edgeRow == row + 1) { "Caret at $edge landed on row $edgeRow, expected $row or ${row + 1}" }
                    check(rect.height() < h) { "Wrapped caret at $edge is still ${rect.height()} high" }
                }
            }
            check(layout.getLineForOffset(0) < row)
            check(layout.getLineForOffset(ed.length) > row)
            for (other in 0 until layout.lineCount) {
                if (other != row) check(layout.getLineBottom(other) - layout.getLineTop(other) < h) {
                    "Row $other next to $row is taller than $h: " + (0 until layout.lineCount).map {
                        layout.getLineStart(it) to layout.getLineBottom(it)-layout.getLineTop(it)
                    }
                }
            }
            editor.draw(Canvas(Bitmap.createBitmap(width, editor.height, Bitmap.Config.ARGB_8888)))
        }
        try {
            // Wide cards now require a real thumbnail; give the fixture one.
            LinkPreviews.seed("https://dolomites.org",
                LinkPreview("Dolomites", Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)))
            prefs.linkStyle = LinkStyle.SQUARE
            editor.loadHtml("<html>\n<p>Above</p>\n<p>Before after</p>\n<p>Below</p>\n</html>")
            editor.setSelection(editor.editableText.indexOf("after"))
            check(input.commitText("dolomites.org", 1))
            check(input.commitText(" ", 1))
            checkLayout(360)
            checkLayout(310)
            checkLayout(480)
            val html = editor.flushHtmlNow()
            editor.loadHtml(html)
            checkLayout(360)
            val start = editor.editableText.indexOf("dolomites.org")
            editor.setSelection(start)
            check(input.commitText("L", 1))
            val end = editor.editableText.indexOf(" after")
            editor.setSelection(end)
            check(input.commitText("R", 1))
            checkLayout(360)
            assertEquals("dolomites.org", editor.findLinkAtOffset(editor.editableText, start+1)?.text)
            check(input.deleteSurroundingText(1, 0))
            checkLayout(360)
            check(input.deleteSurroundingText(1, 0))
            assertEquals("Above\nBefore L after\nBelow", editor.text.toString())
            check("<a " !in editor.flushHtmlNow())
            editor.undo()
            checkLayout(360)
            editor.setSelection(start + 1)
            check(input.deleteSurroundingTextInCodePoints(0, 1))
            assertEquals("Above\nBefore L after\nBelow", editor.text.toString())
            editor.undo()
            checkLayout(360)
            editor.redo()
            check("<a " !in editor.flushHtmlNow())
        } finally {
            prefs.linkStyle = old
            input.closeConnection()
        }
    }
}
