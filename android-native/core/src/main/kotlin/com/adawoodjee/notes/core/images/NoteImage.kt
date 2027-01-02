package com.adawoodjee.notes.core.images

import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.readHtmlTagAttrs

/** How a note holds an image: an ordinary <img> whose address is the image's id. As in lib/images/imageTag.ts. */
data class NoteImage(val id: String, val alt: String, val width: Int, val height: Int)

private const val SCHEME = "notes-image:"
private const val UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
private val TAG = Regex("""<img\b[^>]*?\ssrc\s*=\s*(["'])$SCHEME($UUID)\1""", RegexOption.IGNORE_CASE)
private val ADDRESS = Regex("$SCHEME($UUID)", RegexOption.IGNORE_CASE)
private val IMG = Regex("""<img\b((?:"[^"]*"|[^">])*)>""", RegexOption.IGNORE_CASE)

fun imageTag(image: NoteImage): String =
    "<img src=\"$SCHEME${image.id}\" alt=\"${HtmlCodec.escapeAttr(image.alt)}\"" +
        " width=\"${image.width}\" height=\"${image.height}\"/>"

/** The id in an image's address, or null when the picture is from somewhere else. */
fun imageIdOf(src: String): String? = ADDRESS.matchEntire(src.trim())?.groupValues?.get(1)?.lowercase()

/** Every image a note shows. */
fun imageIdsIn(html: String): Set<String> = TAG.findAll(html).mapTo(LinkedHashSet()) { it.groupValues[2].lowercase() }

/** One `<img>` read back, or null when it isn't one of ours. */
fun noteImage(tag: String): NoteImage? {
    val source = IMG.matchEntire(tag.trim())?.groupValues?.get(1)?.trimEnd()?.removeSuffix("/") ?: return null
    val attrs = readHtmlTagAttrs(source) ?: return null
    val id = imageIdOf(attrs["src"].orEmpty()) ?: return null
    fun size(name: String) = attrs[name]?.toIntOrNull()?.coerceIn(1, 100_000) ?: 1
    return NoteImage(id, attrs["alt"].orEmpty(), size("width"), size("height"))
}
