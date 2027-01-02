package com.adawoodjee.notes.core.document

private const val ENRICHED_PREFIX: String = "<html>"
private const val ENRICHED_SUFFIX: String = "</html>"
private const val EMPTY_ENRICHED_NOTE: String = "<html>\n<h1></h1>\n</html>"
private const val MAX_LIST_LEVEL: Int = 8

private val BLOCK_TAGS: List<String> = listOf(
    "h1", "h2", "h3", "h4", "h5", "h6",
    "p", "ul", "ol", "li", "blockquote", "pre",
)

private val BLOCK_NEWLINE_REGEXES: List<Pair<Regex, String>> = BLOCK_TAGS.map { tag ->
    Regex("(</$tag>)(<)") to "$1\n$2"
}

/** Written outermost first, always in this order. */
internal val MARK_ORDER: List<String> = listOf("a", "span", "b", "i", "u", "s", "code")

internal val LIST_TAGS: Map<String, String> = mapOf(
    "ul" to "ul",
    "ol" to "ol",
    "dash" to "ul data-type=\"dash\"",
    "checkbox" to "ul data-type=\"checkbox\"",
)

private val NAMED_ENTITIES: Map<String, String> = mapOf(
    "amp" to "&",
    "lt" to "<",
    "gt" to ">",
    "quot" to "\"",
    "apos" to "'",
    "nbsp" to "\u00a0",
)

private val MARKUP_CODES: Set<Int> = setOf(0x22, 0x26, 0x27, 0x3c, 0x3e)

private val VOID_TAGS: Set<String> = setOf(
    "br", "hr", "img", "input", "meta", "wbr", "source", "col",
)

private val ABBREVIATIONS: Set<String> = setOf(
    "mr", "mrs", "ms", "dr", "prof", "sr", "jr", "st",
    "eg", "ie", "etc", "vs", "approx", "no", "fig", "al",
)

private val ENTITY_RE: Regex = Regex("&(#x[0-9a-f]+|#[0-9]+|[a-z][a-z0-9]*);", RegexOption.IGNORE_CASE)
private val DECIMAL_ENTITY_RE: Regex = Regex("&#(\\d+);")
private val HEX_ENTITY_RE: Regex = Regex("&#x([0-9a-f]+);", RegexOption.IGNORE_CASE)
private val WELL_FORMED_TAG_RE: Regex = Regex("<(/?)([a-zA-Z][a-zA-Z0-9]*)\\b[^>]*?(/?)>")
private val READ_LINES_TAG_RE: Regex = Regex("<(/?)([a-zA-Z][a-zA-Z0-9]*)((?:\"[^\"]*\"|[^\">])*)>")
private val ATTR_TOKEN_RE: Regex = Regex("([^\\s=/>\"]+)(?:=\"([^\"]*)\")?")
private val ATTR_LEFTOVER_RE: Regex = Regex("^[\\s/]*$")
private val STYLE_COLON_RE: Regex = Regex("\\s*:\\s*")
private val ALIGN_STYLE_RE: Regex = Regex("^text-align:([a-z]+)$")
private val HEADING_TAG_RE: Regex = Regex("^h[1-6]$")
private val CRLF_RE: Regex = Regex("[\\r\\n]+")
private val LEADING_INT_RE: Regex = Regex("^[+-]?\\d+")
private val STRIP_OPEN_HTML_RE: Regex = Regex("^<html>\\s*")
private val STRIP_CLOSE_HTML_RE: Regex = Regex("\\s*</html>$")

private val NBSP_ENTITY_RE: Regex = Regex("&nbsp;", RegexOption.IGNORE_CASE)
private val BR_TAG_RE: Regex = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private val CLOSE_P_RE: Regex = Regex("</p>", RegexOption.IGNORE_CASE)
private val CLOSE_DIV_RE: Regex = Regex("</div>", RegexOption.IGNORE_CASE)
private val CLOSE_HEADING_RE: Regex = Regex("</h[1-6]>", RegexOption.IGNORE_CASE)
private val CLOSE_LI_RE: Regex = Regex("</li>", RegexOption.IGNORE_CASE)
private val OPEN_LIST_RE: Regex = Regex("<(ul|ol)(?=[\\s>])", RegexOption.IGNORE_CASE)
private val ANY_TAG_RE: Regex = Regex("<[^>]+>")

