package com.adawoodjee.notes.poc.editor

import android.graphics.Color
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import com.adawoodjee.notes.core.document.DocLine
import com.adawoodjee.notes.core.document.DocUnit
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.Mark
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.isList
import com.adawoodjee.notes.core.document.sameMark
import java.util.Locale
import kotlin.math.roundToInt

data class EditorStyleColors(
    val foreground: Int,
    val mutedForeground: Int,
    val limeTint: Int,
    val background: Int,
    val codeBackground: Int,
    val highlightDefaultBg: Int,
    val linkColor: Int,
    val density: Float,
)

data class SelectionStyleState(
    val headingLevel: Int = 0,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val inlineCode: Boolean = false,
    val activeHighlightHue: HighlightHue? = null,
    val listKind: String? = null,
    val listLevel: Int = 0,
    val quote: Boolean = false,
    val codeBlock: Boolean = false,
) {
    val isCode: Boolean
        get() = inlineCode || codeBlock

    val bitmask: Int
        get() {
            var mask = headingLevel and 0x7
            if (bold) mask = mask or FLAG_BOLD
            if (italic) mask = mask or FLAG_ITALIC
            if (underline) mask = mask or FLAG_UNDERLINE
            if (strike) mask = mask or FLAG_STRIKE
            if (inlineCode) mask = mask or FLAG_INLINE_CODE
            if (quote) mask = mask or FLAG_QUOTE
            if (codeBlock) mask = mask or FLAG_CODE_BLOCK
            when (listKind) {
                "ul" -> mask = mask or FLAG_LIST_BULLET
                "ol" -> mask = mask or FLAG_LIST_NUMBERED
                "dash" -> mask = mask or FLAG_LIST_DASH
                "checkbox" -> mask = mask or FLAG_LIST_CHECKBOX
            }
            return mask
        }

    companion object {
        const val FLAG_BOLD: Int = 1 shl 3
        const val FLAG_ITALIC: Int = 1 shl 4
        const val FLAG_UNDERLINE: Int = 1 shl 5
        const val FLAG_STRIKE: Int = 1 shl 6
        const val FLAG_INLINE_CODE: Int = 1 shl 7
        const val FLAG_QUOTE: Int = 1 shl 8
        const val FLAG_CODE_BLOCK: Int = 1 shl 9
        const val FLAG_LIST_BULLET: Int = 1 shl 10
        const val FLAG_LIST_NUMBERED: Int = 1 shl 11
        const val FLAG_LIST_DASH: Int = 1 shl 12
        const val FLAG_LIST_CHECKBOX: Int = 1 shl 13
    }
}

object SpannableHtmlBridge {

    internal const val H1_EXTRA_BOTTOM_DP: Float = 6f
    internal const val H2_EXTRA_BOTTOM_DP: Float = 4f
    internal const val H3_EXTRA_BOTTOM_DP: Float = 2f
    internal const val LIST_END_EXTRA_BOTTOM_DP: Float = 4f

    private const val LINE_KIND_OTHER: Int = 0
    private const val LINE_KIND_H1: Int = 1
    private const val LINE_KIND_H2: Int = 2
    private const val LINE_KIND_H3: Int = 3
    private const val LINE_KIND_LIST: Int = 4

    internal fun headingExtraBottomDp(level: Int): Float = when (level) {
        1 -> H1_EXTRA_BOTTOM_DP
        2 -> H2_EXTRA_BOTTOM_DP
        3 -> H3_EXTRA_BOTTOM_DP
        else -> 0f
    }

    private val MARK_TAG_RANK: Map<String, Int> = mapOf(
        "a" to 0,
        "span" to 1,
        "b" to 2,
        "i" to 3,
        "u" to 4,
        "s" to 5,
        "code" to 6,
    )

