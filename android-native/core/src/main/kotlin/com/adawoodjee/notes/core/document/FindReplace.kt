package com.adawoodjee.notes.core.document

data class FindMatch(
    val start: Int,
    val end: Int,
)

data class ReplaceResult(
    val html: String,
    val count: Int,
)

private val TEXT_NODE_ENTITY_RE: Regex =
    Regex("&(#x[0-9a-f]+|#[0-9]+|[a-z][a-z0-9]*);", RegexOption.IGNORE_CASE)

object FindReplace {
    /**
     * Finds all non-overlapping occurrences of [query] in [text], left-to-right.
     * Returns [emptyList] when [query] is empty.
     */
    fun findMatches(
        text: String,
        query: String,
        caseSensitive: Boolean = false,
    ): List<FindMatch> {
        if (query.isEmpty() || text.isEmpty() || query.length > text.length) {
            return emptyList()
        }
        val ignoreCase = !caseSensitive
        val matches = ArrayList<FindMatch>()
        var fromIndex = 0
        while (fromIndex <= text.length - query.length) {
            val at = text.indexOf(query, startIndex = fromIndex, ignoreCase = ignoreCase)
            if (at < 0) break
            val end = at + query.length
            matches.add(FindMatch(start = at, end = end))
            fromIndex = end
        }
        return matches
    }

    /**
     * Steps to the next or previous match index, wrapping cleanly at both ends.
     *
     * - `total == 0 -> -1`
     * - `current < 0 -> if (direction >= 0) 0 else total - 1`
     */
    fun stepMatch(
        current: Int,
        total: Int,
        direction: Int,
    ): Int {
        if (total <= 0) return -1
        if (current < 0) return if (direction >= 0) 0 else total - 1
        val clamped = current.coerceIn(0, total - 1)
        val delta = when {
            direction > 0 -> 1
            direction < 0 -> -1
            else -> 0
        }
        return (clamped + delta + total) % total
    }

    /**
     * Replaces occurrences of [query] inside HTML text nodes ONLY, never modifying tags
     * (`<...>`, including unterminated `<...` tails), and escaping `&`, `<`, `>` in [replacement]
     * so replacing with text like `a < b` cannot corrupt markup.
     *
     * @param occurrence 0-based match index across text nodes, or `null` to replace all matches.
     */
    fun replaceInHtml(
        html: String,
        query: String,
        replacement: String,
        occurrence: Int?,
        caseSensitive: Boolean = false,
    ): ReplaceResult {
        if (query.isEmpty() || html.isEmpty() || (occurrence != null && occurrence < 0)) {
            return ReplaceResult(html = html, count = 0)
        }

        val escapedReplacement = HtmlCodec.escapeHtml(replacement)
        val out = StringBuilder(html.length + 16)
        var seen = 0
        var replacedCount = 0
        var cursor = 0

        while (cursor < html.length) {
            val openTag = html.indexOf('<', cursor)
            if (openTag == -1) {
                val textPart = html.substring(cursor)
                val step = replaceInTextNode(
                    rawText = textPart,
                    query = query,
                    escapedReplacement = escapedReplacement,
                    occurrence = occurrence,
                    caseSensitive = caseSensitive,
                    seenBefore = seen,
                    out = out,
                )
                seen = step.seenAfter
                replacedCount += step.replacedCount
                break
            }

            if (openTag > cursor) {
                val textPart = html.substring(cursor, openTag)
                val step = replaceInTextNode(
                    rawText = textPart,
                    query = query,
                    escapedReplacement = escapedReplacement,
                    occurrence = occurrence,
                    caseSensitive = caseSensitive,
                    seenBefore = seen,
                    out = out,
                )
                seen = step.seenAfter
                replacedCount += step.replacedCount
            }

            val closeTag = html.indexOf('>', openTag)
            if (closeTag == -1) {
                // Unterminated `<...` tail: treat as tag so markup is never modified.
                out.append(html, openTag, html.length)
                break
            }

            out.append(html, openTag, closeTag + 1)
            cursor = closeTag + 1
        }

        return if (replacedCount == 0) {
            ReplaceResult(html = html, count = 0)
        } else {
            ReplaceResult(html = out.toString(), count = replacedCount)
        }
    }

