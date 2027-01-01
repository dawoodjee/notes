package com.adawoodjee.notes.core.document

enum class LinkCardStyle {
    PLAIN,
    SMALL,
    LARGE,
}

sealed interface NoteSegment {
    val id: String
}

data class TextBlockSegment(
    override val id: String,
    val lines: List<DocLine>,
) : NoteSegment

data class LinkCardSegment(
    override val id: String,
    val url: String,
    val style: LinkCardStyle = LinkCardStyle.SMALL,
) : NoteSegment

data class ImageSegment(
    override val id: String,
    val attachmentId: String,
    val alt: String = "",
) : NoteSegment

data class Mark(
    val tag: String,
    val key: String,
    val open: String,
)

data class DocUnit(
    val ch: String,
    val atom: Boolean = false,
    val marks: List<Mark> = emptyList(),
)

data class DocLine(
    val kind: String,
    val box: String = "",
    val level: Int = 0,
    val checked: Boolean = false,
    val align: String = "",
    val units: List<DocUnit> = emptyList(),
)

data class TitleAndSnippet(
    val title: String,
    val snippet: String,
)

fun isList(line: DocLine): Boolean = line.kind in LIST_TAGS

/** A character to compare by: non-breaking space normalizes to regular space. */
fun plain(u: DocUnit): String = if (u.ch == "\u00a0") " " else u.ch

fun textOf(line: DocLine): String {
    if (line.units.isEmpty()) return ""
    val sb = StringBuilder(line.units.size)
    for (u in line.units) sb.append(plain(u))
    return sb.toString()
}

private fun marksKey(u: DocUnit): String {
    if (u.marks.isEmpty()) return ""
    return u.marks.map { "${it.tag} ${it.key}" }.sorted().joinToString("|")
}

/** Everything about a line that is not its text. */
fun shapeOf(line: DocLine): String {
    val list = isList(line)
    val boxPart = if (list) "" else line.box
    val levelPart = if (list) line.level else 0
    val checkedPart = line.kind == "checkbox" && line.checked
    return "${line.kind} $boxPart $levelPart $checkedPart ${line.align}"
}

fun sameMark(a: Mark, b: Mark): Boolean = a.tag == b.tag && a.key == b.key

fun sameLine(a: DocLine, b: DocLine): Boolean {
    if (shapeOf(a) != shapeOf(b) || a.units.size != b.units.size) return false
    for (i in a.units.indices) {
        val ua = a.units[i]
        val ub = b.units[i]
        if (plain(ua) != plain(ub) || marksKey(ua) != marksKey(ub)) return false
    }
    return true
}

fun sameLines(a: List<DocLine>, b: List<DocLine>): Boolean {
    if (a.size != b.size) return false
    for (i in a.indices) {
        if (!sameLine(a[i], b[i])) return false
    }
    return true
}

/**
 * Immutable segmented document representation for rich notes.
 * Serializes cleanly to and from the shared Expo `<html>...</html>` wire dialect.
 */
data class NoteDocument(
    val segments: List<NoteSegment>,
) {
    fun toHtml(): String {
        val out = StringBuilder("<html>\n")
        for (segment in segments) {
            when (segment) {
                is TextBlockSegment -> out.append(writeLinesBody(segment.lines))
                is LinkCardSegment -> {
                    val escapedHref = escapeAttr(segment.url)
                    val escapedLabel = escapeHtml(segment.url)
                    out.append("<p><a href=\"").append(escapedHref).append("\">")
                        .append(escapedLabel).append("</a></p>\n")
                }
                is ImageSegment -> {
                    val escapedSrc = escapeAttr(segment.attachmentId)
                    val escapedAlt = escapeAttr(segment.alt)
                    out.append("<p><img src=\"").append(escapedSrc)
                        .append("\" alt=\"").append(escapedAlt).append("\"></p>\n")
                }
            }
        }
        out.append("</html>")
        return out.toString()
    }

    companion object {
        private val IMG_TAG_RE: Regex = Regex("^<img\\b((?:\"[^\"]*\"|[^\">])*)>$", RegexOption.IGNORE_CASE)

        fun fromHtml(html: String): NoteDocument {
            val lines = readLines(html)
            if (lines != null) {
                val segments = ArrayList<NoteSegment>()
                val pendingLines = ArrayList<DocLine>()
                var segIndex = 0

                fun flushText() {
                    if (pendingLines.isNotEmpty()) {
                        segments.add(
                            TextBlockSegment(
                                id = "seg-${segIndex++}",
                                lines = pendingLines.toList(),
                            ),
                        )
                        pendingLines.clear()
                    }
                }

                for (line in lines) {
                    val imageSeg = tryParseStandaloneImage(line, "seg-$segIndex")
                    if (imageSeg != null) {
                        flushText()
                        segments.add(imageSeg.copy(id = "seg-${segIndex++}"))
                    } else {
                        pendingLines.add(line)
                    }
                }
                flushText()
                return NoteDocument(segments)
            }

            // Graceful fallback for legacy HTML containing unsupported tags (e.g. <table>)
            val plain = toPlainText(html)
            val fallbackLines = if (plain.isEmpty()) {
                listOf(DocLine(kind = "h1"))
            } else {
                plain.split("\n\n").mapIndexed { index, paragraph ->
                    DocLine(
                        kind = if (index == 0) "h1" else "p",
                        units = codePointsToUnits(paragraph),
                    )
                }
            }
            return NoteDocument(
                segments = listOf(TextBlockSegment(id = "seg-0", lines = fallbackLines)),
            )
        }

        private fun tryParseStandaloneImage(line: DocLine, candidateId: String): ImageSegment? {
            if (line.kind != "p" || line.box.isNotEmpty() || line.align.isNotEmpty()) return null
            if (line.units.size != 1) return null
            val unit = line.units[0]
            if (!unit.atom || unit.marks.isNotEmpty()) return null
            val match = IMG_TAG_RE.matchEntire(unit.ch) ?: return null
            val attrs = readHtmlTagAttrs(match.groupValues[1]) ?: return null
            if (!attrs.keys.all { it == "src" || it == "alt" }) return null
            val src = attrs["src"]?.takeIf { it.isNotEmpty() } ?: return null
            val alt = attrs["alt"] ?: ""
            return ImageSegment(id = candidateId, attachmentId = src, alt = alt)
        }

        private fun codePointsToUnits(text: String): List<DocUnit> =
            splitCodePoints(text).map { DocUnit(ch = it) }
    }
}
