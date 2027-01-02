package com.adawoodjee.notes.poc.editor

import android.content.ClipData
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.util.LruCache
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.NoteDocument
import com.adawoodjee.notes.core.document.TextBlockSegment
import com.adawoodjee.notes.core.images.LONGEST_SIDE
import com.adawoodjee.notes.core.images.NoteImage
import com.adawoodjee.notes.core.images.imageIdsIn
import com.adawoodjee.notes.data.images.ImageCodec
import com.adawoodjee.notes.data.images.ImageStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** A picture in the text, and where it was. */
data class TappedPicture(val segmentId: String?, val at: Int, val image: NoteImage)

/** Decoded pictures for drawing, no larger than they are drawn. Main thread only. */
internal object NotePictures {
    private const val MB = 1024 * 1024
    private var store: ImageStore? = null
    private var cache = newCache(64 * MB)
    private val sizes = HashMap<String, Int>()
    private val missing = HashSet<String>()
    private val waiting = HashMap<String, MutableSet<() -> Unit>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val reading = Dispatchers.Default.limitedParallelism(2)

    private fun newCache(bytes: Int) = object : LruCache<String, Bitmap>(bytes) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    /** The editor draws up to four screens at once. If they didn't all fit here they would push each other out forever. */
    fun open(images: ImageStore, screenPixels: Int) {
        store = images
        cache = newCache(5 * 4 * screenPixels + 24 * MB)
    }

    fun cached(id: String): Bitmap? = cache.get(id)

    fun missing(id: String) = id in missing

    /** Reads it for drawing [longest] pixels long. [done] runs once, unless it is already being read for the same caller. */
    fun request(id: String, longest: Int, done: () -> Unit) {
        val from = store ?: return
        if (id in missing) return
        val wanted = longest.coerceIn(1, LONGEST_SIDE)
        if (cache.get(id) != null && (sizes[id] ?: wanted) >= wanted) return
        waiting[id]?.let { it += done; return }
        waiting[id] = mutableSetOf(done)
        scope.launch {
            val bitmap = withContext(reading) { from.read(id)?.let { ImageCodec.decode(it.bytes, wanted) }?.also(Bitmap::prepareToDraw) }
            if (bitmap == null) missing += id else {
                sizes[id] = wanted
                cache.put(id, bitmap)
            }
            waiting.remove(id)?.forEach { it() }
        }
    }

    /** A file came from another device. */
    fun arrived() = missing.clear()

    fun trim() = cache.evictAll()

    fun clear() {
        cache.evictAll()
        sizes.clear()
        missing.clear()
    }

    /** Test hook. */
    internal fun seed(id: String, bitmap: Bitmap) {
        cache.put(id, bitmap)
    }
}

/**
 * Keeps room for a picture. The editor draws it, as Android would hold on to every picture ever drawn
 * in its cached text, and to the grey box after the picture has come.
 */
internal class PictureInk(val image: NoteImage, density: Float, available: Int, word: String) : TallInk(density) {
    /** A picture's pixel counts as one dp, so a small one isn't blown up to the whole line. */
    val width = minOf(image.width * density, 480 * density, available.toFloat()).roundToInt().coerceAtLeast(1)
    override val height = (width.toFloat() * image.height / image.width).coerceIn(1f, LONGEST_SIDE * density)
    override val tall get() = true

    init {
        if (Build.VERSION.SDK_INT >= 29) contentDescription = image.alt.ifEmpty { word }
    }

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        return width
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int,
                      y: Int, bottom: Int, paint: Paint) = Unit
}

/** Copying text that has pictures in it. Other apps get the words, and our own editor reads the rest back. */
internal object PictureClip {
    fun has(text: Spanned, start: Int = 0, end: Int = text.length) =
        text.getSpans(start, end, AtomUnitSpan::class.java).any { it.image != null }

    fun write(selected: Spanned, word: String): ClipData {
        val words = SpannableStringBuilder(selected)
        for (atom in words.getSpans(0, words.length, AtomUnitSpan::class.java)) {
            words.replace(words.getSpanStart(atom), words.getSpanEnd(atom), atom.image?.run { alt.ifEmpty { word } }.orEmpty())
        }
        return ClipData.newHtmlText("", words.toString(), SpannableHtmlBridge.toHtml(selected))
    }

    /** The text with its pictures, or null when there are none of ours in it. */
    fun read(clip: ClipData): Spannable? {
        val html = (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it).htmlText } ?: return null
        if (imageIdsIn(html).isEmpty()) return null
        val lines = HtmlCodec.readLines(html) ?: NoteDocument.fromHtml(html).segments
            .filterIsInstance<TextBlockSegment>().flatMap { it.lines }
        val text = SpannableStringBuilder()
        lines.forEachIndexed { i, line ->
            if (i > 0) text.append('\n')
            for (unit in line.units) {
                if (!unit.atom) text.append(unit.ch) else {
                    val atom = AtomUnitSpan(unit.ch)
                    if (atom.image != null) text.append(OBJECT_REPLACEMENT_CHAR.toString(), atom, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        return text.takeIf { has(it) }
    }
}