    private data class TextNodeStep(
        val seenAfter: Int,
        val replacedCount: Int,
    )

    private fun replaceInTextNode(
        rawText: String,
        query: String,
        escapedReplacement: String,
        occurrence: Int?,
        caseSensitive: Boolean,
        seenBefore: Int,
        out: StringBuilder,
    ): TextNodeStep {
        if ('&' !in rawText) {
            val matches = findMatches(rawText, query, caseSensitive)
            if (matches.isEmpty()) {
                out.append(rawText)
                return TextNodeStep(seenAfter = seenBefore, replacedCount = 0)
            }
            var seen = seenBefore
            var replaced = 0
            var pos = 0
            for (match in matches) {
                val index = seen++
                val wanted = occurrence == null || occurrence == index
                out.append(rawText, pos, match.start)
                if (wanted) {
                    out.append(escapedReplacement)
                    replaced++
                } else {
                    out.append(rawText, match.start, match.end)
                }
                pos = match.end
            }
            out.append(rawText, pos, rawText.length)
            return TextNodeStep(seenAfter = seen, replacedCount = replaced)
        }

        // Entity-aware text node mapping: decode entities for matching while preserving
        // exact raw slice boundaries so untouched entities remain verbatim.
        val decodedSb = StringBuilder(rawText.length)
        val rawStarts = IntArray(rawText.length)
        val rawEnds = IntArray(rawText.length)
        var decodedLen = 0
        var rawPos = 0

        for (entityMatch in TEXT_NODE_ENTITY_RE.findAll(rawText)) {
            val eStart = entityMatch.range.first
            val eEnd = entityMatch.range.last + 1
            while (rawPos < eStart) {
                decodedSb.append(rawText[rawPos])
                rawStarts[decodedLen] = rawPos
                rawEnds[decodedLen] = rawPos + 1
                decodedLen++
                rawPos++
            }

            val decodedEntity = HtmlCodec.decodeEntities(entityMatch.value)
            if (decodedEntity == entityMatch.value) {
                while (rawPos < eEnd) {
                    decodedSb.append(rawText[rawPos])
                    rawStarts[decodedLen] = rawPos
                    rawEnds[decodedLen] = rawPos + 1
                    decodedLen++
                    rawPos++
                }
            } else {
                for (ch in decodedEntity) {
                    decodedSb.append(ch)
                    rawStarts[decodedLen] = eStart
                    rawEnds[decodedLen] = eEnd
                    decodedLen++
                }
                rawPos = eEnd
            }
        }
        while (rawPos < rawText.length) {
            decodedSb.append(rawText[rawPos])
            rawStarts[decodedLen] = rawPos
            rawEnds[decodedLen] = rawPos + 1
            decodedLen++
            rawPos++
        }

        val decodedText = decodedSb.toString()
        val matches = findMatches(decodedText, query, caseSensitive)
        if (matches.isEmpty()) {
            out.append(rawText)
            return TextNodeStep(seenAfter = seenBefore, replacedCount = 0)
        }

        var seen = seenBefore
        var replaced = 0
        var rawCursor = 0
        for (match in matches) {
            val index = seen++
            val wanted = occurrence == null || occurrence == index
            val matchRawStart = rawStarts[match.start]
            val matchRawEnd = rawEnds[match.end - 1]
            if (matchRawStart < rawCursor) continue
            out.append(rawText, rawCursor, matchRawStart)
            if (wanted) {
                out.append(escapedReplacement)
                replaced++
            } else {
                out.append(rawText, matchRawStart, matchRawEnd)
            }
            rawCursor = matchRawEnd
        }
        out.append(rawText, rawCursor, rawText.length)
        return TextNodeStep(seenAfter = seen, replacedCount = replaced)
    }
}
