package com.adawoodjee.notes.core.dataio

import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.images.NoteImage
import com.adawoodjee.notes.core.images.imageTag

data class MarkdownResult(
    val markdown: String,
    val unmappedTags: List<String>,
)

data class HtmlImportResult(
    val html: String,
    val degraded: List<String>,
)

/**
 * Forgiving HTML <-> Markdown converter with escaping, nested lists (bullet, dashed, ordered,
 * checklist), blockquotes, codeblocks, inline `<u>`, and strict allowlist sanitization on import.
 *
 * Parity with `lib/dataio/htmlTree.ts`, `lib/dataio/htmlToMarkdown.ts`, and `lib/dataio/markdownToHtml.ts`.
 */
object MarkdownCodec {
    private val VOID_TAGS: Set<String> = setOf(
        "br", "img", "input", "hr", "meta", "link", "wbr", "col", "source",
    )

    private val TRANSPARENT_TAGS: Set<String> = setOf(
        "html", "body", "div", "span", "section", "article", "main", "label",
    )

    private val EXPORT_INLINE_TAGS: Set<String> = setOf(
        "b", "strong", "i", "em", "u", "ins", "s", "strike", "del", "code", "a", "img", "span",
    )

    private val IMPORT_INLINE_TAGS: Set<String> = setOf(
        "b", "strong", "i", "em", "u", "ins", "s", "del", "strike", "code", "a", PICTURE, "img", "br", "span",
    )

    private val SAFE_HREF_SCHEMES: Set<String> = setOf("http", "https", "mailto", "tel")

    private const val ASCII_PUNCTUATION: String = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

    private val TAG_OPEN_OR_CLOSE_RE: Regex = Regex("^<(/?)([a-zA-Z][a-zA-Z0-9-]*)([^>]*)>")
    private val ATTR_PARSE_RE: Regex =
        Regex("""([^\s=/>]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+)))?""")
    private val HEADING_TAG_RE: Regex = Regex("^h([1-6])$")
    private val ENTITY_AT_START_RE: Regex =
        Regex("^&(#x[0-9a-f]+|#[0-9]+|[a-z][a-z0-9]*);", RegexOption.IGNORE_CASE)
    private val SOURCE_NEWLINE_RE: Regex = Regex("\\s*\\n\\s*")
    private val BACKTICK_RUN_RE: Regex = Regex("`+")
    private val LINK_UNSAFE_CHARS_RE: Regex = Regex("[\\s()<>]")
    private val LEADING_SPACES_RE: Regex = Regex("^ +")
    private val LINE_START_HEADING_RE: Regex = Regex("^#{1,6}(\\s|$)")
    private val LINE_START_BULLET_RE: Regex = Regex("^[-+](\\s|$)")
    private val LINE_START_HR_RE: Regex = Regex("^([-*_])(\\s*\\1){2,}\\s*$")
    private val LINE_START_ORDERED_RE: Regex = Regex("^(\\d{1,9})([.)])(\\s|$)")
    private val LINE_START_SETEXT_EQ_RE: Regex = Regex("^=+\\s*$")
    private val SCHEME_PROBE_RE: Regex = Regex("^([a-z][a-z0-9+.-]*):")
    private val CONTROL_AND_SPACE_RE: Regex = Regex("[\\u0000- ]")
    private val STRIP_ANY_TAG_RE: Regex = Regex("<[^>]+>")