    private val HREF_ATTR_RE = Regex("\\bhref=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
    private val STYLE_ATTR_RE = Regex("\\bstyle=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
    private val RGB_RE = Regex("^rgba?\\(([^)]+)\\)$", RegexOption.IGNORE_CASE)

    private class PendingSpan(
        val span: Any,
        val start: Int,
        val end: Int,
        val flags: Int,
    )

    // The platform constructor copies all spans and builds its interval tree
    // once. Calling setSpan repeatedly rebuilds that tree for each insertion.
    private class SpanSource(
        private val text: String,
        private val entries: List<PendingSpan>,
    ) : Spanned, CharSequence by text, android.text.GetChars {
        private val index = java.util.IdentityHashMap<Any, PendingSpan>(entries.size).apply {
            for (entry in this@SpanSource.entries) put(entry.span, entry)
        }

        override fun toString() = text
        override fun getChars(start: Int, end: Int, dest: CharArray, destoff: Int) {
            text.toCharArray(dest, destoff, start, end)
        }

        override fun getSpanStart(tag: Any?) = index[tag]?.start ?: -1
        override fun getSpanEnd(tag: Any?) = index[tag]?.end ?: -1
        override fun getSpanFlags(tag: Any?) = index[tag]?.flags ?: 0

        @Suppress("UNCHECKED_CAST")
        override fun <T> getSpans(start: Int, end: Int, type: Class<T>): Array<T> {
            if (start == 0 && end == length && type == Any::class.java) {
                return Array(entries.size) { entries[it].span } as Array<T>
            }
            val matches = entries.filter {
                type.isInstance(it.span) && it.start <= end && it.end >= start &&
                    (start == end || it.start == it.end || (it.start < end && it.end > start))
            }
            val result = java.lang.reflect.Array.newInstance(type, matches.size) as Array<T>
            for (i in matches.indices) result[i] = matches[i].span as T
            return result
        }

        override fun nextSpanTransition(start: Int, limit: Int, type: Class<*>?): Int {
            var next = limit
            for (entry in entries) {
                if (type != null && !type.isInstance(entry.span)) continue
                if (entry.start > start) next = minOf(next, entry.start)
                if (entry.end > start) next = minOf(next, entry.end)
            }
            return next
        }
    }

    private class OpenMarkRun(
        val mark: Mark,
        val start: Int,
    )

    private class IndexedSpan(
        val span: Any,
        val start: Int,
        val end: Int,
    )

    fun buildSpannable(
        lines: List<DocLine>,
        colors: EditorStyleColors,
        blockSpacingEnabled: Boolean = true,
    ): SpannableStringBuilder {
        if (lines.isEmpty()) {
            return SpannableStringBuilder().apply {
                setSpan(HeadingSpan(1), 0, 0, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            }
        }

        val sb = StringBuilder(lines.size * 24)
        val pendingSpans = ArrayList<PendingSpan>(lines.size * 2)
        val orderedCounters = IntArray(MAX_LIST_INDENT_LEVEL + 1)
        val openRuns = LinkedHashMap<String, OpenMarkRun>(4)
        val listEndSpacingPx = if (blockSpacingEnabled) {
            (LIST_END_EXTRA_BOTTOM_DP * colors.density).roundToInt()
        } else {
            0
        }

        for (lineIndex in lines.indices) {
            if (lineIndex > 0) {
                sb.append('\n')
            }
            val line = lines[lineIndex]
            val lineStart = sb.length

            openRuns.clear()
            for (unit in line.units) {
                val uStart = sb.length

                // Close any active inline mark run that does not continue on this unit.
                if (openRuns.isNotEmpty()) {
                    val iter = openRuns.entries.iterator()
                    while (iter.hasNext()) {
                        val entry = iter.next()
                        val activeMark = entry.value.mark
                        val continues = unit.marks.any { sameMark(it, activeMark) }
                        if (!continues) {
                            if (uStart > entry.value.start) {
                                createInlineSpan(activeMark, colors)?.let { span ->
                                    pendingSpans.add(
                                        PendingSpan(
                                            span = span,
                                            start = entry.value.start,
                                            end = uStart,
                                            flags = Spanned.SPAN_EXCLUSIVE_INCLUSIVE,
                                        ),
                                    )
                                }
                            }
                            iter.remove()
                        }
                    }
                }

                // Open newly started inline mark runs.
                for (mark in unit.marks) {
                    if (!openRuns.containsKey(mark.tag)) {
                        openRuns[mark.tag] = OpenMarkRun(mark = mark, start = uStart)
                    }
                }

                if (unit.atom) {
                    sb.append(OBJECT_REPLACEMENT_CHAR)
                    pendingSpans.add(
                        PendingSpan(
                            span = AtomUnitSpan(unit.ch),
                            start = uStart,
                            end = uStart + 1,
                            flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        ),
                    )
                } else {
                    sb.append(unit.ch)
                }
            }

            val lineEnd = sb.length
            if (openRuns.isNotEmpty()) {
                for (run in openRuns.values) {
                    if (lineEnd > run.start) {
                        createInlineSpan(run.mark, colors)?.let { span ->
                            pendingSpans.add(
                                PendingSpan(
                                    span = span,
                                    start = run.start,
                                    end = lineEnd,
                                    flags = Spanned.SPAN_EXCLUSIVE_INCLUSIVE,
                                ),
                            )
                        }
                    }
                }
                openRuns.clear()
            }

            // Track contiguous <ol> item numbers per indent level matching HtmlCodec nesting rules.
            if (isList(line)) {
                val lvl = line.level.coerceIn(0, MAX_LIST_INDENT_LEVEL)
                for (deeper in (lvl + 1)..MAX_LIST_INDENT_LEVEL) {
                    orderedCounters[deeper] = 0
                }
                val listSpan: Any = when (line.kind) {
                    "ul" -> {
                        orderedCounters[lvl] = 0
                        BulletListSpan(level = lvl, color = colors.foreground, density = colors.density)
                    }
                    "dash" -> {
                        orderedCounters[lvl] = 0
                        DashListSpan(level = lvl, color = colors.mutedForeground, density = colors.density)
                    }
                    "ol" -> {
                        orderedCounters[lvl] += 1
                        NumberedListSpan(
                            level = lvl,
                            number = orderedCounters[lvl],
                            color = colors.mutedForeground,
                            density = colors.density,
                        )
                    }
                    "checkbox" -> {
                        orderedCounters[lvl] = 0
                        CheckboxListSpan(
                            level = lvl,
                            checked = line.checked,
                            strokeColor = colors.mutedForeground,
                            fillColor = colors.limeTint,
                            checkCutoutColor = colors.background,
                            density = colors.density,
                        )
                    }
                    else -> {
                        orderedCounters[lvl] = 0
                        BulletListSpan(level = lvl, color = colors.foreground, density = colors.density)
                    }
                }
                pendingSpans.add(
                    PendingSpan(
                        span = listSpan,
                        start = lineStart,
                        end = lineEnd,
                        flags = Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                    ),
                )
                if (blockSpacingEnabled && lineIndex < lines.lastIndex && !isList(lines[lineIndex + 1]) && listEndSpacingPx > 0) {
                    pendingSpans.add(
                        PendingSpan(
                            span = BlockSpacingSpan(listEndSpacingPx),
                            start = lineStart,
                            end = lineEnd,
                            flags = Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                        ),
                    )
                }
            } else {
                orderedCounters.fill(0)
                when {
                    line.box == "blockquote" -> {
                        pendingSpans.add(
                            PendingSpan(
                                span = QuoteSpan(
                                    barColor = colors.limeTint,
                                    textColor = colors.mutedForeground,
                                    density = colors.density,
                                ),
                                start = lineStart,
                                end = lineEnd,
                                flags = Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                            ),
                        )
                    }
                    line.box == "codeblock" -> {
                        pendingSpans.add(
                            PendingSpan(
                                span = CodeBlockSpan(
                                    bgColor = colors.codeBackground,
                                    density = colors.density,
                                ),
                                start = lineStart,
                                end = lineEnd,
                                flags = Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                            ),
                        )
                        pendingSpans.add(
                            PendingSpan(
                                span = CodeBlockMonoSpan(),
                                start = lineStart,
                                end = lineEnd,
                                flags = Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                            ),
                        )
                    }
                    line.kind.length == 2 && line.kind[0] == 'h' && line.kind[1] in '1'..'6' -> {
                        val hLevel = line.kind[1] - '0'
                        pendingSpans.add(
                            PendingSpan(
                                span = HeadingSpan(hLevel),
                                start = lineStart,
                                end = lineEnd,
                                flags = Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                            ),
                        )
                        if (blockSpacingEnabled && hLevel in 1..3 && lineIndex < lines.lastIndex) {
                            val headingSpacingPx = (headingExtraBottomDp(hLevel) * colors.density).roundToInt()
                            if (headingSpacingPx > 0) {
                                pendingSpans.add(
                                    PendingSpan(
                                        span = BlockSpacingSpan(headingSpacingPx),
                                        start = lineStart,
                                        end = lineEnd,
                                        flags = Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            if (line.align.isNotEmpty()) {
                pendingSpans.add(
                    PendingSpan(
                        span = ParagraphAlignSpan(line.align),
                        start = lineStart,
                        end = lineEnd,
                        flags = Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                    ),
                )
            }
        }

        if (pendingSpans.size >= 256) {
            return SpannableStringBuilder(SpanSource(sb.toString(), pendingSpans))
        }
        val ssb = SpannableStringBuilder(sb)
        for (ps in pendingSpans) {
            ssb.setSpan(ps.span, ps.start, ps.end, ps.flags)
        }
        return ssb
    }

    fun toDocLines(
        spanned: Spanned,
        fallbackBox: String = "",
    ): List<DocLine> = collectLines(spanned, fallbackBox, compact = false)

    // HTML only needs boundaries where formatting changes. Public DocLines
    // still carry a unit per code point for cursor and range operations.
    private fun collectLines(spanned: Spanned, fallbackBox: String, compact: Boolean): List<DocLine> {
        val fullText = spanned.toString()
        val totalLen = fullText.length

        // Collect all '\n'-delimited line boundaries in one linear pass.
        val lineStarts = ArrayList<Int>(32)
        val lineEnds = ArrayList<Int>(32)
        var cursor = 0
        while (true) {
            val nl = fullText.indexOf('\n', cursor)
            if (nl == -1) {
                lineStarts.add(cursor)
                lineEnds.add(totalLen)
                break
            } else {
                lineStarts.add(cursor)
                lineEnds.add(nl)
                cursor = nl + 1
            }
        }

        // Single bulk getSpans call across the whole buffer to guarantee O(N + S log S) performance.
        val rawSpans = spanned.getSpans(0, totalLen, Any::class.java)
        val indexedSpans = ArrayList<IndexedSpan>(rawSpans.size)
        for (span in rawSpans) {
            if (!isEditorRelevantSpan(span)) continue
            val sStart = spanned.getSpanStart(span)
            val sEnd = spanned.getSpanEnd(span)
            if (sStart >= 0 && sEnd >= sStart) {
                indexedSpans.add(IndexedSpan(span = span, start = sStart, end = sEnd))
            }
        }
        indexedSpans.sortBy { it.start }

        val result = ArrayList<DocLine>(lineStarts.size)
        val active = ArrayList<IndexedSpan>(16)
        val localInlines = ArrayList<IndexedSpan>(8)
        val localAtoms = ArrayList<IndexedSpan>(2)
        var spanCursor = 0

        for (lineIdx in lineStarts.indices) {
            val lStart = lineStarts[lineIdx]
            val lEnd = lineEnds[lineIdx]

            // Advance sweep: add spans starting at or before lEnd.
            while (spanCursor < indexedSpans.size && indexedSpans[spanCursor].start <= lEnd) {
                active.add(indexedSpans[spanCursor])
                spanCursor++
            }

            // Prune spans that ended strictly before lStart (or ended at lStart with positive length).
            var i = active.size - 1
            while (i >= 0) {
                val item = active[i]
                if (item.end < lStart || (item.end == lStart && item.start < item.end)) {
                    active.removeAt(i)
                }
                i--
            }

            var headingSpan: HeadingSpan? = null
            var listSpan: ListLineSpan? = null
            var hasQuote = false
            var hasCodeBlock = false
            var align = ""
            localInlines.clear()
            localAtoms.clear()

            for (item in active) {
                when (val s = item.span) {
                    is ListLineSpan -> {
                        if (paragraphSpanCoversLine(item.start, item.end, lStart, lEnd)) {
                            listSpan = s
                        }
                    }
                    is HeadingSpan -> {
                        if (paragraphSpanCoversLine(item.start, item.end, lStart, lEnd)) {
                            headingSpan = s
                        }
                    }
                    is QuoteSpan -> {
                        if (paragraphSpanCoversLine(item.start, item.end, lStart, lEnd)) {
                            hasQuote = true
                        }
                    }
                    is CodeBlockSpan -> {
                        if (paragraphSpanCoversLine(item.start, item.end, lStart, lEnd)) {
                            hasCodeBlock = true
                        }
                    }
                    is ParagraphAlignSpan -> {
                        if (paragraphSpanCoversLine(item.start, item.end, lStart, lEnd)) {
                            align = s.align
                        }
                    }
                    is InlineMarkSpan -> {
                        if (item.start < lEnd && item.end > lStart) {
                            localInlines.add(item)
                        }
                    }
                    is AtomUnitSpan -> {
                        if (item.start < lEnd && item.end > lStart) {
                            localAtoms.add(item)
                        }
                    }
                }
            }

            var kind = "p"
            var box = ""
            var level = 0
            var checked = false

            if (listSpan != null) {
                kind = listSpan.kind
                level = listSpan.level.coerceIn(0, MAX_LIST_INDENT_LEVEL)
                checked = (listSpan as? CheckboxListSpan)?.checked == true
            } else if (hasCodeBlock) {
                kind = "p"
                box = "codeblock"
            } else if (hasQuote) {
                kind = "p"
                box = "blockquote"
            } else if (headingSpan != null) {
                kind = "h${headingSpan.level}"
            } else if (fallbackBox.isNotEmpty()) {
                kind = "p"
                box = fallbackBox
            }

            val units: List<DocUnit> = if (lStart == lEnd) {
                emptyList()
            } else if (localInlines.isEmpty() && localAtoms.isEmpty()) {
                if (compact) listOf(DocUnit(fullText.substring(lStart, lEnd))) else buildPlainUnits(fullText, lStart, lEnd)
            } else {
                buildMarkedUnits(fullText, lStart, lEnd, localInlines, localAtoms, compact)
            }

            result.add(
                DocLine(
                    kind = kind,
                    box = box,
                    level = level,
                    checked = checked,
                    align = align,
                    units = units,
                ),
            )
        }

        return result
    }

    fun toHtml(spanned: Spanned): String = HtmlCodec.writeLines(collectLines(spanned, "", compact = true))

    fun documentFromHtml(html: String): NoteDocument = NoteDocument.fromHtml(html)

    fun activeStyleMask(
        spanned: Spanned,
        start: Int,
        end: Int,
    ): SelectionStyleState {
        val len = spanned.length
        val selStart = minOf(start, end).coerceIn(0, len)
        val selEnd = maxOf(start, end).coerceIn(0, len)

        val lineStart = findParagraphStart(spanned, selStart)
        val lineEnd = findParagraphEnd(spanned, selStart)

        var headingLevel = 0
        var listKind: String? = null
        var listLevel = 0
        var quote = false
        var codeBlock = false

        val paraCandidates = spanned.getSpans(lineStart, lineEnd, Any::class.java)
        for (span in paraCandidates) {
            val sStart = spanned.getSpanStart(span)
            val sEnd = spanned.getSpanEnd(span)
            if (!paragraphSpanCoversLine(sStart, sEnd, lineStart, lineEnd)) continue
            when (span) {
                is ListLineSpan -> {
                    listKind = span.kind
                    listLevel = span.level.coerceIn(0, MAX_LIST_INDENT_LEVEL)
                }
                is HeadingSpan -> headingLevel = span.level
                is QuoteSpan -> quote = true
                is CodeBlockSpan -> codeBlock = true
            }
        }
        if (listKind != null || quote || codeBlock) {
            headingLevel = 0
        }

        val queryStart = maxOf(0, selStart - 1)
        val queryEnd = minOf(len, selEnd + 1)
        val inlineSpans = spanned.getSpans(queryStart, queryEnd, InlineMarkSpan::class.java)

        val bold = isInlineMarkActive(spanned, inlineSpans, BoldMarkSpan::class.java, selStart, selEnd, lineStart)
        val italic = isInlineMarkActive(spanned, inlineSpans, ItalicMarkSpan::class.java, selStart, selEnd, lineStart)
        val underline = isInlineMarkActive(spanned, inlineSpans, UnderlineMarkSpan::class.java, selStart, selEnd, lineStart)
        val strike = isInlineMarkActive(spanned, inlineSpans, StrikethroughInkSpan::class.java, selStart, selEnd, lineStart)
        val inlineCode = isInlineMarkActive(spanned, inlineSpans, InlineCodeSpan::class.java, selStart, selEnd, lineStart)
        val activeHighlightHue = resolveActiveHighlightHue(spanned, inlineSpans, selStart, selEnd, lineStart)

        return SelectionStyleState(
            headingLevel = headingLevel,
            bold = bold,
            italic = italic,
            underline = underline,
            strike = strike,
            inlineCode = inlineCode,
            activeHighlightHue = activeHighlightHue,
            listKind = listKind,
            listLevel = listLevel,
            quote = quote,
            codeBlock = codeBlock,
        )
    }

    /**
     * Reconciles [BlockSpacingSpan] across [editable] after block-style or list mutations
     * without running HTML serialization.
     */
    internal fun refreshBlockSpacingSpans(
        editable: Editable,
        density: Float,
        blockSpacingEnabled: Boolean = true,
    ) {
        val totalLen = editable.length
        if (!blockSpacingEnabled) {
            for (existing in editable.getSpans(0, totalLen, BlockSpacingSpan::class.java)) {
                editable.removeSpan(existing)
            }
            return
        }

        val lineStarts = ArrayList<Int>(16)
        val lineEnds = ArrayList<Int>(16)
        var cursor = 0
        while (true) {
            val nl = editable.indexOf('\n', cursor)
            if (nl == -1) {
                lineStarts.add(cursor)
                lineEnds.add(totalLen)
                break
            } else {
                lineStarts.add(cursor)
                lineEnds.add(nl)
                cursor = nl + 1
            }
        }

        val lineCount = lineStarts.size
        val lineKinds = IntArray(lineCount) // 0 = other, 1..3 = h1..h3, 4 = list
        for (span in editable.getSpans(0, totalLen, HeadingSpan::class.java)) {
            if (span.level !in 1..3) continue
            val sStart = editable.getSpanStart(span)
            val sEnd = editable.getSpanEnd(span)
            for (i in 0 until lineCount) {
                if (paragraphSpanCoversLine(sStart, sEnd, lineStarts[i], lineEnds[i])) {
                    lineKinds[i] = span.level
                }
            }
        }
        for (span in editable.getSpans(0, totalLen, ListLineSpan::class.java)) {
            val sStart = editable.getSpanStart(span)
            val sEnd = editable.getSpanEnd(span)
            for (i in 0 until lineCount) {
                if (paragraphSpanCoversLine(sStart, sEnd, lineStarts[i], lineEnds[i])) {
                    lineKinds[i] = LINE_KIND_LIST
                }
            }
        }

        val h1SpacingPx = (H1_EXTRA_BOTTOM_DP * density).roundToInt()
        val h2SpacingPx = (H2_EXTRA_BOTTOM_DP * density).roundToInt()
        val h3SpacingPx = (H3_EXTRA_BOTTOM_DP * density).roundToInt()
        val listEndSpacingPx = (LIST_END_EXTRA_BOTTOM_DP * density).roundToInt()
        val existingByLine = arrayOfNulls<BlockSpacingSpan>(lineCount)

        for (existing in editable.getSpans(0, totalLen, BlockSpacingSpan::class.java)) {
            val sStart = editable.getSpanStart(existing)
            val sEnd = editable.getSpanEnd(existing)
            var matchedLine = -1
            for (i in 0 until lineCount) {
                if (sStart == lineStarts[i] && sEnd == lineEnds[i] && existingByLine[i] == null) {
                    matchedLine = i
                    break
                }
            }
            if (matchedLine >= 0) {
                existingByLine[matchedLine] = existing
            } else {
                editable.removeSpan(existing)
            }
        }

        for (i in 0 until lineCount) {
            val desiredPx = when {
                i >= lineCount - 1 -> 0
                lineKinds[i] == LINE_KIND_H1 -> h1SpacingPx
                lineKinds[i] == LINE_KIND_H2 -> h2SpacingPx
                lineKinds[i] == LINE_KIND_H3 -> h3SpacingPx
                lineKinds[i] == LINE_KIND_LIST && lineKinds[i + 1] != LINE_KIND_LIST -> listEndSpacingPx
                else -> 0
            }
            val current = existingByLine[i]
            if (desiredPx <= 0) {
                if (current != null) editable.removeSpan(current)
            } else if (current == null || current.extraBottomPx != desiredPx) {
                if (current != null) editable.removeSpan(current)
                editable.setSpan(
                    BlockSpacingSpan(desiredPx),
                    lineStarts[i],
                    lineEnds[i],
                    Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                )
            }
        }
    }

    internal fun paragraphSpanCoversLine(
        spanStart: Int,
        spanEnd: Int,
        lineStart: Int,
        lineEnd: Int,
    ): Boolean {
        if (spanStart < 0 || spanEnd < spanStart) return false
        return if (lineStart == lineEnd) {
            if (spanStart == spanEnd) {
                spanStart == lineStart
            } else {
                spanStart <= lineStart && spanEnd > lineStart
            }
        } else {
            if (spanStart == spanEnd) {
                spanStart == lineStart
            } else {
                spanStart < lineEnd && spanEnd > lineStart
            }
        }
    }

    internal fun findParagraphStart(text: CharSequence, offset: Int): Int {
        var i = (offset - 1).coerceAtMost(text.length - 1)
        while (i >= 0) {
            if (text[i] == '\n') return i + 1
            i--
        }
        return 0
    }

    internal fun findParagraphEnd(text: CharSequence, offset: Int): Int {
        var i = offset.coerceAtLeast(0)
        val len = text.length
        while (i < len) {
            if (text[i] == '\n') return i
            i++
        }
        return len
    }

    private fun <T : InlineMarkSpan> isInlineMarkActive(
        spanned: Spanned,
        candidates: Array<InlineMarkSpan>,
        targetClass: Class<T>,
        selStart: Int,
        selEnd: Int,
        lineStart: Int,
    ): Boolean {
        if (selStart < selEnd) {
            var checkedChars = 0
            var pos = selStart
            while (pos < selEnd) {
                if (spanned[pos] != '\n') {
                    checkedChars++
                    var covered = false
                    for (span in candidates) {
                        if (!targetClass.isInstance(span)) continue
                        val sStart = spanned.getSpanStart(span)
                        val sEnd = spanned.getSpanEnd(span)
                        if (sStart <= pos && sEnd > pos) {
                            covered = true
                            break
                        }
                    }
                    if (!covered) return false
                }
                pos++
            }
            if (checkedChars > 0) return true
        }

        // Collapsed selection
        for (span in candidates) {
            if (!targetClass.isInstance(span)) continue
            val sStart = spanned.getSpanStart(span)
            val sEnd = spanned.getSpanEnd(span)
            if (sStart == selStart && sEnd == selStart) return true
            if (selStart > lineStart) {
                if (sStart < selStart && sEnd >= selStart) return true
            } else {
                if (sStart <= selStart && sEnd > selStart) return true
            }
        }
        return false
    }

    private fun resolveActiveHighlightHue(
        spanned: Spanned,
        candidates: Array<InlineMarkSpan>,
        selStart: Int,
        selEnd: Int,
        lineStart: Int,
    ): HighlightHue? {
        if (selStart < selEnd) {
            var commonHue: HighlightHue? = null
            var checkedChars = 0
            var pos = selStart
            while (pos < selEnd) {
                if (spanned[pos] != '\n') {
                    checkedChars++
                    var hueAtPos: HighlightHue? = null
                    for (span in candidates) {
                        if (span !is HighlightMarkSpan) continue
                        val sStart = spanned.getSpanStart(span)
                        val sEnd = spanned.getSpanEnd(span)
                        if (sStart <= pos && sEnd > pos) {
                            hueAtPos = HighlightPalette.hueOfSpan(span)
                            if (hueAtPos != null) break
                        }
                    }
                    if (hueAtPos == null) return null
                    if (commonHue == null) {
                        commonHue = hueAtPos
                    } else if (commonHue != hueAtPos) {
                        return null
                    }
                }
                pos++
            }
            if (checkedChars > 0) return commonHue
        }

        // Collapsed selection
        for (span in candidates) {
            if (span !is HighlightMarkSpan) continue
            val sStart = spanned.getSpanStart(span)
            val sEnd = spanned.getSpanEnd(span)
            val active = when {
                sStart == selStart && sEnd == selStart -> true
                selStart > lineStart -> sStart < selStart && sEnd >= selStart
                else -> sStart <= selStart && sEnd > selStart
            }
            if (active) {
                HighlightPalette.hueOfSpan(span)?.let { return it }
            }
        }
        return null
    }

    private fun isEditorRelevantSpan(span: Any): Boolean =
        span is HeadingSpan ||
            span is ListLineSpan ||
            span is QuoteSpan ||
            span is CodeBlockSpan ||
            span is ParagraphAlignSpan ||
            span is InlineMarkSpan ||
            span is AtomUnitSpan

    private fun buildPlainUnits(text: String, start: Int, end: Int): List<DocUnit> {
        val units = ArrayList<DocUnit>(end - start)
        var idx = start
        while (idx < end) {
            val cp = text.codePointAt(idx)
            val count = Character.charCount(cp)
            units.add(DocUnit(ch = text.substring(idx, idx + count)))
            idx += count
        }
        return units
    }

    private fun buildMarkedUnits(
        text: String,
        start: Int,
        end: Int,
        inlineSpans: List<IndexedSpan>,
        atomSpans: List<IndexedSpan>,
        compact: Boolean,
    ): List<DocUnit> {
        val units = ArrayList<DocUnit>(if (compact) 8 else end - start)
        var idx = start
        while (idx < end) {
            val cp = text.codePointAt(idx)
            val count = if (compact && atomSpans.isEmpty()) {
                var next = end
                for (span in inlineSpans) {
                    if (span.start > idx) next = minOf(next, span.start)
                    if (span.end > idx) next = minOf(next, span.end)
                }
                // Match the code-point path if a span ends inside a surrogate pair.
                if (next < end && text[next].isLowSurrogate() && text[next - 1].isHighSurrogate()) next++
                next - idx
            } else Character.charCount(cp)

            var atomHtml: String? = null
            if (atomSpans.isNotEmpty()) {
                for (a in atomSpans) {
                    if (a.start <= idx && a.end > idx) {
                        atomHtml = (a.span as AtomUnitSpan).rawHtml
                        break
                    }
                }
            }

            val marks = if (inlineSpans.isEmpty()) {
                emptyList()
            } else {
                var collected: MutableList<Mark>? = null
                for (ins in inlineSpans) {
                    if (ins.start <= idx && ins.end > idx) {
                        val mark = (ins.span as InlineMarkSpan).toMark()
                        val list = collected ?: ArrayList<Mark>(3).also { collected = it }
                        if (list.none { it.tag == mark.tag }) {
                            list.add(mark)
                        }
                    }
                }
                val finalMarks = collected
                if (finalMarks == null) {
                    emptyList()
                } else {
                    if (finalMarks.size > 1) {
                        finalMarks.sortBy { MARK_TAG_RANK[it.tag] ?: Int.MAX_VALUE }
                    }
                    finalMarks
                }
            }

            if (atomHtml != null) {
                units.add(DocUnit(ch = atomHtml, atom = true, marks = marks))
            } else {
                units.add(DocUnit(ch = text.substring(idx, idx + count), atom = false, marks = marks))
            }
            idx += count
        }
        return units
    }

    private fun createInlineSpan(mark: Mark, colors: EditorStyleColors): InlineMarkSpan? =
        when (mark.tag) {
            "b" -> BoldMarkSpan(sourceMark = mark)
            "i" -> ItalicMarkSpan(sourceMark = mark)
            "u" -> UnderlineMarkSpan(sourceMark = mark)
            "s" -> StrikethroughInkSpan(
                inkColorWithAlpha = StrikethroughInkSpan.withStrikeAlpha(colors.foreground),
                sourceMark = mark,
            )
            "code" -> InlineCodeSpan(bgColor = colors.codeBackground, sourceMark = mark)
            "span" -> parseHighlightSpan(mark, colors)
            "a" -> parseLinkSpan(mark, colors)
            else -> null
        }

    private fun parseLinkSpan(mark: Mark, colors: EditorStyleColors): LinkMarkSpan {
        val rawAttr = HREF_ATTR_RE.find(mark.open)?.groupValues?.get(1)
        val url = when {
            rawAttr != null -> HtmlCodec.decodeEntities(rawAttr)
            mark.key.startsWith("href=") -> mark.key.removePrefix("href=")
            else -> ""
        }
        return LinkMarkSpan(url = url, linkColor = colors.linkColor, sourceMark = mark)
    }

    private fun parseHighlightSpan(mark: Mark, colors: EditorStyleColors): HighlightMarkSpan {
        val rawStyle = STYLE_ATTR_RE.find(mark.open)?.groupValues?.get(1)?.let(HtmlCodec::decodeEntities)
            ?: mark.key.removePrefix("style=")
        var bgColor: Int? = null
        var fgColor: Int? = null

        for (decl in rawStyle.split(';')) {
            val colonIdx = decl.indexOf(':')
            if (colonIdx <= 0) continue
            val prop = decl.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
            val value = decl.substring(colonIdx + 1).trim()
            when (prop) {
                "background-color", "background" -> bgColor = parseCssColor(value)
                "color" -> fgColor = parseCssColor(value)
            }
        }

        return HighlightMarkSpan(
            bgColor = bgColor ?: colors.highlightDefaultBg,
            textColor = fgColor,
            sourceMark = mark,
        )
    }

    internal fun parseCssColor(value: String): Int? {
        val v = value.trim().lowercase(Locale.ROOT)
        if (v.isEmpty()) return null

        if (v.startsWith("#")) {
            val hex = v.substring(1)
            return when (hex.length) {
                3 -> {
                    val r = hex[0].digitToIntOrNull(16) ?: return null
                    val g = hex[1].digitToIntOrNull(16) ?: return null
                    val b = hex[2].digitToIntOrNull(16) ?: return null
                    Color.rgb(r * 17, g * 17, b * 17)
                }
                4 -> {
                    val r = hex[0].digitToIntOrNull(16) ?: return null
                    val g = hex[1].digitToIntOrNull(16) ?: return null
                    val b = hex[2].digitToIntOrNull(16) ?: return null
                    val a = hex[3].digitToIntOrNull(16) ?: return null
                    Color.argb(a * 17, r * 17, g * 17, b * 17)
                }
                6 -> {
                    val rgb = hex.toIntOrNull(16) ?: return null
                    0xFF000000.toInt() or rgb
                }
                8 -> {
                    // CSS 8-digit hex is #RRGGBBAA
                    val rgba = hex.toLongOrNull(16) ?: return null
                    val rgb = ((rgba ushr 8) and 0xFFFFFFL).toInt()
                    val alpha = (rgba and 0xFFL).toInt()
                    (alpha shl 24) or rgb
                }
                else -> null
            }
        }

        val rgbMatch = RGB_RE.matchEntire(v)
        if (rgbMatch != null) {
            val parts = rgbMatch.groupValues[1].split(',').map { it.trim() }
            if (parts.size in 3..4) {
                val r = parts[0].toIntOrNull()?.coerceIn(0, 255) ?: return null
                val g = parts[1].toIntOrNull()?.coerceIn(0, 255) ?: return null
                val b = parts[2].toIntOrNull()?.coerceIn(0, 255) ?: return null
                val a = if (parts.size == 4) {
                    val rawA = parts[3]
                    if (rawA.endsWith("%")) {
                        val pct = rawA.removeSuffix("%").toFloatOrNull() ?: return null
                        ((pct / 100f) * 255f).roundToInt().coerceIn(0, 255)
                    } else {
                        val af = rawA.toFloatOrNull() ?: return null
                        (if (af <= 1f) (af * 255f).roundToInt() else af.roundToInt()).coerceIn(0, 255)
                    }
                } else {
                    255
                }
                return Color.argb(a, r, g, b)
            }
        }

        return try {
            Color.parseColor(v)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
