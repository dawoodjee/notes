package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.graphics.Color
import android.graphics.Paint
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import android.text.style.UpdateLayout
import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.DocUnit
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.Mark
import com.adawoodjee.notes.core.document.sameLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SpannableHtmlBridgeTest {

    private val defaultColors = EditorStyleColors(
        foreground = 0xFF2A2C26.toInt(),
        mutedForeground = 0xFF66695F.toInt(),
        limeTint = 0xFF6A8D29.toInt(),
        background = 0xFFFAFAF6.toInt(),
        codeBackground = 0xFFE9EBE2.toInt(),
        highlightDefaultBg = 0x88FEF08A.toInt(),
        linkColor = 0xFF6A8D29.toInt(),
        density = 2.0f,
    )

    @Test
    fun roundtripsHeadingsParagraphsInlineMarksQuotesAndCodeBlocks() {
        val html = """
            <html>
            <h1>Heading One</h1>
            <h2>Heading Two</h2>
            <h3>Heading Three</h3>
            <p>Plain with <b>bold</b>, <i>italic</i>, <u>underline</u>, <s>strike</s>, and <code>inline()</code>.</p>
            <p>With <span style="background-color: #fef08a">highlight</span> and <a href="https://example.com/?a=1&amp;b=2"><b>linked</b></a> text<br><img src="att-1"></p>
            <br>
            <blockquote>
            <p>Quoted wisdom</p>
            <p>Second quote line</p>
            </blockquote>
            <codeblock>
            <p>val answer = 42 &lt; 100</p>
            </codeblock>
            </html>
        """.trimIndent()

        val originalLines = HtmlCodec.readLines(html)
        assertNotNull(originalLines)

        val spannable = SpannableHtmlBridge.buildSpannable(originalLines!!, defaultColors)
        val roundtrippedLines = SpannableHtmlBridge.toDocLines(spannable)

        assertTrue(
            "Expected DocLines to roundtrip identically",
            sameLines(originalLines, roundtrippedLines),
        )
        assertEquals(html, SpannableHtmlBridge.toHtml(spannable))
    }

    @Test
    fun roundtripsAllListTypesSequentialNumbersChecklistsAndIndentGaps() {
        val html = """
            <html>
            <ul>
            <li>Bullet one<ul data-type="dash">
            <li>Dash nested<ul data-indent="1">
            <li>Gap nested level 3</li>
            </ul>
            </li>
            </ul>
            </li>
            </ul>
            <ol>
            <li>First<ol>
            <li>Sub first</li>
            <li>Sub second</li>
            </ol>
            </li>
            <li>Second</li>
            <li>Third</li>
            </ol>
            <p>Separator</p>
            <ol>
            <li>Restarted first</li>
            </ol>
            <ul data-type="checkbox">
            <li checked>Done task</li>
            <li>Open task</li>
            </ul>
            </html>
        """.trimIndent()

        val lines = HtmlCodec.readLines(html)
        assertNotNull(lines)

        val spannable = SpannableHtmlBridge.buildSpannable(lines!!, defaultColors)

        val numberedSpans = spannable.getSpans(0, spannable.length, NumberedListSpan::class.java)
            .sortedBy { spannable.getSpanStart(it) }
        assertEquals(
            listOf(0 to 1, 1 to 1, 1 to 2, 0 to 2, 0 to 3, 0 to 1),
            numberedSpans.map { it.level to it.number },
        )

        val checkboxSpans = spannable.getSpans(0, spannable.length, CheckboxListSpan::class.java)
            .sortedBy { spannable.getSpanStart(it) }
        assertEquals(listOf(true, false), checkboxSpans.map { it.checked })

        val roundtrippedHtml = SpannableHtmlBridge.toHtml(spannable)
        assertEquals(html, roundtrippedHtml)
    }

    @Test
    fun listCheckboxAndQuoteSpansAreNeverMetricAffectingSpans() {
        val html = """
            <html>
            <ul>
            <li>Bullet</li>
            </ul>
            <ul data-type="dash">
            <li>Dash</li>
            </ul>
            <ol>
            <li>Numbered</li>
            </ol>
            <ul data-type="checkbox">
            <li checked>Checked</li>
            <li>Unchecked</li>
            </ul>
            <blockquote>
            <p>Quote text</p>
            </blockquote>
            </html>
        """.trimIndent()

        val lines = HtmlCodec.readLines(html)!!
        val spannable = SpannableHtmlBridge.buildSpannable(lines, defaultColors)

        val bullets = spannable.getSpans(0, spannable.length, BulletListSpan::class.java)
        val dashes = spannable.getSpans(0, spannable.length, DashListSpan::class.java)
        val numbered = spannable.getSpans(0, spannable.length, NumberedListSpan::class.java)
        val checkboxes = spannable.getSpans(0, spannable.length, CheckboxListSpan::class.java)
        val quotes = spannable.getSpans(0, spannable.length, QuoteSpan::class.java)

        assertTrue(bullets.isNotEmpty())
        assertTrue(dashes.isNotEmpty())
        assertTrue(numbered.isNotEmpty())
        assertEquals(2, checkboxes.size)
        assertTrue(quotes.isNotEmpty())

        val allNonMetricSpans: List<Any> = buildList {
            addAll(bullets)
            addAll(dashes)
            addAll(numbered)
            addAll(checkboxes)
            addAll(quotes)
            add(HighlightMarkSpan(bgColor = 0x33A740DB, textColor = 0xFFA740DB.toInt()))
            add(BlockSpacingSpan(extraBottomPx = 12))
        }

        for (span in allNonMetricSpans) {
            assertFalse(
                "${span::class.simpleName} MUST NOT extend MetricAffectingSpan (patch 0017 invariant)",
                span is MetricAffectingSpan,
            )
            assertFalse(
                "${span::class.simpleName} MUST NOT implement UpdateLayout (patch 0017 invariant)",
                span is UpdateLayout,
            )
        }
    }

    @Test
    fun strikethroughInkSpanApplies68PercentAlphaAndStrikeThru() {
        val html = "<html>\n<p><s>struck item</s></p>\n</html>"
        val lines = HtmlCodec.readLines(html)!!
        val spannable = SpannableHtmlBridge.buildSpannable(lines, defaultColors)

        val strikeSpans = spannable.getSpans(0, spannable.length, StrikethroughInkSpan::class.java)
        assertEquals(1, strikeSpans.size)

        val paint = TextPaint().apply { color = defaultColors.foreground }
        strikeSpans[0].updateDrawState(paint)

        assertTrue(paint.isStrikeThruText)
        val alphaRatio = Color.alpha(paint.color) / 255f
        assertEquals(0.68f, alphaRatio, 0.015f)
    }

    @Test
    fun activeStyleMaskAccuratelyReportsHeadingBoldItalicStrikeListQuoteAndCode() {
        val html = """
            <html>
            <h2>Section</h2>
            <p>Normal <b><i>emphasis</i></b> and <u><s>crossed</s></u></p>
            <ul data-type="checkbox" data-indent="2">
            <li checked>Indented task</li>
            </ul>
            <blockquote>
            <p>Quote line</p>
            </blockquote>
            <codeblock>
            <p>fun main() {}</p>
            </codeblock>
            </html>
        """.trimIndent()

        val spannable = SpannableHtmlBridge.buildSpannable(HtmlCodec.readLines(html)!!, defaultColors)
        val fullText = spannable.toString()

        val h2Offset = fullText.indexOf("Section") + 2
        val h2State = SpannableHtmlBridge.activeStyleMask(spannable, h2Offset, h2Offset)
        assertEquals(2, h2State.headingLevel)
        assertNull(h2State.listKind)
        assertFalse(h2State.bold)

        val empStart = fullText.indexOf("emphasis")
        val empEnd = empStart + "emphasis".length
        val empState = SpannableHtmlBridge.activeStyleMask(spannable, empStart, empEnd)
        assertTrue(empState.bold)
        assertTrue(empState.italic)
        assertFalse(empState.underline)
        assertEquals(0, empState.headingLevel)

        val crossedStart = fullText.indexOf("crossed")
        val crossedState = SpannableHtmlBridge.activeStyleMask(
            spannable,
            crossedStart,
            crossedStart + "crossed".length,
        )
        assertTrue(crossedState.underline)
        assertTrue(crossedState.strike)

        val taskOffset = fullText.indexOf("Indented") + 3
        val taskState = SpannableHtmlBridge.activeStyleMask(spannable, taskOffset, taskOffset)
        assertEquals("checkbox", taskState.listKind)
        assertEquals(2, taskState.listLevel)

        val quoteOffset = fullText.indexOf("Quote") + 2
        val quoteState = SpannableHtmlBridge.activeStyleMask(spannable, quoteOffset, quoteOffset)
        assertTrue(quoteState.quote)

        val codeOffset = fullText.indexOf("main") + 1
        val codeState = SpannableHtmlBridge.activeStyleMask(spannable, codeOffset, codeOffset)
        assertTrue(codeState.codeBlock)
        assertTrue(codeState.isCode)
    }

    @Test
    fun highlightPaletteRoundtripsAllFiveHuesAndReportsActiveHighlightHue() {
        assertEquals(
            listOf("#A740DB", "#DD002A", "#A96300", "#00817B", "#006EE7"),
            HighlightHue.entries.map { it.hex },
        )

        for (hue in HighlightHue.entries) {
            val (fg, bg) = HighlightPalette.styleColors(hue)
            assertEquals(0xFF, Color.alpha(fg))
            assertEquals(0x33, Color.alpha(bg))
            assertEquals(hue.rgb, fg and 0x00FFFFFF)
            assertEquals(hue.rgb, bg and 0x00FFFFFF)
            assertEquals(hue.hex, HighlightPalette.argbToCssHex(fg))
            assertEquals("${hue.hex}33", HighlightPalette.argbToCssHex(bg))
            assertEquals(hue, HighlightPalette.hueOfCssColor(hue.hex.lowercase(Locale.ROOT)))
            assertEquals(hue, HighlightPalette.hueOfCssColor("${hue.hex}33"))

            val openTag = HighlightPalette.htmlOpenTag(hue)
            assertEquals("<span style=\"color: ${hue.hex}; background-color: ${hue.hex}33\">", openTag)

            val html = "<html>\n<p>Before ${openTag}coloured ${hue.key}</span> after</p>\n</html>"
            val lines = HtmlCodec.readLines(html)!!
            val spannable = SpannableHtmlBridge.buildSpannable(lines, defaultColors)

            val targetWord = "coloured ${hue.key}"
            val wordStart = spannable.toString().indexOf(targetWord)
            val wordEnd = wordStart + targetWord.length
            assertEquals(
                hue,
                SpannableHtmlBridge.activeStyleMask(spannable, wordStart, wordEnd).activeHighlightHue,
            )
            assertEquals(
                hue,
                SpannableHtmlBridge.activeStyleMask(spannable, wordStart + 3, wordStart + 3).activeHighlightHue,
            )
            assertNull(
                SpannableHtmlBridge.activeStyleMask(spannable, 1, 1).activeHighlightHue,
            )

            // Verify programmatic HighlightMarkSpan (sourceMark = null) also serializes identically
            val freshSpan = HighlightMarkSpan(bgColor = bg, textColor = fg, sourceMark = null)
            for (existing in spannable.getSpans(0, spannable.length, HighlightMarkSpan::class.java)) {
                val s = spannable.getSpanStart(existing)
                val e = spannable.getSpanEnd(existing)
                spannable.removeSpan(existing)
                spannable.setSpan(freshSpan, s, e, android.text.Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
            }
            assertEquals(html, SpannableHtmlBridge.toHtml(spannable))
        }

        // Also verify rgba(...) CSS input parses cleanly and maps to activeHighlightHue
        val rgbaHtml = "<html>\n<p><span style=\"color: #00817b; background-color: rgba(0, 129, 123, 0.2)\">minty</span></p>\n</html>"
        val rgbaSpannable = SpannableHtmlBridge.buildSpannable(HtmlCodec.readLines(rgbaHtml)!!, defaultColors)
        assertEquals(
            HighlightHue.MINT,
            SpannableHtmlBridge.activeStyleMask(rgbaSpannable, 2, 2).activeHighlightHue,
        )
    }

    @Test
    fun blockSpacingSpanIsNonMetricAppliesProportionalHeadingAndListSpacingAndNeverAltersSerializedHtml() {
        assertEquals(6f, SpannableHtmlBridge.headingExtraBottomDp(1), 0.001f)
        assertEquals(4f, SpannableHtmlBridge.headingExtraBottomDp(2), 0.001f)
        assertEquals(2f, SpannableHtmlBridge.headingExtraBottomDp(3), 0.001f)
        assertEquals(0f, SpannableHtmlBridge.headingExtraBottomDp(4), 0.001f)

        val html = """
            <html>
            <h1>Main Title</h1>
            <h2>Section Heading</h2>
            <h3>Subsection Heading</h3>
            <h4>Minor Heading</h4>
            <p>Intro paragraph</p>
            <ul>
            <li>Item one</li>
            <li>Item two</li>
            </ul>
            <h1>Trailing Heading</h1>
            </html>
        """.trimIndent()

        val lines = HtmlCodec.readLines(html)!!
        val spannable = SpannableHtmlBridge.buildSpannable(lines, defaultColors)

        val spacingSpans = spannable.getSpans(0, spannable.length, BlockSpacingSpan::class.java)
            .sortedBy { spannable.getSpanStart(it) }

        // Attaches ONLY to non-final h1 (12px), h2 (8px), h3 (4px), and final list item "Item two" (8px).
        // Does NOT attach to h4, mid-list "Item one", or trailing "Trailing Heading" at document end.
        assertEquals(4, spacingSpans.size)
        for (span in spacingSpans) {
            val rawSpan: Any = span
            assertFalse("BlockSpacingSpan MUST NOT be MetricAffectingSpan", rawSpan is MetricAffectingSpan)
            assertFalse("BlockSpacingSpan MUST NOT implement UpdateLayout", rawSpan is UpdateLayout)
        }

        val fullText = spannable.toString()

        val h1Start = fullText.indexOf("Main Title")
        val h1End = h1Start + "Main Title".length
        assertEquals(h1Start, spannable.getSpanStart(spacingSpans[0]))
        assertEquals(h1End, spannable.getSpanEnd(spacingSpans[0]))
        assertEquals(12, spacingSpans[0].extraBottomPx) // 6dp * 2.0f density

        val h2Start = fullText.indexOf("Section Heading")
        val h2End = h2Start + "Section Heading".length
        assertEquals(h2Start, spannable.getSpanStart(spacingSpans[1]))
        assertEquals(h2End, spannable.getSpanEnd(spacingSpans[1]))
        assertEquals(8, spacingSpans[1].extraBottomPx) // 4dp * 2.0f density

        val h3Start = fullText.indexOf("Subsection Heading")
        val h3End = h3Start + "Subsection Heading".length
        assertEquals(h3Start, spannable.getSpanStart(spacingSpans[2]))
        assertEquals(h3End, spannable.getSpanEnd(spacingSpans[2]))
        assertEquals(4, spacingSpans[2].extraBottomPx) // 2dp * 2.0f density

        val itemTwoStart = fullText.indexOf("Item two")
        val itemTwoEnd = itemTwoStart + "Item two".length
        assertEquals(itemTwoStart, spannable.getSpanStart(spacingSpans[3]))
        assertEquals(itemTwoEnd, spannable.getSpanEnd(spacingSpans[3]))
        assertEquals(8, spacingSpans[3].extraBottomPx) // 4dp * 2.0f density

        // Simulate wrapped visual lines on h1: first visual line does NOT add spacing, final visual line DOES
        val fmFirstLine = Paint.FontMetricsInt().apply {
            descent = 10
            bottom = 12
        }
        spacingSpans[0].chooseHeight(spannable, h1Start, h1Start + 4, 0, 0, fmFirstLine)
        assertEquals(10, fmFirstLine.descent)
        assertEquals(12, fmFirstLine.bottom)

        val fmLastLine = Paint.FontMetricsInt().apply {
            descent = 10
            bottom = 12
        }
        spacingSpans[0].chooseHeight(spannable, h1Start + 4, h1End + 1, 0, 0, fmLastLine)
        assertEquals(22, fmLastLine.descent)
        assertEquals(24, fmLastLine.bottom)

        // Zero impact on serialized HTML
        assertEquals(html, SpannableHtmlBridge.toHtml(spannable))
    }

    @Test
    fun blockSpacingDisabledAndRefreshBlockSpacingSpansRespectExactHeadingLevels() {
        val html = """
            <html>
            <h1>Heading 1</h1>
            <h2>Heading 2</h2>
            <h3>Heading 3</h3>
            <ul>
            <li>Only list item</li>
            </ul>
            <p>Tail</p>
            </html>
        """.trimIndent()
        val lines = HtmlCodec.readLines(html)!!

        // 1. buildSpannable with blockSpacingEnabled = false attaches zero BlockSpacingSpans
        val disabledSpannable = SpannableHtmlBridge.buildSpannable(
            lines = lines,
            colors = defaultColors,
            blockSpacingEnabled = false,
        )
        assertEquals(
            0,
            disabledSpannable.getSpans(0, disabledSpannable.length, BlockSpacingSpan::class.java).size,
        )

        // 2. refreshBlockSpacingSpans with blockSpacingEnabled = true populates exact per-level px
        SpannableHtmlBridge.refreshBlockSpacingSpans(
            editable = disabledSpannable,
            density = defaultColors.density,
            blockSpacingEnabled = true,
        )
        val refreshed = disabledSpannable.getSpans(0, disabledSpannable.length, BlockSpacingSpan::class.java)
            .sortedBy { disabledSpannable.getSpanStart(it) }
        assertEquals(listOf(12, 8, 4, 8), refreshed.map { it.extraBottomPx })

        // 3. Changing line 0 from HeadingSpan(1) to HeadingSpan(3) updates spacing from 12px -> 4px
        val h1Span = disabledSpannable.getSpans(0, 9, HeadingSpan::class.java).single { it.level == 1 }
        val h1Start = disabledSpannable.getSpanStart(h1Span)
        val h1End = disabledSpannable.getSpanEnd(h1Span)
        disabledSpannable.removeSpan(h1Span)
        disabledSpannable.setSpan(HeadingSpan(3), h1Start, h1End, android.text.Spanned.SPAN_INCLUSIVE_INCLUSIVE)

        SpannableHtmlBridge.refreshBlockSpacingSpans(
            editable = disabledSpannable,
            density = defaultColors.density,
            blockSpacingEnabled = true,
        )
        val afterDemote = disabledSpannable.getSpans(0, disabledSpannable.length, BlockSpacingSpan::class.java)
            .sortedBy { disabledSpannable.getSpanStart(it) }
        assertEquals(listOf(4, 8, 4, 8), afterDemote.map { it.extraBottomPx })

        // 4. refreshBlockSpacingSpans with blockSpacingEnabled = false removes all BlockSpacingSpans
        SpannableHtmlBridge.refreshBlockSpacingSpans(
            editable = disabledSpannable,
            density = defaultColors.density,
            blockSpacingEnabled = false,
        )
        assertEquals(
            0,
            disabledSpannable.getSpans(0, disabledSpannable.length, BlockSpacingSpan::class.java).size,
        )
    }

    @Test
    fun bulkFormattingAndCompactSaveMatchCodePointSerializationAfterEdits() {
        val html = buildString {
            append("<html>\n<h1>Title</h1>\n")
            repeat(150) {
                append("<p>$it <b>α &amp; <i>🙂 text</i></b> e\u0301 &lt; x<br>next</p>\n")
                append("<ul data-type=\"dash\">\n<li>item</li>\n<li></li>\n</ul>\n")
            }
            append("</html>")
        }
        val source = requireNotNull(HtmlCodec.readLines(html))
        val styled = SpannableHtmlBridge.buildSpannable(source, defaultColors)
        assertEquals(HtmlCodec.writeLines(source), SpannableHtmlBridge.toHtml(styled))
        val last = styled.toString().lastIndexOf("🙂")
        styled.setSpan(UnderlineMarkSpan(), last, last + 4, android.text.Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        styled.insert(last + 2, " & < > 🎉")
        val expanded = SpannableHtmlBridge.toDocLines(styled)
        assertEquals(HtmlCodec.writeLines(expanded), SpannableHtmlBridge.toHtml(styled))
        assertEquals("dash", expanded.last().kind)
        assertTrue(expanded.last().units.isEmpty())
    }

    @Test
    fun benchmark5000LineMixedDocumentUnderThreshold() {
        val boldMark = Mark(tag = "b", key = "", open = "<b>")
        val strikeMark = Mark(tag = "s", key = "", open = "<s>")

        fun unitsOf(text: String, marks: List<Mark> = emptyList()): List<DocUnit> =
            text.map { ch -> DocUnit(ch = ch.toString(), marks = marks) }

        val lines = ArrayList<DocLine>(5_000)
        for (i in 0 until 5_000) {
            val line = when (i % 5) {
                0 -> DocLine(
                    kind = if (i == 0) "h1" else "h2",
                    units = unitsOf("Section heading number $i"),
                )
                1 -> DocLine(
                    kind = "p",
                    units = unitsOf("Paragraph body line $i with ") +
                        unitsOf("bold tokens", listOf(boldMark)) +
                        unitsOf(" and plain words."),
                )
                2 -> DocLine(
                    kind = "ul",
                    level = i % 3,
                    units = unitsOf("Bullet point item $i in stress test"),
                )
                3 -> DocLine(
                    kind = "checkbox",
                    level = i % 2,
                    checked = (i % 2 == 0),
                    units = unitsOf(
                        "Checklist task item $i",
                        if (i % 2 == 0) listOf(strikeMark) else emptyList(),
                    ),
                )
                else -> DocLine(
                    kind = "ol",
                    level = 0,
                    units = unitsOf("Ordered step $i for throughput measurement"),
                )
            }
            lines.add(line)
        }

        val t0 = System.nanoTime()
        val spannable = SpannableHtmlBridge.buildSpannable(lines, defaultColors)
        val buildMs = (System.nanoTime() - t0) / 1_000_000.0

        val t1 = System.nanoTime()
        val roundtripped = SpannableHtmlBridge.toDocLines(spannable)
        val toDocLinesMs = (System.nanoTime() - t1) / 1_000_000.0

        println(
            String.format(
                Locale.US,
                "BENCHMARK_5000_LINES: buildSpannable=%.2fms, toDocLines=%.2fms, chars=%d",
                buildMs,
                toDocLinesMs,
                spannable.length,
            ),
        )

        assertEquals(5_000, roundtripped.size)
        assertTrue(sameLines(lines, roundtripped))
        assertTrue("buildSpannable took ${buildMs}ms (> 3000ms)", buildMs < 3_000.0)
        assertTrue("toDocLines took ${toDocLinesMs}ms (> 3000ms)", toDocLinesMs < 3_000.0)
    }
}