    // Markdown block regexes
    private val MD_FENCE_OPEN_RE: Regex = Regex("^ {0,3}(`{3,}|~{3,})([^`]*)$")
    private val MD_ATX_HEADING_RE: Regex = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?(?:[ \\t]+#+[ \\t]*)?$")
    private val MD_HR_RE: Regex = Regex("^ {0,3}([-*_])(?:[ \\t]*\\1){2,}[ \\t]*$")
    private val MD_SETEXT_UNDERLINE_RE: Regex = Regex("^ {0,3}(=+|-+)[ \\t]*$")
    private val MD_BLOCKQUOTE_RE: Regex = Regex("^ {0,3}> ?(.*)$")
    private val MD_LIST_ITEM_RE: Regex = Regex("^( *)([*+-]|\\d{1,9}[.)])(?:([ \\t]+)(.*)|())$")
    private val MD_TASK_BOX_RE: Regex = Regex("^\\[([ xX])\\](?:[ \\t]+(.*)|())$")
    private val MD_TABLE_DELIM_RE: Regex =
        Regex("^\\s*\\|?\\s*:?-+:\\s*(\\|\\s*:?-+:\\s*)*\\|?\\s*$|^\\s*\\|?\\s*:?-+\\s*(\\|\\s*:?-+:?\\s*)+\\|?\\s*$|^\\s*\\|\\s*:?-+:?\\s*\\|\\s*$")
    private val MD_AUTOLINK_RE: Regex = Regex("^<((?:https?|mailto|tel):[^>\\s]+)>", RegexOption.IGNORE_CASE)
    private val MD_RAW_HTML_TAG_RE: Regex =
        Regex("^<(?:!--[\\s\\S]*?-->|/?[a-zA-Z][a-zA-Z0-9-]*(?:\\s+(?:\"[^\"]*\"|'[^']*'|[^'\">])*)?/?)>")

    /** @param imagePath where the archive keeps an image, or null to leave its address as it is */
    fun htmlToMarkdown(bodyHtml: String, imagePath: (src: String) -> String? = { null }): MarkdownResult {
        val unmapped = LinkedHashSet<String>()
        val nodes = eachImage(parseHtml(bodyHtml)) { img ->
            imagePath(img.attrs["src"].orEmpty())?.let { img.copy(attrs = img.attrs + ("src" to it)) } ?: img
        }
        val blocks = renderBlocks(nodes, unmapped)
        val joined = blocks.joinToString("\n\n").trim()
        return MarkdownResult(
            markdown = if (joined.isNotEmpty()) "$joined\n" else "",
            unmappedTags = unmapped.sorted(),
        )
    }

    fun markdownToHtml(markdown: String): String =
        markdownToHtmlDetailed(markdown).html

    /** @param picture the image an address in the file stands for, when the archive has it */
    fun markdownToHtmlDetailed(markdown: String, picture: (src: String) -> NoteImage? = { null }): HtmlImportResult {
        val intermediateHtml = renderMarkdownToRawHtml(markdown)
        val degraded = LinkedHashSet<String>()
        val nodes = eachImage(parseHtml(intermediateHtml)) { img ->
            picture(img.attrs["src"].orEmpty())?.let { found ->
                // No tag in a file can have this name, so a note can't claim an image itself.
                HtmlNode.Element(PICTURE, mapOf("html" to imageTag(found.copy(alt = img.attrs["alt"].orEmpty()))))
            } ?: img
        }
        val blocks = normaliseBlocks(nodes, degraded)
        val html = if (blocks.isNotEmpty()) {
            "<html>\n${blocks.joinToString("\n")}\n</html>"
        } else {
            ""
        }
        return HtmlImportResult(
            html = html,
            degraded = degraded.sorted(),
        )
    }

    fun safeHref(href: String?): String? {
        if (href.isNullOrEmpty()) return null
        val trimmed = href.trim()
        if (trimmed.isEmpty()) return null
        val probe = trimmed.replace(CONTROL_AND_SPACE_RE, "").lowercase()
        val scheme = SCHEME_PROBE_RE.find(probe)?.groupValues?.get(1) ?: return trimmed
        return if (scheme in SAFE_HREF_SCHEMES) trimmed else null
    }

    private fun safeImageSrc(src: String?): String? {
        if (src.isNullOrEmpty()) return null
        val trimmed = src.trim()
        val probe = trimmed.replace(CONTROL_AND_SPACE_RE, "").lowercase()
        return if (probe.startsWith("http:") || probe.startsWith("https:")) trimmed else null
    }

    // ─── Forgiving HTML Tree Parser (lib/dataio/htmlTree.ts) ─────────────────

    private sealed interface HtmlNode {
        data class Text(var text: String) : HtmlNode
        data class Element(
            val tag: String,
            val attrs: Map<String, String>,
            val children: MutableList<HtmlNode> = ArrayList(),
        ) : HtmlNode
    }

    private const val PICTURE = "#picture"

    private fun eachImage(nodes: List<HtmlNode>, change: (HtmlNode.Element) -> HtmlNode): List<HtmlNode> =
        nodes.map { node ->
            when {
                node !is HtmlNode.Element -> node
                node.tag == "img" -> change(node)
                else -> node.copy(children = eachImage(node.children, change).toMutableList())
            }
        }

    private fun parseHtml(html: String): List<HtmlNode> {
        val root = HtmlNode.Element(tag = "#root", attrs = emptyMap())
        val stack = ArrayList<HtmlNode.Element>()
        stack.add(root)

        fun pushText(raw: String) {
            if (raw.isEmpty()) return
            val decoded = HtmlCodec.decodeEntities(raw)
            val siblings = stack.last().children
            val last = siblings.lastOrNull()
            if (last is HtmlNode.Text) {
                last.text += decoded
            } else {
                siblings.add(HtmlNode.Text(decoded))
            }
        }

        var i = 0
        while (i < html.length) {
            val lt = html.indexOf('<', i)
            if (lt == -1) {
                pushText(html.substring(i))
                break
            }
            pushText(html.substring(i, lt))

            if (html.startsWith("<!--", lt)) {
                val end = html.indexOf("-->", lt + 4)
                i = if (end == -1) html.length else end + 3
                continue
            }
            if (lt + 1 < html.length && (html[lt + 1] == '!' || html[lt + 1] == '?')) {
                val end = html.indexOf('>', lt)
                i = if (end == -1) html.length else end + 1
                continue
            }

            val slice = html.substring(lt)
            val tagMatch = TAG_OPEN_OR_CLOSE_RE.find(slice)
            if (tagMatch == null) {
                pushText("<")
                i = lt + 1
                continue
            }

            val whole = tagMatch.value
            val closing = tagMatch.groupValues[1].isNotEmpty()
            val tag = tagMatch.groupValues[2].lowercase()
            val rest = tagMatch.groupValues[3]
            i = lt + whole.length

            if (closing) {
                for (depth in stack.lastIndex downTo 1) {
                    if (stack[depth].tag == tag) {
                        while (stack.size > depth) {
                            stack.removeAt(stack.lastIndex)
                        }
                        break
                    }
                }
                continue
            }

            val trimmedRest = rest.trimEnd()
            val selfClosing = trimmedRest.endsWith("/")
            val attrSource = if (selfClosing) trimmedRest.dropLast(1) else rest
            val element = HtmlNode.Element(
                tag = tag,
                attrs = parseAttrs(attrSource),
            )
            stack.last().children.add(element)
            if (!selfClosing && tag !in VOID_TAGS) {
                stack.add(element)
            }
        }

        return root.children
    }

    private fun parseAttrs(source: String): Map<String, String> {
        if (source.isBlank()) return emptyMap()
        val attrs = LinkedHashMap<String, String>()
        for (match in ATTR_PARSE_RE.findAll(source)) {
            val key = match.groupValues[1].lowercase()
            val value = match.groups[2]?.value
                ?: match.groups[3]?.value
                ?: match.groups[4]?.value
                ?: ""
            attrs[key] = HtmlCodec.decodeEntities(value)
        }
        return attrs
    }

    private fun textContent(node: HtmlNode): String = when (node) {
        is HtmlNode.Text -> node.text
        is HtmlNode.Element -> if (node.tag == "br") {
            "\n"
        } else {
            node.children.joinToString("") { textContent(it) }
        }
    }

    // ─── Export: HTML -> Markdown (lib/dataio/htmlToMarkdown.ts) ─────────────

    private fun renderBlocks(nodes: List<HtmlNode>, unmapped: MutableSet<String>): List<String> {
        val out = ArrayList<String>()
        val pendingInline = ArrayList<HtmlNode>()

        fun flushInline() {
            if (pendingInline.isEmpty()) return
            val line = renderParagraph(pendingInline, unmapped)
            if (line.isNotEmpty()) out.add(line)
            pendingInline.clear()
        }

        for (node in nodes) {
            when (node) {
                is HtmlNode.Text -> {
                    if (node.text.trim().isNotEmpty()) {
                        pendingInline.add(node)
                    }
                }
                is HtmlNode.Element -> {
                    if (node.tag in EXPORT_INLINE_TAGS) {
                        pendingInline.add(node)
                    } else {
                        flushInline()
                        out.addAll(renderBlock(node, unmapped))
                    }
                }
            }
        }
        flushInline()
        return out
    }

    private fun renderBlock(node: HtmlNode.Element, unmapped: MutableSet<String>): List<String> {
        val heading = HEADING_TAG_RE.matchEntire(node.tag)
        if (heading != null) {
            val text = renderInline(node.children, unmapped).trim()
            val level = heading.groupValues[1].toInt()
            return if (text.isNotEmpty()) listOf("${"#".repeat(level)} $text") else emptyList()
        }

        return when (node.tag) {
            "p" -> {
                val line = renderParagraph(node.children, unmapped)
                if (line.isNotEmpty()) listOf(line) else emptyList()
            }
            "br" -> emptyList()
            "hr" -> listOf("---")
            "ul", "ol" -> {
                val rendered = renderList(node, unmapped, depth = 0)
                if (rendered.isNotEmpty()) listOf(rendered) else emptyList()
            }
            "blockquote" -> {
                val inner = renderBlocks(node.children, unmapped).joinToString("\n\n")
                if (inner.trim().isEmpty()) {
                    emptyList()
                } else {
                    listOf(inner.split('\n').joinToString("\n") { l -> if (l.isNotEmpty()) "> $l" else ">" })
                }
            }
            "codeblock", "pre" -> listOf(codeFence(codeLines(node)))
            "li" -> renderBlocks(node.children, unmapped)
            else -> {
                if (node.tag !in TRANSPARENT_TAGS) {
                    unmapped.add(node.tag)
                }
                renderBlocks(node.children, unmapped)
            }
        }
    }

    private fun renderParagraph(children: List<HtmlNode>, unmapped: MutableSet<String>): String {
        val text = renderInline(children, unmapped).trim()
        if (text.isEmpty()) return ""
        return text.split('\n').joinToString("\n") { escapeLineStart(it) }
    }

    private fun renderList(
        list: HtmlNode.Element,
        unmapped: MutableSet<String>,
        depth: Int,
    ): String {
        val dataType = list.attrs["data-type"]
        val isChecklist = dataType == "checkbox" || dataType == "taskList"
        val ordered = list.tag == "ol"
        val bullet = if (dataType == "dash") "- " else "* "
        var number = if (ordered) (list.attrs["start"]?.toIntOrNull()?.takeIf { it != 0 } ?: 1) else 0
        val indent = "  ".repeat(depth)
        val lines = ArrayList<String>()

        for (item in list.children) {
            when (item) {
                is HtmlNode.Text -> {
                    val trimmed = item.text.trim()
                    if (trimmed.isNotEmpty()) {
                        lines.add(indent + bullet + escapeInline(trimmed))
                    }
                }
                is HtmlNode.Element -> {
                    if (item.tag == "ul" || item.tag == "ol") {
                        lines.add(renderList(item, unmapped, depth + 1))
                        continue
                    }

                    val inlineNodes = ArrayList<HtmlNode>()
                    val nestedLists = ArrayList<HtmlNode.Element>()
                    for (child in item.children) {
                        if (child is HtmlNode.Element && (child.tag == "ul" || child.tag == "ol")) {
                            nestedLists.add(child)
                        } else if (child is HtmlNode.Element && child.tag == "p") {
                            inlineNodes.addAll(child.children)
                        } else {
                            inlineNodes.add(child)
                        }
                    }

                    val checked = "checked" in item.attrs || item.attrs["data-checked"] == "true"
                    val marker = when {
                        ordered -> "${number++}. "
                        isChecklist -> if (checked) "- [x] " else "- [ ] "
                        else -> bullet
                    }
                    val text = renderInline(inlineNodes, unmapped).trim().replace('\n', ' ')
                    lines.add(indent + marker + text)
                    for (sub in nestedLists) {
                        lines.add(renderList(sub, unmapped, depth + 1))
                    }
                }
            }
        }
        return lines.filter { it.isNotEmpty() }.joinToString("\n")
    }

    private fun codeLines(node: HtmlNode.Element): List<String> {
        val paragraphs = node.children.filterIsInstance<HtmlNode.Element>().filter { it.tag == "p" }
        if (paragraphs.isNotEmpty()) {
            return paragraphs.map { textContent(it) }
        }
        return textContent(node)
            .removePrefix("\n")
            .removeSuffix("\n")
            .split('\n')
    }

    private fun codeFence(lines: List<String>): String {
        val body = lines.joinToString("\n")
        val longest = BACKTICK_RUN_RE.findAll(body).maxOfOrNull { it.value.length } ?: 0
        val fence = "`".repeat(maxOf(3, longest + 1))
        return "$fence\n$body\n$fence"
    }

    private fun renderInline(nodes: List<HtmlNode>, unmapped: MutableSet<String>): String {
        val sb = StringBuilder()
        for ((index, node) in nodes.withIndex()) {
            when (node) {
                is HtmlNode.Text -> {
                    val normalized = node.text.replace(SOURCE_NEWLINE_RE, " ")
                    sb.append(escapeInline(normalized, nodes, index))
                }
                is HtmlNode.Element -> sb.append(renderInlineElement(node, unmapped))
            }
        }
        return sb.toString()
    }

    private fun renderInlineElement(
        node: HtmlNode.Element,
        unmapped: MutableSet<String>,
    ): String {
        fun inner(): String = renderInline(node.children, unmapped)
        return when (node.tag) {
            "b", "strong" -> wrapMarker(inner(), "**")
            "i", "em" -> wrapMarker(inner(), "*")
            "s", "strike", "del" -> wrapMarker(inner(), "~~")
            "u", "ins" -> wrapMarker(inner(), "<u>", "</u>")
            "code" -> inlineCode(textContent(node))
            "a" -> {
                val text = inner()
                val href = node.attrs["href"].orEmpty()
                if (href.isEmpty()) {
                    text
                } else {
                    val label = text.ifEmpty { escapeInline(href) }
                    "[$label](${linkTarget(href)})"
                }
            }
            "img" -> {
                val src = node.attrs["src"].orEmpty()
                if (src.isEmpty()) {
                    ""
                } else {
                    "![${escapeInline(node.attrs["alt"].orEmpty())}](${linkTarget(src)})"
                }
            }
            "br" -> "\\\n"
            "input" -> ""
            else -> {
                if (node.tag !in TRANSPARENT_TAGS) {
                    unmapped.add(node.tag)
                }
                inner()
            }
        }
    }

    private fun wrapMarker(inner: String, open: String, close: String = open): String {
        val trimmed = inner.trim()
        if (trimmed.isEmpty()) return inner
        val leadLen = inner.length - inner.trimStart().length
        val trailStart = inner.trimEnd().length
        val lead = inner.substring(0, leadLen)
        val trail = inner.substring(trailStart)
        return "$lead$open$trimmed$close$trail"
    }

    private fun inlineCode(text: String): String {
        val longest = BACKTICK_RUN_RE.findAll(text).maxOfOrNull { it.value.length } ?: 0
        val fence = "`".repeat(longest + 1)
        val pad = if (text.startsWith("`") || text.endsWith("`")) " " else ""
        return "$fence$pad$text$pad$fence"
    }

    private fun linkTarget(url: String): String {
        if (!LINK_UNSAFE_CHARS_RE.containsMatchIn(url)) return url
        return "<${url.replace("<", "%3C").replace(">", "%3E")}>"
    }

    fun escapeInline(text: String): String = escapeInline(text, null, null)

    private fun escapeInline(
        text: String,
        siblings: List<HtmlNode>?,
        index: Int?,
    ): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length + 8)
        for (i in text.indices) {
            val ch = text[i]
            val prevCp = if (i > 0) {
                Character.codePointBefore(text, i)
            } else {
                neighbourCodePoint(siblings, index, dir = -1)
            }
            val nextCp = if (i + 1 < text.length) {
                Character.codePointAt(text, i + 1)
            } else {
                neighbourCodePoint(siblings, index, dir = 1)
            }
            when (ch) {
                '\\', '`', '*', '[', ']', '<', '~' -> sb.append('\\').append(ch)
                '_' -> {
                    if (isWordCodePoint(prevCp) && isWordCodePoint(nextCp)) {
                        sb.append('_')
                    } else {
                        sb.append("\\_")
                    }
                }
                '&' -> {
                    if (ENTITY_AT_START_RE.containsMatchIn(text.substring(i))) {
                        sb.append("\\&")
                    } else {
                        sb.append('&')
                    }
                }
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun isWordCodePoint(cp: Int?): Boolean =
        cp != null && Character.isLetterOrDigit(cp)

    private fun neighbourCodePoint(
        siblings: List<HtmlNode>?,
        index: Int?,
        dir: Int,
    ): Int? {
        if (siblings == null || index == null) return null
        val neighbour = siblings.getOrNull(index + dir) ?: return null
        val text = textContent(neighbour)
        if (text.isEmpty()) return null
        return if (dir < 0) {
            Character.codePointBefore(text, text.length)
        } else {
            Character.codePointAt(text, 0)
        }
    }

    fun escapeLineStart(rawLine: String): String {
        var line = rawLine
        val leadingSpaces = LEADING_SPACES_RE.find(line)?.value.orEmpty()
        if (leadingSpaces.length >= 4) {
            line = "&#32;".repeat(leadingSpaces.length) + line.substring(leadingSpaces.length)
        }
        if (LINE_START_HEADING_RE.containsMatchIn(line)) return "\\$line"
        if (line.startsWith(">")) return "\\$line"
        if (LINE_START_BULLET_RE.containsMatchIn(line)) return "\\$line"
        if (LINE_START_HR_RE.matches(line)) return "\\$line"
        val ordered = LINE_START_ORDERED_RE.find(line)
        if (ordered != null) {
            val digits = ordered.groupValues[1]
            return "$digits\\${line.substring(digits.length)}"
        }
        if (LINE_START_SETEXT_EQ_RE.matches(line)) return "\\$line"
        return line
    }

    // ─── Import Stage 1: Markdown -> Intermediate HTML ───────────────────────

    private data class ParsedListItem(
        val indent: Int,
        val kind: String, // "ul", "dash", "ol"
        val isTask: Boolean,
        val checked: Boolean,
        val textLines: MutableList<String> = ArrayList(),
        val children: MutableList<OpenListGroup> = ArrayList(),
    )

    private class OpenListGroup(
        val indent: Int,
        val kind: String,
        val items: MutableList<ParsedListItem> = ArrayList(),
    )

    private fun renderMarkdownToRawHtml(markdown: String): String {
        if (markdown.isBlank()) return ""
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        return parseMarkdownBlocks(lines)
    }

    private fun parseMarkdownBlocks(lines: List<String>): String {
        val out = StringBuilder()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) {
                i++
                continue
            }

            // 1. Fenced code block
            val fenceOpen = MD_FENCE_OPEN_RE.matchEntire(line)
            if (fenceOpen != null) {
                val fence = fenceOpen.groupValues[1]
                val fenceChar = fence[0]
                val closeRe = Regex("^ {0,3}$fenceChar{${fence.length},}[ \\t]*$")
                i++
                val codeLines = ArrayList<String>()
                while (i < lines.size && !closeRe.matches(lines[i])) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++ // consume closing fence
                out.append("<pre><code>")
                    .append(HtmlCodec.escapeHtml(codeLines.joinToString("\n")))
                    .append("</code></pre>\n")
                continue
            }

            // 2. Indented code block (4+ spaces or leading tab)
            if (line.startsWith("    ") || line.startsWith("\t")) {
                val codeLines = ArrayList<String>()
                while (i < lines.size && (lines[i].startsWith("    ") || lines[i].startsWith("\t") || lines[i].isBlank())) {
                    val cur = lines[i]
                    val stripped = when {
                        cur.startsWith("    ") -> cur.substring(4)
                        cur.startsWith("\t") -> cur.substring(1)
                        else -> ""
                    }
                    codeLines.add(stripped)
                    i++
                }
                while (codeLines.isNotEmpty() && codeLines.last().isEmpty()) {
                    codeLines.removeAt(codeLines.lastIndex)
                }
                out.append("<pre><code>")
                    .append(HtmlCodec.escapeHtml(codeLines.joinToString("\n")))
                    .append("</code></pre>\n")
                continue
            }

            // 3. ATX Heading
            val atx = MD_ATX_HEADING_RE.matchEntire(line)
            if (atx != null) {
                val level = atx.groupValues[1].length
                val content = atx.groupValues[2]
                out.append("<h$level>").append(renderMarkdownInline(content)).append("</h$level>\n")
                i++
                continue
            }

            // 4. Blockquote
            if (MD_BLOCKQUOTE_RE.matches(line)) {
                val quoteLines = ArrayList<String>()
                while (i < lines.size) {
                    val m = MD_BLOCKQUOTE_RE.matchEntire(lines[i]) ?: break
                    quoteLines.add(m.groupValues[1])
                    i++
                }
                out.append("<blockquote>")
                    .append(parseMarkdownBlocks(quoteLines))
                    .append("</blockquote>\n")
                continue
            }

            // 5. Horizontal rule (checked BEFORE list items so `- - -` / `* * *` is HR, not bullet)
            if (MD_HR_RE.matches(line)) {
                out.append("<hr>\n")
                i++
                continue
            }

            // 6. List
            if (matchListItem(line) != null) {
                val (listHtml, nextIndex) = consumeList(lines, i)
                out.append(listHtml).append('\n')
                i = nextIndex
                continue
            }

            // 7. GFM Table (header row containing '|' followed by delimiter row)
            if ('|' in line && i + 1 < lines.size && MD_TABLE_DELIM_RE.matches(lines[i + 1])) {
                val headerCells = splitTableRow(line)
                if (headerCells.isNotEmpty()) {
                    out.append("<table><thead><tr>")
                    for (cell in headerCells) {
                        out.append("<th>").append(renderMarkdownInline(cell)).append("</th>")
                    }
                    out.append("</tr></thead><tbody>")
                    i += 2
                    while (i < lines.size && lines[i].isNotBlank() && '|' in lines[i]) {
                        val rowCells = splitTableRow(lines[i])
                        out.append("<tr>")
                        for (cell in rowCells) {
                            out.append("<td>").append(renderMarkdownInline(cell)).append("</td>")
                        }
                        out.append("</tr>")
                        i++
                    }
                    out.append("</tbody></table>\n")
                    continue
                }
            }

            // 8. Paragraph (or Setext Heading if followed immediately by === or ---)
            val paraLines = ArrayList<String>()
            var setextLevel: Int? = null
            while (i < lines.size && lines[i].isNotBlank()) {
                val cur = lines[i]
                if (paraLines.isNotEmpty()) {
                    val setext = MD_SETEXT_UNDERLINE_RE.matchEntire(cur)
                    if (setext != null) {
                        setextLevel = if (setext.groupValues[1][0] == '=') 1 else 2
                        i++
                        break
                    }
                    if (
                        MD_FENCE_OPEN_RE.matches(cur) ||
                        MD_ATX_HEADING_RE.matches(cur) ||
                        MD_BLOCKQUOTE_RE.matches(cur) ||
                        MD_HR_RE.matches(cur) ||
                        matchListItem(cur) != null
                    ) {
                        break
                    }
                }
                paraLines.add(cur)
                i++
            }

            val inlineBody = renderMarkdownInline(paraLines.joinToString("\n"))
            if (setextLevel != null) {
                out.append("<h$setextLevel>").append(inlineBody).append("</h$setextLevel>\n")
            } else {
                out.append("<p>").append(inlineBody).append("</p>\n")
            }
        }

        return out.toString()
    }

    private data class RawListLine(
        val indent: Int,
        val kind: String,
        val isTask: Boolean,
        val checked: Boolean,
        val text: String,
    )

    private fun matchListItem(rawLine: String): RawListLine? {
        if (MD_HR_RE.matches(rawLine)) return null
        val expanded = expandLeadingTabs(rawLine)
        val m = MD_LIST_ITEM_RE.matchEntire(expanded) ?: return null
        val indent = m.groupValues[1].length
        val marker = m.groupValues[2]
        val spaceAfter = m.groupValues[3]
        var rest = m.groupValues[4]
        // Marker must be followed by whitespace or end-of-line
        if (spaceAfter.isEmpty() && rest.isNotEmpty()) return null

        val baseKind = when {
            marker.last() == '.' || marker.last() == ')' -> "ol"
            marker == "-" -> "dash"
            else -> "ul"
        }

        var isTask = false
        var checked = false
        if (baseKind != "ol") {
            val taskMatch = MD_TASK_BOX_RE.matchEntire(rest)
            if (taskMatch != null) {
                isTask = true
                val box = taskMatch.groupValues[1]
                checked = box == "x" || box == "X"
                rest = taskMatch.groupValues[2]
            }
        }

        return RawListLine(
            indent = indent,
            kind = if (isTask) "checkbox" else baseKind,
            isTask = isTask,
            checked = checked,
            text = rest,
        )
    }

    private fun expandLeadingTabs(line: String): String {
        if ('\t' !in line) return line
        val sb = StringBuilder(line.length + 4)
        var inLeading = true
        for (ch in line) {
            if (inLeading && ch == '\t') {
                sb.append("    ")
            } else {
                if (ch != ' ') inLeading = false
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun consumeList(lines: List<String>, startIndex: Int): Pair<String, Int> {
        val rootGroups = ArrayList<OpenListGroup>()
        val stack = ArrayList<OpenListGroup>()
        var i = startIndex

        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) {
                // Peek past blank lines: keep list alive only if next non-blank line is another list item
                var lookahead = i + 1
                while (lookahead < lines.size && lines[lookahead].isBlank()) lookahead++
                if (lookahead < lines.size && matchListItem(lines[lookahead]) != null) {
                    i = lookahead
                    continue
                }
                break
            }

            if (
                MD_FENCE_OPEN_RE.matches(line) ||
                MD_ATX_HEADING_RE.matches(line) ||
                MD_BLOCKQUOTE_RE.matches(line) ||
                MD_HR_RE.matches(line)
            ) {
                break
            }

            val matched = matchListItem(line)
            if (matched == null) {
                // Continuation text line on the deepest open list item if indented
                val activeItem = stack.lastOrNull()?.items?.lastOrNull()
                if (activeItem != null && (line.startsWith("  ") || line.startsWith("\t"))) {
                    activeItem.textLines.add(line.trim())
                    i++
                    continue
                }
                break
            }

            val newItem = ParsedListItem(
                indent = matched.indent,
                kind = matched.kind,
                isTask = matched.isTask,
                checked = matched.checked,
            ).also { it.textLines.add(matched.text) }

            while (stack.size > 1 && matched.indent < stack.last().indent) {
                stack.removeAt(stack.lastIndex)
            }

            if (stack.isEmpty()) {
                val group = OpenListGroup(indent = matched.indent, kind = matched.kind)
                group.items.add(newItem)
                rootGroups.add(group)
                stack.add(group)
            } else {
                val top = stack.last()
                when {
                    matched.indent >= top.indent + 2 -> {
                        val childGroup = OpenListGroup(indent = matched.indent, kind = matched.kind)
                        childGroup.items.add(newItem)
                        top.items.last().children.add(childGroup)
                        stack.add(childGroup)
                    }
                    else -> {
                        // Same level: check if marker kind changed (e.g. `* a` followed by `- b` or `1. b`)
                        val compatible = top.kind == matched.kind ||
                            (top.kind == "checkbox" && matched.kind in setOf("dash", "ul", "checkbox")) ||
                            (matched.kind == "checkbox" && top.kind in setOf("dash", "ul"))
                        if (compatible) {
                            top.items.add(newItem)
                        } else if (stack.size == 1) {
                            stack.clear()
                            val nextRoot = OpenListGroup(indent = matched.indent, kind = matched.kind)
                            nextRoot.items.add(newItem)
                            rootGroups.add(nextRoot)
                            stack.add(nextRoot)
                        } else {
                            stack.removeAt(stack.lastIndex)
                            val siblingGroup = OpenListGroup(indent = matched.indent, kind = matched.kind)
                            siblingGroup.items.add(newItem)
                            stack.last().items.last().children.add(siblingGroup)
                            stack.add(siblingGroup)
                        }
                    }
                }
            }
            i++
        }

        val html = rootGroups.joinToString("\n") { renderListGroupToRawHtml(it) }
        return html to i
    }

    private fun renderListGroupToRawHtml(group: OpenListGroup): String {
        val isChecklist = group.items.any { it.isTask }
        val openTag = when {
            isChecklist -> "<ul>"
            group.kind == "ol" -> "<ol>"
            group.kind == "dash" -> "<ul data-type=\"dash\">"
            else -> "<ul>"
        }
        val closeTag = if (!isChecklist && group.kind == "ol") "</ol>" else "</ul>"

        val sb = StringBuilder()
        sb.append(openTag)
        for (item in group.items) {
            sb.append("<li>")
            if (isChecklist) {
                sb.append(if (item.checked) "<input type=\"checkbox\" checked>" else "<input type=\"checkbox\">")
            }
            sb.append(renderMarkdownInline(item.textLines.joinToString(" ")))
            for (child in item.children) {
                sb.append(renderListGroupToRawHtml(child))
            }
            sb.append("</li>")
        }
        sb.append(closeTag)
        return sb.toString()
    }

    private fun splitTableRow(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        val cells = ArrayList<String>()
        val cur = StringBuilder()
        var idx = 0
        while (idx < s.length) {
            if (s[idx] == '\\' && idx + 1 < s.length && s[idx + 1] == '|') {
                cur.append('|')
                idx += 2
            } else if (s[idx] == '|') {
                cells.add(cur.toString().trim())
                cur.clear()
                idx++
            } else {
                cur.append(s[idx])
                idx++
            }
        }
        cells.add(cur.toString().trim())
        return cells
    }

    // ─── Import Stage 1 Inline Scanner ───────────────────────────────────────

    private fun renderMarkdownInline(text: String): String {
        if (text.isEmpty()) return ""
        val out = StringBuilder(text.length + 16)
        var i = 0
        val n = text.length

        while (i < n) {
            val ch = text[i]

            // 1. Backslash escape or hard line break `\\\n`
            if (ch == '\\') {
                if (i + 1 < n && text[i + 1] == '\n') {
                    out.append("<br>")
                    i += 2
                    continue
                }
                if (i + 1 < n && text[i + 1] in ASCII_PUNCTUATION) {
                    appendEscapedHtmlChar(out, text[i + 1])
                    i += 2
                    continue
                }
                out.append('\\')
                i++
                continue
            }

            // 2. Two or more spaces before newline -> CommonMark hard line break
            if (ch == ' ') {
                var spEnd = i
                while (spEnd < n && text[spEnd] == ' ') spEnd++
                if (spEnd - i >= 2 && spEnd < n && text[spEnd] == '\n') {
                    out.append("<br>")
                    i = spEnd + 1
                    continue
                }
            }

            // 3. Code span `` `...` ``
            if (ch == '`') {
                var runEnd = i
                while (runEnd < n && text[runEnd] == '`') runEnd++
                val tickLen = runEnd - i
                val closePos = findExactBacktickRun(text, runEnd, tickLen)
                if (closePos != -1) {
                    var rawCode = text.substring(runEnd, closePos).replace('\n', ' ')
                    if (
                        rawCode.length >= 2 &&
                        rawCode.first() == ' ' &&
                        rawCode.last() == ' ' &&
                        rawCode.any { it != ' ' }
                    ) {
                        rawCode = rawCode.substring(1, rawCode.length - 1)
                    }
                    out.append("<code>").append(HtmlCodec.escapeHtml(rawCode)).append("</code>")
                    i = closePos + tickLen
                    continue
                }
                out.append("`".repeat(tickLen))
                i = runEnd
                continue
            }

            // 4. Image `![alt](url)`
            if (ch == '!' && i + 1 < n && text[i + 1] == '[') {
                val parsed = tryParseLinkOrImage(text, i + 1)
                if (parsed != null) {
                    val (altRaw, dest, afterIdx) = parsed
                    val cleanAlt = unescapeMarkdownPunctuation(altRaw)
                    out.append("<img src=\"")
                        .append(HtmlCodec.escapeAttr(dest))
                        .append("\" alt=\"")
                        .append(HtmlCodec.escapeAttr(cleanAlt))
                        .append("\"/>")
                    i = afterIdx
                    continue
                }
            }

            // 5. Link `[label](url)`
            if (ch == '[') {
                val parsed = tryParseLinkOrImage(text, i)
                if (parsed != null) {
                    val (labelRaw, dest, afterIdx) = parsed
                    out.append("<a href=\"")
                        .append(HtmlCodec.escapeAttr(dest))
                        .append("\">")
                        .append(renderMarkdownInline(labelRaw))
                        .append("</a>")
                    i = afterIdx
                    continue
                }
            }

            // 6. Autolink `<https://...>` or raw HTML tag `<u>`, `</u>`, `<img ...>`, `<script>`
            if (ch == '<') {
                val slice = text.substring(i)
                val auto = MD_AUTOLINK_RE.find(slice)
                if (auto != null) {
                    val url = auto.groupValues[1]
                    out.append("<a href=\"")
                        .append(HtmlCodec.escapeAttr(url))
                        .append("\">")
                        .append(HtmlCodec.escapeHtml(url))
                        .append("</a>")
                    i += auto.value.length
                    continue
                }
                val rawTag = MD_RAW_HTML_TAG_RE.find(slice)
                if (rawTag != null) {
                    out.append(rawTag.value)
                    i += rawTag.value.length
                    continue
                }
                out.append("&lt;")
                i++
                continue
            }

            // 7. Strikethrough `~~...~~`
            if (ch == '~' && i + 1 < n && text[i + 1] == '~') {
                val closePos = findClosingTildeDouble(text, i + 2)
                if (closePos != -1) {
                    val inner = text.substring(i + 2, closePos)
                    out.append("<del>").append(renderMarkdownInline(inner)).append("</del>")
                    i = closePos + 2
                    continue
                }
            }

            // 8. Strong / Emphasis (`*` or `_`)
            if (ch == '*' || ch == '_') {
                val emph = tryParseEmphasis(text, i)
                if (emph != null) {
                    out.append(emph.first)
                    i = emph.second
                    continue
                }
            }

            out.append(ch)
            i++
        }

        return out.toString()
    }

    private fun appendEscapedHtmlChar(out: StringBuilder, ch: Char) {
        when (ch) {
            '&' -> out.append("&amp;")
            '<' -> out.append("&lt;")
            '>' -> out.append("&gt;")
            '"' -> out.append("&quot;")
            else -> out.append(ch)
        }
    }

    private fun unescapeMarkdownPunctuation(raw: String): String {
        if ('\\' !in raw) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            if (raw[i] == '\\' && i + 1 < raw.length && raw[i + 1] in ASCII_PUNCTUATION) {
                sb.append(raw[i + 1])
                i += 2
            } else {
                sb.append(raw[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun findExactBacktickRun(text: String, from: Int, len: Int): Int {
        var i = from
        while (i < text.length) {
            if (text[i] == '`') {
                var end = i
                while (end < text.length && text[end] == '`') end++
                if (end - i == len) return i
                i = end
            } else {
                i++
            }
        }
        return -1
    }

    private fun tryParseLinkOrImage(text: String, openBracketIdx: Int): Triple<String, String, Int>? {
        val n = text.length
        var depth = 0
        var i = openBracketIdx
        var closeBracket = -1
        while (i < n) {
            val c = text[i]
            if (c == '\\' && i + 1 < n) {
                i += 2
                continue
            }
            if (c == '`') {
                var end = i
                while (end < n && text[end] == '`') end++
                val tickClose = findExactBacktickRun(text, end, end - i)
                if (tickClose != -1) {
                    i = tickClose + (end - i)
                    continue
                }
            }
            if (c == '[') depth++
            else if (c == ']') {
                depth--
                if (depth == 0) {
                    closeBracket = i
                    break
                }
            }
            i++
        }
        if (closeBracket == -1 || closeBracket + 1 >= n || text[closeBracket + 1] != '(') return null

        val label = text.substring(openBracketIdx + 1, closeBracket)
        var p = closeBracket + 2
        while (p < n && text[p].isWhitespace()) p++
        if (p >= n) return null

        val dest: String
        if (text[p] == '<') {
            p++
            val destSb = StringBuilder()
            var closedAngle = false
            while (p < n) {
                if (text[p] == '\\' && p + 1 < n) {
                    destSb.append(text[p + 1])
                    p += 2
                } else if (text[p] == '>') {
                    closedAngle = true
                    p++
                    break
                } else if (text[p] == '\n') {
                    return null
                } else {
                    destSb.append(text[p])
                    p++
                }
            }
            if (!closedAngle) return null
            dest = destSb.toString().replace("%3C", "<").replace("%3E", ">")
        } else {
            val destSb = StringBuilder()
            var parenDepth = 0
            while (p < n) {
                val c = text[p]
                if (c == '\\' && p + 1 < n && text[p + 1] in ASCII_PUNCTUATION) {
                    destSb.append(text[p + 1])
                    p += 2
                    continue
                }
                if (c.isWhitespace()) break
                if (c == '(') {
                    parenDepth++
                    destSb.append(c)
                    p++
                } else if (c == ')') {
                    if (parenDepth == 0) break
                    parenDepth--
                    destSb.append(c)
                    p++
                } else {
                    destSb.append(c)
                    p++
                }
            }
            dest = destSb.toString()
        }

        while (p < n && text[p].isWhitespace()) p++
        // Optional link title `"..."` or `'...'`
        if (p < n && (text[p] == '"' || text[p] == '\'')) {
            val quote = text[p]
            p++
            while (p < n && text[p] != quote) {
                if (text[p] == '\\' && p + 1 < n) p += 2 else p++
            }
            if (p >= n) return null
            p++ // skip closing quote
            while (p < n && text[p].isWhitespace()) p++
        }

        if (p >= n || text[p] != ')') return null
        return Triple(label, HtmlCodec.decodeEntities(dest), p + 1)
    }

    private fun findClosingTildeDouble(text: String, from: Int): Int {
        if (from >= text.length || text[from].isWhitespace()) return -1
        var i = from
        while (i + 1 < text.length) {
            if (text[i] == '\\') {
                i += 2
                continue
            }
            if (text[i] == '~' && text[i + 1] == '~' && i > from && !text[i - 1].isWhitespace()) {
                return i
            }
            i++
        }
        return -1
    }

    private fun tryParseEmphasis(text: String, start: Int): Pair<String, Int>? {
        val marker = text[start]
        val n = text.length
        if (marker == '_' && start > 0 && isWordCodePoint(Character.codePointBefore(text, start))) {
            return null
        }

        var runEnd = start
        while (runEnd < n && text[runEnd] == marker) runEnd++
        val openLen = runEnd - start
        if (runEnd >= n || text[runEnd].isWhitespace()) return null

        for (len in minOf(3, openLen) downTo 1) {
            val innerStart = start + len
            if (innerStart >= n || text[innerStart].isWhitespace()) continue
            val closeIdx = findClosingEmphasis(text, innerStart, marker, len)
            if (closeIdx != -1) {
                val inner = renderMarkdownInline(text.substring(innerStart, closeIdx))
                val wrapped = when (len) {
                    3 -> "<em><strong>$inner</strong></em>"
                    2 -> "<strong>$inner</strong>"
                    else -> "<em>$inner</em>"
                }
                return wrapped to (closeIdx + len)
            }
        }
        return null
    }

    private fun findClosingEmphasis(text: String, from: Int, marker: Char, len: Int): Int {
        val n = text.length
        var i = from
        while (i <= n - len) {
            val c = text[i]
            if (c == '\\' && i + 1 < n) {
                i += 2
                continue
            }
            if (c == '`') {
                var end = i
                while (end < n && text[end] == '`') end++
                val tickClose = findExactBacktickRun(text, end, end - i)
                if (tickClose != -1) {
                    i = tickClose + (end - i)
                    continue
                }
            }
            if (c == marker && i > from && !text[i - 1].isWhitespace()) {
                var end = i
                while (end < n && text[end] == marker) end++
                val runLen = end - i
                if (runLen >= len) {
                    val closePos = end - len
                    val afterPos = closePos + len
                    val validBoundary = marker != '_' ||
                        afterPos >= n ||
                        !isWordCodePoint(Character.codePointAt(text, afterPos))
                    if (validBoundary && closePos > from && !text[closePos - 1].isWhitespace()) {
                        return closePos
                    }
                }
                i = end
                continue
            }
            i++
        }
        return -1
    }

    // ─── Import Stage 2: Allowlist Normalizer (lib/dataio/markdownToHtml.ts) ─

    private fun normaliseBlocks(
        nodes: List<HtmlNode>,
        degraded: MutableSet<String>,
    ): List<String> {
        val out = ArrayList<String>()
        val pendingInline = ArrayList<HtmlNode>()

        fun flush() {
            if (pendingInline.isEmpty()) return
            out.addAll(normaliseParagraphs(pendingInline, degraded))
            pendingInline.clear()
        }

        for (node in nodes) {
            when (node) {
                is HtmlNode.Text -> {
                    if (node.text.trim().isNotEmpty()) {
                        pendingInline.add(node)
                    }
                }
                is HtmlNode.Element -> {
                    if (node.tag in IMPORT_INLINE_TAGS) {
                        pendingInline.add(node)
                    } else {
                        flush()
                        out.addAll(normaliseBlock(node, degraded))
                    }
                }
            }
        }
        flush()
        return out
    }

    private fun normaliseBlock(
        node: HtmlNode.Element,
        degraded: MutableSet<String>,
    ): List<String> {
        val heading = HEADING_TAG_RE.matchEntire(node.tag)
        if (heading != null) {
            val inner = normaliseInline(node.children, degraded).replace("<br>", " ")
            val lvl = heading.groupValues[1]
            return if (inner.trim().isNotEmpty()) listOf("<h$lvl>$inner</h$lvl>") else emptyList()
        }

        return when (node.tag) {
            "p" -> normaliseParagraphs(node.children, degraded)
            "ul", "ol" -> {
                val rendered = normaliseList(node, degraded)
                if (rendered.isNotEmpty()) listOf(rendered) else emptyList()
            }
            "blockquote" -> {
                val inner = quoteParagraphs(node.children, degraded)
                if (inner.isNotEmpty()) listOf("<blockquote>${inner.joinToString("")}</blockquote>") else emptyList()
            }
            "pre", "codeblock" -> listOf(normaliseCodeBlock(node))
            "hr" -> listOf("<hr>")
            "table" -> {
                degraded.add("table")
                normaliseTableRows(node, degraded)
            }
            else -> normaliseBlocks(node.children, degraded)
        }
    }

    private fun normaliseParagraphs(
        nodes: List<HtmlNode>,
        degraded: MutableSet<String>,
    ): List<String> =
        normaliseInline(nodes, degraded)
            .split("<br>")
            .map { it.trim() }
            .filter { part ->
                part.replace(STRIP_ANY_TAG_RE, "").trim().isNotEmpty() || part.contains("<img ")
            }
            .map { "<p>$it</p>" }

    private data class NormListItem(
        val html: String,
        val checked: Boolean,
        val isTask: Boolean,
        val nested: String,
    )

    private fun normaliseList(
        node: HtmlNode.Element,
        degraded: MutableSet<String>,
    ): String {
        val items = ArrayList<NormListItem>()
        val presetChecklist =
            node.attrs["data-type"] == "checkbox" || node.attrs["data-type"] == "taskList"

        for (item in node.children) {
            if (item !is HtmlNode.Element || item.tag != "li") continue
            val checkbox = findCheckbox(item)
            val isTask = presetChecklist || checkbox != null
            val isChecked = checkbox ?: ("checked" in item.attrs || item.attrs["data-checked"] == "true")

            val inlineParts = ArrayList<HtmlNode>()
            val nestedSb = StringBuilder()
            for (child in item.children) {
                if (child is HtmlNode.Element && (child.tag == "ul" || child.tag == "ol")) {
                    nestedSb.append(normaliseList(child, degraded))
                } else if (child is HtmlNode.Element && child.tag == "p") {
                    inlineParts.addAll(child.children)
                    inlineParts.add(HtmlNode.Text(" "))
                } else if (child is HtmlNode.Element && child.tag == "input") {
                    continue
                } else {
                    inlineParts.add(child)
                }
            }
            val itemHtml = normaliseInline(inlineParts, degraded).replace("<br>", " ").trim()
            items.add(
                NormListItem(
                    html = itemHtml,
                    checked = isChecked,
                    isTask = isTask,
                    nested = nestedSb.toString(),
                ),
            )
        }

        if (items.isEmpty()) return ""
        val isChecklist = items.any { it.isTask }
        val open = when {
            isChecklist -> "<ul data-type=\"checkbox\">"
            node.tag == "ol" -> "<ol>"
            node.attrs["data-type"] == "dash" -> "<ul data-type=\"dash\">"
            else -> "<ul>"
        }
        val close = if (isChecklist || node.tag != "ol") "</ul>" else "</ol>"
        val lis = items.joinToString("") { i ->
            val checkedAttr = if (isChecklist && i.checked) " checked" else ""
            "<li$checkedAttr>${i.html}${i.nested}</li>"
        }
        return "$open$lis$close"
    }

    private fun findCheckbox(item: HtmlNode.Element): Boolean? {
        for (child in item.children) {
            if (child !is HtmlNode.Element) continue
            if (child.tag == "input" && child.attrs["type"] == "checkbox") {
                return "checked" in child.attrs
            }
            if (child.tag == "p") {
                val inner = findCheckbox(child)
                if (inner != null) return inner
            }
        }
        return null
    }

    private fun quoteParagraphs(
        nodes: List<HtmlNode>,
        degraded: MutableSet<String>,
    ): List<String> {
        val out = ArrayList<String>()
        for (block in normaliseBlocks(nodes, degraded)) {
            if (block.startsWith("<p>")) {
                out.add(block)
                continue
            }
            degraded.add("formatting inside a quote")
            val tree = parseHtml(block)
            val listItems = collectListItems(tree)
            if (listItems.isNotEmpty()) {
                for (li in listItems) out.add("<p>$li</p>")
            } else {
                val text = tree.joinToString(" ") { textContent(it) }.trim()
                if (text.isNotEmpty()) out.add("<p>${HtmlCodec.escapeHtml(text)}</p>")
            }
        }
        return out
    }

    private fun collectListItems(nodes: List<HtmlNode>): List<String> {
        val out = ArrayList<String>()
        for (node in nodes) {
            if (node !is HtmlNode.Element) continue
            if (node.tag == "li") {
                out.add(HtmlCodec.escapeHtml(textContent(node).trim()))
            } else {
                out.addAll(collectListItems(node.children))
            }
        }
        return out
    }

    private fun normaliseCodeBlock(node: HtmlNode.Element): String {
        val lines = if (node.tag == "codeblock") {
            codeLines(node)
        } else {
            textContent(node).removeSuffix("\n").split('\n')
        }
        val paragraphs = lines.joinToString("") { line -> "<p>${HtmlCodec.escapeHtml(line)}</p>" }
        return "<codeblock>$paragraphs</codeblock>"
    }

    private fun normaliseTableRows(
        table: HtmlNode.Element,
        degraded: MutableSet<String>,
    ): List<String> {
        val rows = ArrayList<String>()
        fun walk(nodes: List<HtmlNode>) {
            for (n in nodes) {
                if (n !is HtmlNode.Element) continue
                if (n.tag == "tr") {
                    val cells = n.children
                        .filterIsInstance<HtmlNode.Element>()
                        .filter { it.tag == "td" || it.tag == "th" }
                        .map { c -> normaliseInline(c.children, degraded).replace("<br>", " ").trim() }
                    if (cells.any { it.isNotEmpty() }) {
                        rows.add("<p>${cells.joinToString(" | ")}</p>")
                    }
                } else {
                    walk(n.children)
                }
            }
        }
        walk(table.children)
        return rows
    }

    private fun normaliseInline(
        nodes: List<HtmlNode>,
        degraded: MutableSet<String>,
        openTags: Set<String> = emptySet(),
    ): String = nodes.joinToString("") { normaliseInlineNode(it, degraded, openTags) }

    private fun normaliseInlineNode(
        node: HtmlNode,
        degraded: MutableSet<String>,
        openTags: Set<String>,
    ): String {
        if (node is HtmlNode.Text) {
            return HtmlCodec.escapeHtml(node.text.replace(SOURCE_NEWLINE_RE, " "))
        }
        val el = node as HtmlNode.Element
        fun inner(extraTag: String? = null): String {
            val nextTags = if (extraTag != null) openTags + extraTag else openTags
            return normaliseInline(el.children, degraded, nextTags)
        }

        return when (el.tag) {
            "b", "strong" -> wrapHtmlTag("b", inner("b"), openTags)
            "i", "em" -> wrapHtmlTag("i", inner("i"), openTags)
            "u", "ins" -> wrapHtmlTag("u", inner("u"), openTags)
            "s", "del", "strike" -> wrapHtmlTag("s", inner("s"), openTags)
            "code" -> {
                val content = HtmlCodec.escapeHtml(textContent(el))
                wrapHtmlTag("code", content, openTags)
            }
            "br" -> "<br>"
            "a" -> {
                val href = safeHref(el.attrs["href"])
                if (href == null || "a" in openTags) {
                    if (href == null && !el.attrs["href"].isNullOrEmpty()) {
                        degraded.add("unsafe link")
                    }
                    inner()
                } else {
                    val body = inner("a")
                    if (body.isNotEmpty()) "<a href=\"${HtmlCodec.escapeAttr(href)}\">$body</a>" else ""
                }
            }
            PICTURE -> el.attrs.getValue("html")
            "img" -> {
                val src = safeImageSrc(el.attrs["src"])
                if (src == null) {
                    if (!el.attrs["src"].isNullOrEmpty()) {
                        degraded.add("image with an unsupported source")
                    }
                    HtmlCodec.escapeHtml(el.attrs["alt"].orEmpty())
                } else {
                    "<img src=\"${HtmlCodec.escapeAttr(src)}\"/>"
                }
            }
            "input" -> ""
            else -> inner()
        }
    }

    private fun wrapHtmlTag(name: String, inner: String, openTags: Set<String>): String {
        if (inner.isEmpty()) return ""
        if (name in openTags) return inner
        return "<$name>$inner</$name>"
    }
}
