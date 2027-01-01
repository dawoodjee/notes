package com.adawoodjee.notes.poc.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.adawoodjee.notes.poc.R
import com.adawoodjee.notes.core.dataio.MarkdownCodec
import com.adawoodjee.notes.poc.ui.theme.LinkStyle

/**
 * Snapshot of a link tapped inside [NotesEditText] or a [com.adawoodjee.notes.core.document.LinkCardSegment].
 * [segmentId] is null for non-text segments (such as link cards), where only Open / Copy apply.
 */
data class TappedLink(
    val segmentId: String?,
    val start: Int,
    val end: Int,
    val text: String,
    val url: String,
    val isExplicitSpan: Boolean,
    val layout: LinkStyle = LinkStyle.URL,
)

internal fun openEditorLink(context: Context, url: String) {
    val safe = EditorLinkUtils.normalizeUrl(url) ?: return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safe)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        Toast.makeText(context, R.string.link_open_failed, Toast.LENGTH_SHORT).show()
    }
}

/**
 * Pure-Kotlin URL normalization and single-paragraph plain-URL hit testing.
 */
object EditorLinkUtils {
    fun host(url: String): String = runCatching {
        java.net.URI(url).host?.removePrefix("www.") ?: url
    }.getOrDefault(url)

    private val domain = Regex("""(?i)(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,63}(?:[/?#][^\s<>"]*)?""")

    fun typedUrl(token: String): Pair<String, String>? {
        val raw = token.take(trimTrailingPunctuation(token, 0, token.length))
        if (raw.isEmpty() || raw.any { it.isWhitespace() }) return null
        val url = when {
            raw.substringBefore('/').substringBefore('?').substringBefore('#').length <= 253 &&
                domain.matches(raw) -> normalizeUrl("https://$raw")
            PLAIN_URL_RE.matches(raw) -> normalizeUrl(raw)
            else -> null
        } ?: return null
        if (url.startsWith("http", true) && runCatching { java.net.URI(url).host }.getOrNull() == null) return null
        return raw to url
    }

    private val PLAIN_URL_RE = Regex(
        """(?i)(?:https?://[^\s<>"]+)|(?:mailto:[^\s<>"]+@[^\s<>"]+)|(?:\bwww\.[^\s<>"]+\.[a-z]{2,}[^\s<>"]*)""",
    )

    private val TRAILING_PUNCT = setOf('.', ',', ';', ':', '!', '?', '\'', '"')

    /**
     * Normalizes a user-supplied or detected URL and validates it against [MarkdownCodec.safeHref].
     * Bare `www.` URLs are promoted to `https://`. Unsafe schemes (`javascript:`, `file:`, etc.)
     * and blank inputs return null.
     */
    fun normalizeUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val candidate = if (trimmed.startsWith("www.", ignoreCase = true)) {
            "https://$trimmed"
        } else {
            trimmed
        }
        val safe = MarkdownCodec.safeHref(candidate) ?: return null
        val lower = safe.lowercase()
        val hasSupportedScheme =
            lower.startsWith("http://") ||
                lower.startsWith("https://") ||
                lower.startsWith("mailto:") ||
                lower.startsWith("tel:")
        if (!hasSupportedScheme) {
            // If no scheme was provided (e.g. "example.com/path"), promote bare hostnames to https://
            // only if it looks like a domain (contains a dot and no whitespace or colon).
            if (':' !in safe && '.' in safe && safe.none { it.isWhitespace() }) {
                return MarkdownCodec.safeHref("https://$safe")
            }
            return null
        }
        return safe
    }

    /**
     * Scans a single paragraph for a plain-text URL covering [offsetInParagraph].
     * Returns the character range (within [paragraph]) and the normalized safe URL, or null.
     */
    fun findPlainUrlAtOffset(paragraph: CharSequence, offsetInParagraph: Int): Pair<IntRange, String>? {
        if (offsetInParagraph < 0 || offsetInParagraph >= paragraph.length) return null
        for (match in PLAIN_URL_RE.findAll(paragraph)) {
            val start = match.range.first
            var endExclusive = match.range.last + 1
            if (offsetInParagraph < start) break
            if (offsetInParagraph >= endExclusive) continue

            endExclusive = trimTrailingPunctuation(paragraph, start, endExclusive)
            if (offsetInParagraph !in start until endExclusive) continue

            val raw = paragraph.subSequence(start, endExclusive).toString()
            val normalized = normalizeUrl(raw) ?: continue
            return (start until endExclusive) to normalized
        }
        return null
    }

    private fun trimTrailingPunctuation(text: CharSequence, start: Int, initialEnd: Int): Int {
        var end = initialEnd
        while (end > start) {
            val last = text[end - 1]
            if (last in TRAILING_PUNCT) {
                end--
            } else if (last == ')' && countChar(text, start, end, '(') < countChar(text, start, end, ')')) {
                end--
            } else if (last == ']' && countChar(text, start, end, '[') < countChar(text, start, end, ']')) {
                end--
            } else if (last == '}' && countChar(text, start, end, '{') < countChar(text, start, end, '}')) {
                end--
            } else {
                break
            }
        }
        return end
    }

    private fun countChar(text: CharSequence, start: Int, end: Int, target: Char): Int {
        var count = 0
        for (i in start until end) {
            if (text[i] == target) count++
        }
        return count
    }
}
