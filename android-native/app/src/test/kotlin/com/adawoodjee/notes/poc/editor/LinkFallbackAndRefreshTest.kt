package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.graphics.Bitmap
import android.view.View.MeasureSpec
import com.adawoodjee.notes.poc.ui.theme.LinkStyle
import com.adawoodjee.notes.poc.ui.theme.UiPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LinkFallbackAndRefreshTest {

    private val linkHtml =
        "<html>\n<p>Above</p>\n<p>Before <a href=\"https://dolomites.org\" data-notes-layout=\"square\">dolomites.org</a> after</p>\n<p>Below</p>\n</html>"

    private fun editor(html: String): NotesEditText =
        NotesEditText(RuntimeEnvironment.getApplication()).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
            loadHtml(html)
        }

    private fun measure(e: NotesEditText, widthDp: Int = 360) {
        val w = (widthDp * e.resources.displayMetrics.density).toInt()
        repeat(2) {
            e.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            e.layout(0, 0, w, e.measuredHeight)
        }
    }

    @org.junit.Before
    fun evictFixture() {
        LinkPreviews.evict("https://dolomites.org")
    }

    private fun seedImage() {
        LinkPreviews.seed(
            "https://dolomites.org",
            LinkPreview("Dolomites", Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)),
        )
    }

    private fun maxLineHeight(e: NotesEditText): Int {
        val l = checkNotNull(e.layout)
        return (0 until l.lineCount).maxOf { l.getLineBottom(it) - l.getLineTop(it) }
    }

    @Test
    fun squareWithoutImageCompactsToPill() {
        val e = editor(linkHtml)
        measure(e)
        val d = e.resources.displayMetrics.density
        assertTrue("expected pill-height line, got ${maxLineHeight(e)}", maxLineHeight(e) < 100 * d)
    }

    @Test
    fun squareWithImageStaysWide() {
        seedImage()
        val e = editor(linkHtml)
        measure(e)
        val d = e.resources.displayMetrics.density
        assertTrue("expected wide-card line, got ${maxLineHeight(e)}", maxLineHeight(e) > 150 * d)
    }

    @Test
    fun marginChangeRerendersCard() {
        seedImage()
        val e = editor(linkHtml)
        measure(e)
        val before = maxLineHeight(e)
        e.setSelection(e.editableText.indexOf("dolomites.org"))
        e.toggleList("ul")
        measure(e)
        val ed = e.editableText
        val margins = ed.getSpans(0, ed.length, android.text.style.LeadingMarginSpan::class.java)
            .sumOf { it.getLeadingMargin(true) }
        assertTrue("card kept stale height $before after indent (margins=$margins)",
            maxLineHeight(e) < before)
    }

    @Test
    fun shrinkingStyleLeavesNoTallLines() {
        seedImage()
        val prefs = UiPreferences(RuntimeEnvironment.getApplication())
        val old = prefs.linkStyle
        prefs.linkStyle = LinkStyle.SQUARE
        try {
            val e = editor(linkHtml)
            measure(e)
            val ed = e.editableText
            val target = checkNotNull(e.findLinkAtOffset(ed, ed.indexOf("dolomites.org") + 2))
            e.cycleLink(target, 1)
            measure(e)
            val l = checkNotNull(e.layout)
            val limit = 100 * e.resources.displayMetrics.density
            for (i in 0 until l.lineCount) {
                val h = l.getLineBottom(i) - l.getLineTop(i)
                assertTrue("line $i kept stale height $h", h < limit)
            }
        } finally {
            prefs.linkStyle = old
        }
    }

    @Test
    fun layoutSurvivesRemoteUpdate() {
        seedImage()
        val e = editor(linkHtml)
        measure(e)
        val ed = e.editableText
        check(ed.getSpans(0, ed.length, LinkInk::class.java).isNotEmpty()) { "no ink after load" }
        val lines = SpannableHtmlBridge.toDocLines(ed).toMutableList()
        val last = lines.last()
        lines[lines.lastIndex] = last.copy(units = last.units + com.adawoodjee.notes.core.document.DocUnit(ch = "!"))
        e.applyRemoteUpdate(lines)
        measure(e)
        val ed2 = e.editableText
        val mark = ed2.getSpans(0, ed2.length, LinkMarkSpan::class.java).single()
        check(ed2.getSpans(0, ed2.length, LinkInk::class.java).isNotEmpty()) {
            "no ink after remote update; layout=${mark.layout} open=${mark.sourceMark?.open}"
        }
    }

    @Test
    fun codePanelPadsFirstAndLastLineOnly() {
        val e = editor("<html>\n<p>one</p>\n<p>two</p>\n<p>three</p>\n</html>")
        e.setSelection(0, e.editableText.length)
        e.setBlockStyle("codeblock")
        val ed = e.editableText
        val spans = ed.getSpans(0, ed.length, CodeBlockSpan::class.java)
            .sortedBy { ed.getSpanStart(it) }
        assertEquals(3, spans.size)
        val d = e.resources.displayMetrics.density
        assertEquals((24f * d).roundToInt(), spans[0].getLeadingMargin(true))
        val padV = (10f * d).roundToInt()
        fun metrics(span: CodeBlockSpan): android.graphics.Paint.FontMetricsInt {
            val fm = android.graphics.Paint.FontMetricsInt()
            e.paint.getFontMetricsInt(fm)
            span.chooseHeight(ed, ed.getSpanStart(span), ed.getSpanEnd(span), 0, 0, fm)
            return fm
        }
        val base = android.graphics.Paint.FontMetricsInt()
        e.paint.getFontMetricsInt(base)
        val first = metrics(spans[0])
        val mid = metrics(spans[1])
        val last = metrics(spans[2])
        assertEquals(base.ascent - padV, first.ascent)
        assertEquals(base.ascent, mid.ascent)
        assertEquals(base.descent, mid.descent)
        assertEquals(base.descent + padV, last.descent)
    }
}
