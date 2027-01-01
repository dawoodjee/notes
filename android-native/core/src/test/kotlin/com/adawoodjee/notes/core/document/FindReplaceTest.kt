package com.adawoodjee.notes.core.document

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FindReplaceTest {

    @Test
    fun `findMatches handles empty query non-overlapping repeats and case sensitivity`() {
        assertTrue(FindReplace.findMatches("Hello world", "").isEmpty())
        assertTrue(FindReplace.findMatches("", "world").isEmpty())

        // Non-overlapping: "aa" in "aaaa" -> [0..2, 2..4], never overlapping at 1..3
        assertEquals(
            listOf(FindMatch(0, 2), FindMatch(2, 4)),
            FindReplace.findMatches("aaaa", "aa"),
        )
        assertEquals(
            listOf(FindMatch(0, 2), FindMatch(2, 4)),
            FindReplace.findMatches("aaaaa", "aa"),
        )

        // Case-insensitive by default vs case-sensitive
        assertEquals(
            listOf(FindMatch(0, 4), FindMatch(10, 14)),
            FindReplace.findMatches("Note book note", "NOTE"),
        )
        assertEquals(
            listOf(FindMatch(0, 4)),
            FindReplace.findMatches("Note book note", "Note", caseSensitive = true),
        )
        assertTrue(
            FindReplace.findMatches("Note book note", "NOTE", caseSensitive = true).isEmpty(),
        )
    }

    @Test
    fun `stepMatch wraps forward and backward and handles empty or unset index`() {
        assertEquals(-1, FindReplace.stepMatch(current = 0, total = 0, direction = 1))
        assertEquals(-1, FindReplace.stepMatch(current = -1, total = 0, direction = -1))

        // Starting from unset (-1)
        assertEquals(0, FindReplace.stepMatch(current = -1, total = 3, direction = 1))
        assertEquals(2, FindReplace.stepMatch(current = -1, total = 3, direction = -1))

        // Wrapping forward
        assertEquals(1, FindReplace.stepMatch(current = 0, total = 3, direction = 1))
        assertEquals(2, FindReplace.stepMatch(current = 1, total = 3, direction = 1))
        assertEquals(0, FindReplace.stepMatch(current = 2, total = 3, direction = 1))

        // Wrapping backward
        assertEquals(2, FindReplace.stepMatch(current = 0, total = 3, direction = -1))
        assertEquals(1, FindReplace.stepMatch(current = 2, total = 3, direction = -1))
        assertEquals(0, FindReplace.stepMatch(current = 1, total = 3, direction = -1))
    }

    @Test
    fun `replaceInHtml never touches tag names attributes or unterminated tags`() {
        val html = """<html>
<h1>Book &amp; b</h1>
<p><b>bold</b> link <a href="https://b.example.com/bold">bold</a></p>
</html>"""

        // Replacing "b" across the whole note must NOT corrupt <b>, </b>, <br>, or href="...b..."
        val singleLetter = FindReplace.replaceInHtml(
            html = html,
            query = "b",
            replacement = "X",
            occurrence = null,
        )
        assertEquals(4, singleLetter.count) // "Book", "b", "bold", "bold"
        assertEquals(
            """<html>
<h1>Xook &amp; X</h1>
<p><b>Xold</b> link <a href="https://b.example.com/bold">Xold</a></p>
</html>""",
            singleLetter.html,
        )
        assertTrue(HtmlCodec.isWellFormedHtml(singleLetter.html))

        // Unterminated trailing tag `<span data-test="hello` must NEVER be rewritten
        val withUnterminated = "<p>hello</p><span data-label=\"hello"
        val resUnterminated = FindReplace.replaceInHtml(
            html = withUnterminated,
            query = "hello",
            replacement = "world",
            occurrence = null,
        )
        assertEquals(1, resUnterminated.count)
        assertEquals("<p>world</p><span data-label=\"hello", resUnterminated.html)
    }

    @Test
    fun `replaceInHtml escapes HTML special chars in replacement and supports single occurrence vs all`() {
        val html = "<html>\n<p>Check item, item, and item</p>\n</html>"

        // Single occurrence (0-indexed: occurrence = 1 replaces only the second match)
        val secondOnly = FindReplace.replaceInHtml(
            html = html,
            query = "item",
            replacement = "a < b & c > d",
            occurrence = 1,
        )
        assertEquals(1, secondOnly.count)
        assertEquals(
            "<html>\n<p>Check item, a &lt; b &amp; c &gt; d, and item</p>\n</html>",
            secondOnly.html,
        )
        assertTrue(HtmlCodec.isWellFormedHtml(secondOnly.html))

        // Replace all (occurrence = null)
        val allReplaced = FindReplace.replaceInHtml(
            html = html,
            query = "ITEM",
            replacement = "<tag>&",
            occurrence = null,
            caseSensitive = false,
        )
        assertEquals(3, allReplaced.count)
        assertEquals(
            "<html>\n<p>Check &lt;tag&gt;&amp;, &lt;tag&gt;&amp;, and &lt;tag&gt;&amp;</p>\n</html>",
            allReplaced.html,
        )
        assertTrue(HtmlCodec.isWellFormedHtml(allReplaced.html))

        // Matching decoded entities inside text nodes (`&amp;`, `&lt;`)
        val entityHtml = "<html>\n<p>1 &lt; 2 &amp; 3</p>\n</html>"
        val entityReplaced = FindReplace.replaceInHtml(
            html = entityHtml,
            query = "<",
            replacement = "<=",
            occurrence = 0,
        )
        assertEquals(1, entityReplaced.count)
        assertEquals("<html>\n<p>1 &lt;= 2 &amp; 3</p>\n</html>", entityReplaced.html)
    }
}
