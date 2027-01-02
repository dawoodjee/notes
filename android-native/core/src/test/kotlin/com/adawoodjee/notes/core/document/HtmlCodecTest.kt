package com.adawoodjee.notes.core.document

import java.io.File
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HtmlCodecTest {
    @Test
    fun `repair only crossed iOS lists on read`() {
        val path = "tests/fixtures/crossedLists.json"
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, path).exists() }
        for (case in Json.parseToJsonElement(File(root, path).readText()).jsonArray) {
            val input = case.jsonArray[0].jsonPrimitive.content
            val fixed = case.jsonArray[1].jsonPrimitive.contentOrNull
            if (fixed != null) assertNotNull(readLines(input))
            assertEquals(fixed ?: input, toEnrichedHtml(input))
            assertEquals(fixed ?: input, toEnrichedHtml(toEnrichedHtml(input)))
        }
    }


    @Test
    fun `toEnrichedHtml seeds empty note and migrates TenTap strong and em tags`() {
        assertEquals("<html>\n<h1></h1>\n</html>", toEnrichedHtml(""))
        assertEquals("<html>\n<h1></h1>\n</html>", toEnrichedHtml("   \n\t  "))

        val legacy = "<h1>Title</h1><p>Hello <strong>bold</strong> and <em>italic</em></p>"
        val migrated = toEnrichedHtml(legacy)
        assertEquals(
            "<html>\n<h1>Title</h1>\n<p>Hello <b>bold</b> and <i>italic</i></p>\n</html>",
            migrated,
        )
        // Idempotent once wrapped
        assertEquals(migrated, toEnrichedHtml(migrated))
        assertEquals(
            "<h1>Title</h1>\n<p>Hello <b>bold</b> and <i>italic</i></p>",
            stripEnrichedWrapper(migrated),
        )
    }

    @Test
    fun `readLines and writeLines roundtrip headings marks nested lists checklists blockquotes and codeblocks`() {
        val complexHtml = """
            <html>
            <h1>Shopping &amp; Tasks</h1>
            <p style="text-align: center">See <a href="https://e.com/?a=1&amp;b=2">this <b><i>link</i></b></a> and <u><s><code>code</code></s></u> 😀</p>
            <br>
            <ul>
            <li>Fruit<ul data-type="dash">
            <li>Apples</li>
            <li>Berries<ul data-indent="1">
            <li>Blueberries</li>
            </ul>
            </li>
            </ul>
            </li>
            </ul>
            <ul data-type="checkbox">
            <li checked>Buy milk</li>
            <li>Walk dog</li>
            </ul>
            <p>Between lists</p>
            <ol data-indent="2">
            <li>Skipped numbered item</li>
            </ol>
            <blockquote>
            <p>Quoted line</p>
            <br>
            <p>Second quoted line</p>
            </blockquote>
            <codeblock>
            <p>val x = 1 &lt; 2</p>
            </codeblock>
            </html>
        """.trimIndent()

        val lines = readLines(complexHtml)
        assertNotNull(lines)
        val written = writeLines(lines!!)
        assertEquals(complexHtml, written)
        assertTrue(isWellFormedHtml(written))
        val reparsed = readLines(written)
        assertNotNull(reparsed)
        assertTrue(sameLines(lines, reparsed!!))
    }

    @Test
    fun `readLines returns null for unsupported HTML tags`() {
        assertNull(readLines("<html>\n<table><tr><td>cell</td></tr></table>\n</html>"))
        assertNull(readLines("<html>\n<p>unclosed\n</html>"))
    }

    @Test
    fun `canonicalHtml normalizes non-markup entities and preserves markup entities`() {
        val ios = "<html>\n<p>Hello 😀\u00a0&lt;b&gt; &amp; &quot;friends&quot; &#39;ok&#39;</p>\n</html>"
        val android = "<html>\n<p>Hello &#128512;&#160;&lt;b&gt; &amp; &quot;friends&quot; &#39;ok&#39;</p>\n</html>"
        val androidHex = "<html>\n<p>Hello &#x1F600;&nbsp;&lt;b&gt; &amp; &quot;friends&quot; &#39;ok&#39;</p>\n</html>"

        assertEquals(canonicalHtml(ios), canonicalHtml(android))
        assertEquals(canonicalHtml(ios), canonicalHtml(androidHex))
        // Markup characters (<, >, &, ", ') must stay escaped so &lt;b&gt; never becomes <b>
        assertTrue(canonicalHtml("&#60;b&#62; &#34; &#38; &#39; &#x27;").contains("&#60;b&#62; &#34; &#38; &#39; &#x27;"))
    }

    @Test
    fun `isWellFormedHtml detects broken nesting and accepts void tags`() {
        assertTrue(isWellFormedHtml("<html>\n<h1>Title</h1>\n<p>Line<br><img src=\"x\"></p>\n</html>"))
        assertFalse(isWellFormedHtml("<h1>No wrapper</h1>"))
        assertFalse(isWellFormedHtml("<html><p>Mismatched</div></html>"))
        assertFalse(isWellFormedHtml("<html><ul><li>Unclosed</ul></html>"))
        assertFalse(isWellFormedHtml("<html></html><html></html>"))
    }

    @Test
    fun `isBlankNote parseTitleAndSnippet and toPlainText match TypeScript semantics`() {
        assertTrue(isBlankNote(""))
        assertTrue(isBlankNote("<html>\n<h1></h1>\n</html>"))
        assertTrue(isBlankNote("<html>\n<p>&nbsp;</p>\n<br>\n</html>"))
        assertFalse(isBlankNote("<html>\n<h1>Hi</h1>\n</html>"))

        assertEquals(
            TitleAndSnippet(title = "New Note", snippet = "No additional text"),
            parseTitleAndSnippet("<html>\n<h1></h1>\n</html>"),
        )
        // Entity-only whitespace line like &#160; is skipped for title
        assertEquals(
            TitleAndSnippet(title = "Real Title", snippet = "Second paragraph"),
            parseTitleAndSnippet("<html>\n<p>&#160;</p>\n<h1>Real Title</h1>\n<p>Second paragraph</p>\n</html>"),
        )

        // Abbreviations and initials do not prematurely split first-line preview
        assertEquals(
            TitleAndSnippet(
                title = "Meet Dr. J. Smith for Q3. We discussed budgets.",
                snippet = "We discussed budgets.",
            ),
            parseTitleAndSnippet("<html>\n<h1>Meet Dr. J. Smith for Q3. We discussed budgets.</h1>\n</html>"),
        )

        // Comma fallback when single sentence
        assertEquals(
            TitleAndSnippet(
                title = "Groceries, milk and eggs",
                snippet = "milk and eggs",
            ),
            parseTitleAndSnippet("<html>\n<h1>Groceries, milk and eggs</h1>\n</html>"),
        )

        // Plain text joins visible lines with double newline and decodes entities
        val body = "<html>\n<h1>Eggs &amp; Bread</h1>\n<ul>\n<li>Milk &#128512;</li>\n<li>Butter</li>\n</ul>\n</html>"
        assertEquals("Eggs & Bread\n\nMilk 😀\n\nButter", toPlainText(body))
    }

    @Test
    fun `NoteDocument roundtrips sealed TextBlock LinkCard and Image segments`() {
        val doc = NoteDocument(
            segments = listOf(
                TextBlockSegment(
                    id = "seg-text-1",
                    lines = listOf(
                        DocLine(
                            kind = "h1",
                            units = listOf("T", "i", "t", "l", "e").map { DocUnit(ch = it) },
                        ),
                    ),
                ),
                LinkCardSegment(
                    id = "seg-link-1",
                    url = "https://example.com/?x=1&y=\"2\"",
                    style = LinkCardStyle.LARGE,
                ),
                ImageSegment(
                    id = "seg-img-1",
                    attachmentId = "att-123",
                    alt = "A \"quoted\" & <escaped> caption",
                ),
                TextBlockSegment(
                    id = "seg-text-2",
                    lines = listOf(
                        DocLine(
                            kind = "p",
                            units = listOf("E", "n", "d").map { DocUnit(ch = it) },
                        ),
                    ),
                ),
            ),
        )

        val html = doc.toHtml()
        assertTrue(isWellFormedHtml(html))
        assertTrue(html.contains("<p><a href=\"https://example.com/?x=1&amp;y=&quot;2&quot;\">https://example.com/?x=1&amp;y=\"2\"</a></p>"))
        assertTrue(html.contains("<p><img src=\"att-123\" alt=\"A &quot;quoted&quot; &amp; &lt;escaped&gt; caption\"></p>"))

        val parsed = NoteDocument.fromHtml(html)
        assertTrue(parsed.segments.any { it is ImageSegment && it.attachmentId == "att-123" && it.alt == "A \"quoted\" & <escaped> caption" })
        assertEquals(html, parsed.toHtml())
    }

    // Leaving a blank note deletes it, so a picture has to count as content.
    @Test
    fun `a picture is content, and is named in the list`() {
        val img = "<img src=\"notes-image:3f0c9a52-6a1e-4c0b-9a57-0d6a1a2b3c4d\" alt=\"\" width=\"3\" height=\"2\"/>"
        val note = "<html>\n<h1></h1>\n<p>$img</p>\n</html>"
        assertFalse(HtmlCodec.isBlankNote(note))
        assertEquals("Image", HtmlCodec.parseTitleAndSnippet(note).title)
        val described = note.replace("alt=\"\"", "alt=\"Tea &amp; cake\"")
        assertEquals("Tea & cake", HtmlCodec.parseTitleAndSnippet(described).title)
        assertEquals("Tea & cake", HtmlCodec.toPlainText(described))
    }
}