private val SENTENCE_TERMINATOR_RE: Regex = Regex("[.?!]+\\s+")
private val WORD_SPLIT_RE: Regex = Regex("[\\s(]+")
private val IMG_RE: Regex = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE)
private val IMG_ALT_RE: Regex = Regex("\\salt=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
// Without words, but nothing to throw away. As in types/note.ts.
private val CONTENT_TAG_RE: Regex = Regex("<(?:hr\\s*/?|img\\b[^>]*)>", RegexOption.IGNORE_CASE)
private val SINGLE_UPPER_RE: Regex = Regex("^[A-Z]$")
private val NON_ALPHA_RE: Regex = Regex("[^A-Za-z]")

// Same narrow repair as htmlMigrate.ts. A possessive repeat keeps long
// runs of paragraphs off the JVM regex backtracking stack.
private val CROSSED_LIST = Regex(
    """^(<(blockquote|codeblock)>\n(?:<p(?: style="[^"\n]*")?>[^\n]*</p>\n|<br>\n)++)(<(?:(?:ol|ul)(?: data-indent="\d+")?|ul (?:data-indent="\d+" data-type="(?:dash|checkbox)"|data-type="(?:dash|checkbox)"(?: data-indent="\d+")?))(?: style="text-align: [a-z]+")?>)\n(</\2>)(?=\n<li(?: |>))""",
    RegexOption.MULTILINE,
)

object HtmlCodec {
    fun isEnrichedHtml(body: String): Boolean =
        body.trimStart().startsWith(ENRICHED_PREFIX)

    fun toEnrichedHtml(body: String): String {
        val repaired = if ("</blockquote>" in body || "</codeblock>" in body)
            CROSSED_LIST.replace(body, "$1$4\n$3") else body
        if (isEnrichedHtml(repaired)) return repaired
        val trimmed = repaired.trim()
        if (trimmed.isEmpty()) return EMPTY_ENRICHED_NOTE

        var html = trimmed
            .replace("<strong>", "<b>")
            .replace("</strong>", "</b>")
            .replace("<em>", "<i>")
            .replace("</em>", "</i>")

        for ((regex, replacement) in BLOCK_NEWLINE_REGEXES) {
            html = html.replace(regex, replacement)
        }
        return "<html>\n$html\n</html>"
    }

    fun stripEnrichedWrapper(body: String): String {
        if (!isEnrichedHtml(body)) return body
        return body
            .trim()
            .replace(STRIP_OPEN_HTML_RE, "")
            .replace(STRIP_CLOSE_HTML_RE, "")
    }

    fun decodeEntities(text: String): String {
        if ('&' !in text) return text
        return ENTITY_RE.replace(text) { match ->
            val body = match.groupValues[1]
            if (body.startsWith('#')) {
                val code = if (body.length > 2 && (body[1] == 'x' || body[1] == 'X')) {
                    body.substring(2).toIntOrNull(16)
                } else {
                    body.substring(1).toIntOrNull(10)
                }
                if (code != null && code in 1..0x10ffff) {
                    String(Character.toChars(code))
                } else {
                    match.value
                }
            } else {
                NAMED_ENTITIES[body.lowercase()] ?: match.value
            }
        }
    }

    fun escapeHtml(text: String): String {
        if ('&' !in text && '<' !in text && '>' !in text) return text
        val sb = StringBuilder(text.length + 8)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun escapeAttr(text: String): String = escapeHtml(text).replace("\"", "&quot;")

    fun canonicalHtml(html: String): String {
        fun fromCode(match: String, code: Int?): String =
            if (code != null && code in 1..0x10ffff && code !in MARKUP_CODES) {
                String(Character.toChars(code))
            } else {
                match
            }

        return html
            .let { s ->
                DECIMAL_ENTITY_RE.replace(s) { m -> fromCode(m.value, m.groupValues[1].toIntOrNull(10)) }
            }
            .let { s ->
                HEX_ENTITY_RE.replace(s) { m -> fromCode(m.value, m.groupValues[1].toIntOrNull(16)) }
            }
            .replace("&nbsp;", "\u00a0")
    }

    fun isWellFormedHtml(html: String): Boolean {
        val trimmed = html.trim()
        if (!trimmed.startsWith(ENRICHED_PREFIX) || !trimmed.endsWith(ENRICHED_SUFFIX)) return false

        val stack = ArrayList<String>()
        var lastIndex = 0
        for (match in WELL_FORMED_TAG_RE.findAll(trimmed)) {
            val closing = match.groupValues[1].isNotEmpty()
            val name = match.groupValues[2].lowercase()
            val selfClosing = match.groupValues[3].isNotEmpty()
            lastIndex = match.range.last + 1

            if (name in VOID_TAGS || selfClosing) continue
            if (closing) {
                val top = stack.removeLastOrNull()
                if (top != name) return false
                if (stack.isEmpty() && lastIndex != trimmed.length) return false
            } else {
                if (stack.isEmpty() && name != "html") return false
                if (stack.isEmpty() && match.range.first != 0) return false
                stack.add(name)
            }
        }
        return stack.isEmpty() && lastIndex == trimmed.length
    }

    fun readLines(body: String): List<DocLine>? {
        val html = toEnrichedHtml(body).trim()
        if (!html.startsWith(ENRICHED_PREFIX) || !html.endsWith(ENRICHED_SUFFIX)) return null
        val end = html.length - ENRICHED_SUFFIX.length

        val lines = ArrayList<MutableLine>()
        val lists = ArrayList<OpenList>()
        var box = ""
        var line: MutableLine? = null
        var closer = ""
        var marks: List<Mark> = emptyList()
        var openItems = 0

        fun start(kind: String, level: Int, checked: Boolean, align: String) {
            val next = MutableLine(kind = kind, box = box, level = level, checked = checked, align = align)
            line = next
            lines.add(next)
        }

        fun endLine(): Boolean {
            if (marks.isNotEmpty()) return false
            line = null
            return true
        }

        // Reuse one matcher: Android's ICU matcher binds the whole input on
        // construction. Rebinding for each tag is quadratic on long documents.
        val m = READ_LINES_TAG_RE.toPattern().matcher(html).region(ENRICHED_PREFIX.length, html.length)
        var pos = ENRICHED_PREFIX.length
        while (pos < end) {
            if (!m.find()) return null
            val text = html.substring(pos, m.start())
            val activeLine = line
            if (activeLine != null) {
                val cleaned = decodeEntities(text.replace(CRLF_RE, ""))
                for (ch in splitCodePoints(cleaned)) {
                    activeLine.units.add(DocUnit(ch = ch, atom = false, marks = marks))
                }
            } else if (text.trim().isNotEmpty()) {
                return null
            }

            pos = m.end()
            if (m.start() >= end) break

            val closing = m.group(1) == "/"
            val tag = m.group(2)!!.lowercase()
            val attrs = readHtmlTagAttrs(m.group(3)!!) ?: return null

            when {
                tag == "hr" && !closing -> {
                    val standalone = line == null
                    if (standalone) start("p", 0, false, "")
                    line!!.units.add(DocUnit(ch = "<hr>", atom = true, marks = emptyList()))
                    if (standalone) line = null
                }
                tag == "br" && !closing -> {
                    val current = line
                    if (current != null) {
                        current.units.add(DocUnit(ch = "<br>", atom = true, marks = marks))
                    } else if (lists.isNotEmpty()) {
                        return null
                    } else {
                        start("p", 0, false, "")
                        line = null
                    }
                }
                tag == "img" && !closing -> {
                    val current = line ?: return null
                    current.units.add(DocUnit(ch = m.group(), atom = true, marks = marks))
                }
                tag == "p" || HEADING_TAG_RE.matches(tag) -> {
                    if (closing) {
                        if (line == null || closer != tag || !endLine()) return null
                    } else {
                        val align = readAlign(attrs)
                        if (
                            line != null ||
                            lists.isNotEmpty() ||
                            align == null ||
                            !only(attrs, "style") ||
                            (box.isNotEmpty() && tag != "p")
                        ) {
                            return null
                        }
                        start(tag, 0, false, align)
                        closer = tag
                    }
                }
                tag == "blockquote" || tag == "codeblock" -> {
                    if (closing) {
                        if (box != tag || line != null) return null
                        box = ""
                    } else {
                        if (box.isNotEmpty() || line != null || lists.isNotEmpty() || attrs.isNotEmpty()) {
                            return null
                        }
                        box = tag
                    }
                }
                tag == "ul" || tag == "ol" -> {
                    if (closing) {
                        val list = lists.removeLastOrNull() ?: return null
                        if (line != null || (list.kind == "ol") != (tag == "ol") || openItems != lists.size) {
                            return null
                        }
                    } else {
                        if (box.isNotEmpty()) return null
                        val current = line
                        if (current != null) {
                            val units = current.units
                            if (closer != "li" || !endLine()) return null
                            while (
                                units.isNotEmpty() &&
                                !units.last().atom &&
                                (units.last().ch == " " || units.last().ch == "\t")
                            ) {
                                units.removeAt(units.lastIndex)
                            }
                        }
                        if (openItems != lists.size) return null
                        val align = readAlign(attrs)
                        val type = attrs["data-type"]
                        val kind = type ?: tag
                        if (
                            align == null ||
                            !only(attrs, "style", "data-type", "data-indent") ||
                            kind !in LIST_TAGS
                        ) {
                            return null
                        }
                        if (type != null && tag != "ul") return null
                        val skip = parseJsInt(attrs["data-indent"]).coerceAtLeast(0)
                        val above = lists.lastOrNull()
                        val baseLevel = if (above != null) above.level + 1 else 0
                        lists.add(
                            OpenList(
                                kind = kind,
                                align = align,
                                level = minOf(baseLevel + skip, MAX_LIST_LEVEL),
                            ),
                        )
                    }
                }
                tag == "li" -> {
                    val list = lists.lastOrNull() ?: return null
                    if (closing) {
                        if (openItems != lists.size || (line != null && !endLine())) return null
                        openItems--
                    } else {
                        if (line != null || openItems != lists.size - 1 || !only(attrs, "checked")) {
                            return null
                        }
                        openItems++
                        start(list.kind, list.level, "checked" in attrs, list.align)
                        closer = "li"
                    }
                }
                tag in MARK_ORDER -> {
                    if (line == null) return null
                    if (closing) {
                        if (marks.lastOrNull()?.tag != tag) return null
                        marks = marks.dropLast(1)
                    } else {
                        val key = attrs.entries
                            .map { (k, v) -> "$k=${if (k == "style") styleKey(v) else v}" }
                            .sorted()
                            .joinToString(" ")
                        if (marks.any { it.tag == tag }) return null
                        marks = marks + Mark(tag = tag, key = key, open = m.group())
                    }
                }
                else -> return null
            }
        }

        if (line != null || lists.isNotEmpty() || box.isNotEmpty() || marks.isNotEmpty()) {
            return null
        }
        return lines.map { it.toDocLine() }
    }

    fun writeLines(lines: List<DocLine>): String = wrapBody(writeBody(lines))

    /** Serialize a complete run, including all of its list and box delimiters. */
    fun writeBody(lines: List<DocLine>): String = writeLinesBody(lines)

    fun wrapBody(body: String): String = "$ENRICHED_PREFIX\n$body$ENRICHED_SUFFIX"

    fun isBlankNote(body: String): Boolean =
        !CONTENT_TAG_RE.containsMatchIn(body) && toVisibleLines(body).isEmpty()

    fun toPlainText(body: String): String =
        decodeEntities(toVisibleLines(body).joinToString("\n\n"))

    fun parseTitleAndSnippet(body: String, titleLimit: Int = 120): TitleAndSnippet {
        val paragraphs = toVisibleLines(body)
            .map { decodeEntities(it).trim() }
            .filter { it.isNotEmpty() }

        if (paragraphs.isEmpty()) {
            return TitleAndSnippet(title = "New Note", snippet = "No additional text")
        }

        val firstLine = paragraphs[0]
        val title = if (firstLine.length > titleLimit) {
            firstLine.substring(0, titleLimit) + "..."
        } else {
            firstLine
        }

        var preview = ""
        if (paragraphs.size > 1) {
            preview = paragraphs[1]
        } else {
            val sentenceEnd = findSentenceEnd(firstLine)
            val commaIndex = firstLine.indexOf(',')

            if (sentenceEnd != -1) {
                preview = firstLine.substring(sentenceEnd).trim()
            }
            if (preview.isEmpty() && commaIndex != -1 && commaIndex < firstLine.length - 1) {
                preview = firstLine.substring(commaIndex + 1).trim()
            }
            if (preview.isEmpty() && firstLine.length > titleLimit) {
                preview = firstLine.substring(titleLimit).trim()
            }
        }

        preview = preview.trim()
        return TitleAndSnippet(
            title = title,
            snippet = preview.ifEmpty { "No additional text" },
        )
    }
}

internal data class OpenList(
    val kind: String,
    val level: Int,
    val align: String,
)

private class MutableLine(
    val kind: String,
    val box: String,
    val level: Int,
    val checked: Boolean,
    val align: String,
    val units: MutableList<DocUnit> = ArrayList(),
) {
    fun toDocLine(): DocLine = DocLine(
        kind = kind,
        box = box,
        level = level,
        checked = checked,
        align = align,
        units = units.toList(),
    )
}

internal fun readHtmlTagAttrs(source: String): Map<String, String>? {
    if (source.isEmpty()) return emptyMap()
    val attrs = LinkedHashMap<String, String>()
    val rest = ATTR_TOKEN_RE.replace(source) { match ->
        val name = match.groupValues[1].lowercase()
        val rawValue = match.groups[2]?.value ?: ""
        attrs[name] = HtmlCodec.decodeEntities(rawValue)
        ""
    }
    return if (ATTR_LEFTOVER_RE.matches(rest)) attrs else null
}

private fun only(attrs: Map<String, String>, vararg names: String): Boolean =
    attrs.keys.all { it in names }

private fun styleKey(style: String): String =
    style.split(';')
        .map { it.replaceFirst(STYLE_COLON_RE, ":").trim().lowercase() }
        .filter { it.isNotEmpty() }
        .sorted()
        .joinToString(";")

private fun readAlign(attrs: Map<String, String>): String? {
    val style = attrs["style"]
    if (style.isNullOrEmpty()) return ""
    return ALIGN_STYLE_RE.matchEntire(styleKey(style))?.groupValues?.get(1)
}

private fun parseJsInt(raw: String?): Int {
    if (raw.isNullOrBlank()) return 0
    val token = LEADING_INT_RE.find(raw.trim())?.value ?: return 0
    return token.toIntOrNull() ?: 0
}

internal fun splitCodePoints(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val out = ArrayList<String>(text.length)
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val count = Character.charCount(cp)
        out.add(text.substring(i, i + count))
        i += count
    }
    return out
}

internal fun writeLinesBody(lines: List<DocLine>): String {
    val out = StringBuilder()
    var box = ""
    val open = ArrayList<OpenList>()

    fun closeList() {
        val closed = open.removeAt(open.lastIndex)
        out.append("</li>\n</").append(if (closed.kind == "ol") "ol" else "ul").append(">\n")
    }

    for (line in lines) {
        val list = isList(line)
        val style = if (line.align.isNotEmpty()) " style=\"text-align: ${line.align}\"" else ""
        while (
            open.isNotEmpty() &&
            (!list ||
                open.last().level > line.level ||
                (open.last().level == line.level &&
                    (open.last().kind != line.kind || open.last().align != line.align)))
        ) {
            closeList()
        }

        val inBox = if (list) "" else line.box
        if (inBox != box) {
            if (box.isNotEmpty()) out.append("</").append(box).append(">\n")
            if (inBox.isNotEmpty()) out.append('<').append(inBox).append(">\n")
            box = inBox
        }

        val text = writeUnits(line.units)
        if (!list) {
            val tag = if (box.isNotEmpty()) "p" else line.kind
            if (text == "<hr>" && tag == "p" && box.isEmpty()) {
                out.append("<hr>\n")
            } else if (text.isNotEmpty() || tag != "p" || style.isNotEmpty()) {
                out.append('<').append(tag).append(style).append('>')
                    .append(text)
                    .append("</").append(tag).append(">\n")
            } else {
                out.append("<br>\n")
            }
            continue
        }

        if (open.lastOrNull()?.level == line.level) {
            out.append("</li>\n")
        } else {
            val baseLevel = if (open.isNotEmpty()) open.last().level + 1 else 0
            val skip = (line.level - baseLevel).coerceAtLeast(0)
            val tagSpec = LIST_TAGS.getValue(line.kind)
            out.append('<').append(tagSpec.substring(0, 2))
            if (skip != 0) out.append(" data-indent=\"").append(skip).append('"')
            out.append(tagSpec.substring(2)).append(style).append(">\n")
            open.add(OpenList(kind = line.kind, level = line.level, align = line.align))
        }
        out.append("<li")
        if (line.kind == "checkbox" && line.checked) out.append(" checked")
        out.append('>').append(text)
    }

    while (open.isNotEmpty()) closeList()
    if (box.isNotEmpty()) out.append("</").append(box).append(">\n")
    return out.toString()
}

private fun writeUnits(units: List<DocUnit>): String {
    if (units.isEmpty()) return ""
    val out = StringBuilder(units.size * 2)
    var open: List<Mark> = emptyList()

    fun transitionTo(next: List<Mark>) {
        var same = 0
        // Distinct anchors can end up with identical fields after a merge.
        while (same < open.size && same < next.size && sameMark(open[same], next[same])) {
            if (open[same].tag == "a" && open[same] !== next[same]) break
            same++
        }
        for (i in open.lastIndex downTo same) {
            out.append("</").append(open[i].tag).append('>')
        }
        for (i in same until next.size) {
            out.append(next[i].open)
        }
        open = next
    }

    for (u in units) {
        val sortedMarks = if (u.marks.size <= 1) {
            u.marks
        } else {
            u.marks.sortedBy { MARK_ORDER.indexOf(it.tag) }
        }
        transitionTo(sortedMarks)
        if (u.atom) out.append(u.ch) else out.append(HtmlCodec.escapeHtml(u.ch))
    }
    transitionTo(emptyList())
    return out.toString()
}

private fun toVisibleLines(body: String): List<String> =
    body
        .replace(IMG_RE) { tag -> IMG_ALT_RE.find(tag.value)?.groupValues?.get(1)?.trim()?.ifEmpty { null } ?: "Image" }
        .replace(NBSP_ENTITY_RE, " ")
        .replace(BR_TAG_RE, "\n")
        .replace(CLOSE_P_RE, "\n")
        .replace(CLOSE_DIV_RE, "\n")
        .replace(CLOSE_HEADING_RE, "\n")
        .replace(CLOSE_LI_RE, "\n")
        .replace(OPEN_LIST_RE, "\n<$1")
        .replace(ANY_TAG_RE, "")
        .trim()
        .split('\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

private fun findSentenceEnd(line: String): Int {
    for (match in SENTENCE_TERMINATOR_RE.findAll(line)) {
        val end = match.range.last + 1
        if (end >= line.length) return -1

        val word = line.substring(0, match.range.first)
            .split(WORD_SPLIT_RE)
            .lastOrNull() ?: ""

        if (SINGLE_UPPER_RE.matches(word)) continue
        if (word.replace(NON_ALPHA_RE, "").lowercase() in ABBREVIATIONS) continue

        return end
    }
    return -1
}

fun isEnrichedHtml(body: String): Boolean = HtmlCodec.isEnrichedHtml(body)

fun toEnrichedHtml(body: String): String = HtmlCodec.toEnrichedHtml(body)

fun stripEnrichedWrapper(body: String): String = HtmlCodec.stripEnrichedWrapper(body)

fun decodeEntities(text: String): String = HtmlCodec.decodeEntities(text)

fun escapeHtml(text: String): String = HtmlCodec.escapeHtml(text)

fun escapeAttr(text: String): String = HtmlCodec.escapeAttr(text)

fun canonicalHtml(html: String): String = HtmlCodec.canonicalHtml(html)

fun isWellFormedHtml(html: String): Boolean = HtmlCodec.isWellFormedHtml(html)

fun readLines(body: String): List<DocLine>? = HtmlCodec.readLines(body)

fun writeLines(lines: List<DocLine>): String = HtmlCodec.writeLines(lines)

fun isBlankNote(body: String): Boolean = HtmlCodec.isBlankNote(body)

fun toPlainText(body: String): String = HtmlCodec.toPlainText(body)

fun parseTitleAndSnippet(body: String, titleLimit: Int = 120): TitleAndSnippet =
    HtmlCodec.parseTitleAndSnippet(body, titleLimit)
