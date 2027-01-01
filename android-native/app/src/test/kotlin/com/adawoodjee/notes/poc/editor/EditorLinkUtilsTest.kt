package com.adawoodjee.notes.poc.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EditorLinkUtilsTest {

    @Test
    fun normalizeUrlAcceptsSafeSchemesAndPromotesBareHosts() {
        assertEquals("https://example.com/path?q=1", EditorLinkUtils.normalizeUrl("https://example.com/path?q=1"))
        assertEquals("http://example.com", EditorLinkUtils.normalizeUrl("  http://example.com  "))
        assertEquals("https://www.example.com/docs", EditorLinkUtils.normalizeUrl("www.example.com/docs"))
        assertEquals("https://example.com/a", EditorLinkUtils.normalizeUrl("example.com/a"))
        assertEquals("mailto:test@example.com", EditorLinkUtils.normalizeUrl("mailto:test@example.com"))
        assertEquals("tel:+15551234567", EditorLinkUtils.normalizeUrl("tel:+15551234567"))
    }

    @Test
    fun normalizeUrlRejectsUnsafeOrInvalidInputs() {
        assertNull(EditorLinkUtils.normalizeUrl(""))
        assertNull(EditorLinkUtils.normalizeUrl("   "))
        assertNull(EditorLinkUtils.normalizeUrl("javascript:alert(1)"))
        assertNull(EditorLinkUtils.normalizeUrl("data:text/html,<script>x</script>"))
        assertNull(EditorLinkUtils.normalizeUrl("file:///etc/passwd"))
        assertNull(EditorLinkUtils.normalizeUrl("content://com.example/secret"))
        assertNull(EditorLinkUtils.normalizeUrl("not a url"))
    }

    @Test
    fun findPlainUrlAtOffsetTrimsTrailingPunctuationAndKeepsBalancedParens() {
        val line = "See (https://en.wikipedia.org/wiki/Kotlin_(language))."
        val startIdx = line.indexOf("https://")
        val hit = EditorLinkUtils.findPlainUrlAtOffset(line, startIdx + 10)
        assertNotNull(hit)
        assertEquals("https://en.wikipedia.org/wiki/Kotlin_(language)", hit!!.second)
        assertEquals("https://en.wikipedia.org/wiki/Kotlin_(language)", line.substring(hit.first))

        // Trailing period and closing paren outside URL should not match
        assertNull(EditorLinkUtils.findPlainUrlAtOffset(line, line.length - 1))
        assertNull(EditorLinkUtils.findPlainUrlAtOffset(line, line.length - 2))
        assertNull(EditorLinkUtils.findPlainUrlAtOffset(line, 0))
    }

    @Test
    fun findPlainUrlAtOffsetSupportsWwwAndMailto() {
        val line = "Visit www.example.com/hi, or mailto:hi@example.com!"
        val wwwHit = EditorLinkUtils.findPlainUrlAtOffset(line, line.indexOf("example"))
        assertNotNull(wwwHit)
        assertEquals("https://www.example.com/hi", wwwHit!!.second)

        val mailHit = EditorLinkUtils.findPlainUrlAtOffset(line, line.indexOf("hi@"))
        assertNotNull(mailHit)
        assertEquals("mailto:hi@example.com", mailHit!!.second)
    }
}
