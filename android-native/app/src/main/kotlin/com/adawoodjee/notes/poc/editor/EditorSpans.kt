package com.adawoodjee.notes.poc.editor

import com.adawoodjee.notes.poc.ui.theme.LinkStyle
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Editable
import android.text.Layout
import android.text.Spanned
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.text.style.CharacterStyle
import android.text.style.LeadingMarginSpan
import android.text.style.LineHeightSpan
import android.text.style.MetricAffectingSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.text.style.UpdateAppearance
import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.Mark
import com.adawoodjee.notes.core.images.NoteImage
import com.adawoodjee.notes.core.images.noteImage
import java.util.Locale
import kotlin.math.roundToInt

/** Persisted editor styles. Excludes Android's selection and IME spans. */
sealed interface DocumentStyle

internal const val LIST_INDENT_STEP_DP: Float = 24f
internal const val LIST_GUTTER_WIDTH_DP: Float = 28f
internal const val MAX_LIST_INDENT_LEVEL: Int = 8
internal const val OBJECT_REPLACEMENT_CHAR: Char = '\uFFFC'

/**
 * Ephemeral [MetricAffectingSpan] attached and immediately removed over a single paragraph range
 * ONLY when a non-metric paragraph span (list, checkbox, quote) is added, removed, or indented.
 * Never attached during ordinary typing (preserving the Expo patch 0017 fast path).
 */
class ForceRedrawSpan : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) = Unit
    override fun updateMeasureState(textPaint: TextPaint) = Unit
}

internal fun Editable.pulseForceRedraw(start: Int, end: Int) {
    val clampedStart = start.coerceIn(0, length)
    val clampedEnd = end.coerceIn(clampedStart, length)
    val pulse = ForceRedrawSpan()
    setSpan(pulse, clampedStart, clampedEnd, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    removeSpan(pulse)
}

/**
 * Heading paragraph span (`h1`..`h6`). Only applied to short heading lines.
 */
class HeadingSpan(val level: Int) : MetricAffectingSpan(), DocumentStyle {
    init {
        require(level in 1..6) { "Heading level must be in 1..6, got $level" }
    }

    private val sizeMultiplier: Float = when (level) {
        1 -> 28f / 17f
        2 -> 22f / 17f
        3 -> 18f / 17f
        4 -> 17.5f / 17f
        else -> 1.00f
    }

    override fun updateDrawState(tp: TextPaint) {
        applyHeadingPaint(tp)
    }

    override fun updateMeasureState(textPaint: TextPaint) {
        applyHeadingPaint(textPaint)
    }

    private fun applyHeadingPaint(tp: TextPaint) {
        tp.textSize *= sizeMultiplier
        tp.isFakeBoldText = true
    }
}

/**
 * Adds [extraBottomPx] vertical breathing room below the final visual line of a spanned paragraph
 * (headings or the end of a contiguous list run) WITHOUT implementing [MetricAffectingSpan] and
 * with zero impact on serialized HTML.
 */
class BlockSpacingSpan(
    val extraBottomPx: Int,
) : LineHeightSpan {
    override fun chooseHeight(
        text: CharSequence,
        start: Int,
        end: Int,
        spanstartv: Int,
        lineHeight: Int,
        fm: Paint.FontMetricsInt,
    ) {
        if (extraBottomPx <= 0 || text !is Spanned) return
        val spannedEnd = text.getSpanEnd(this)
        if (spannedEnd < 0) return
        if (start <= spannedEnd && end >= spannedEnd) {
            fm.descent += extraBottomPx
            fm.bottom += extraBottomPx
        }
    }
}

/**
 * Preserves `style="text-align: ..."` across `Spanned` <-> `DocLine` conversions.
 */
class ParagraphAlignSpan(val align: String) : AlignmentSpan, DocumentStyle {
    override fun getAlignment(): Layout.Alignment = when (align.lowercase(Locale.ROOT)) {
        "center" -> Layout.Alignment.ALIGN_CENTER
        "right", "end" -> Layout.Alignment.ALIGN_OPPOSITE
        else -> Layout.Alignment.ALIGN_NORMAL
    }
}

/**
 * Common contract for paragraph list spans (`ul`, `dash`, `ol`, `checkbox`).
 * Implementations MUST NOT implement [MetricAffectingSpan].
 */
interface ListLineSpan : DocumentStyle {
    val level: Int
    val kind: String
}

/**
 * Bullet list item span (`<ul><li>`). Implements [LeadingMarginSpan] ONLY — never [MetricAffectingSpan].
 */
class BulletListSpan(
    override val level: Int,
    val color: Int,
    val density: Float,
) : LeadingMarginSpan, ListLineSpan {

    override val kind: String = "ul"

    override fun getLeadingMargin(first: Boolean): Int =
        ((level.coerceIn(0, MAX_LIST_INDENT_LEVEL) * LIST_INDENT_STEP_DP + LIST_GUTTER_WIDTH_DP) * density).roundToInt()

    override fun drawLeadingMargin(
        c: Canvas,
        p: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout?,
    ) {
        if (!first) return
        if (text is Spanned && text.getSpanStart(this) != start) return

        val oldStyle = p.style
        val oldColor = p.color
        val oldAntiAlias = p.isAntiAlias

        p.style = Paint.Style.FILL
        p.color = color
        p.isAntiAlias = true

        val clampedLevel = level.coerceIn(0, MAX_LIST_INDENT_LEVEL)
        val cx = x + dir * ((clampedLevel * LIST_INDENT_STEP_DP + LIST_GUTTER_WIDTH_DP * 0.5f) * density)
        val cy = baseline + (p.ascent() + p.descent()) * 0.5f
        val radius = 2.6f * density
        c.drawCircle(cx, cy, radius, p)

        p.style = oldStyle
        p.color = oldColor
        p.isAntiAlias = oldAntiAlias
    }
}

/**
 * Dashed list item span (`<ul data-type="dash"><li>`). Implements [LeadingMarginSpan] ONLY.
 */
class DashListSpan(
    override val level: Int,
    val color: Int,
    val density: Float,
) : LeadingMarginSpan, ListLineSpan {

    override val kind: String = "dash"

    override fun getLeadingMargin(first: Boolean): Int =
        ((level.coerceIn(0, MAX_LIST_INDENT_LEVEL) * LIST_INDENT_STEP_DP + LIST_GUTTER_WIDTH_DP) * density).roundToInt()

    override fun drawLeadingMargin(
        c: Canvas,
        p: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout?,
    ) {
        if (!first) return
        if (text is Spanned && text.getSpanStart(this) != start) return

        val oldStyle = p.style
        val oldColor = p.color
        val oldStrokeWidth = p.strokeWidth
        val oldCap = p.strokeCap
        val oldAntiAlias = p.isAntiAlias

        p.style = Paint.Style.STROKE
        p.color = color
        p.strokeWidth = 1.75f * density
        p.strokeCap = Paint.Cap.ROUND
        p.isAntiAlias = true

        val clampedLevel = level.coerceIn(0, MAX_LIST_INDENT_LEVEL)
        val cx = x + dir * ((clampedLevel * LIST_INDENT_STEP_DP + LIST_GUTTER_WIDTH_DP * 0.5f) * density)
        val cy = baseline + (p.ascent() + p.descent()) * 0.5f
        val halfWidth = 3.5f * density
        c.drawLine(cx - halfWidth, cy, cx + halfWidth, cy, p)

        p.style = oldStyle
        p.color = oldColor
        p.strokeWidth = oldStrokeWidth
        p.strokeCap = oldCap
        p.isAntiAlias = oldAntiAlias
    }
}

/**
 * Numbered list item span (`<ol><li>`). Implements [LeadingMarginSpan] ONLY.
 */
class NumberedListSpan(
    override val level: Int,
    val number: Int,
    val color: Int,
    val density: Float,
) : LeadingMarginSpan, ListLineSpan {

    override val kind: String = "ol"

    override fun getLeadingMargin(first: Boolean): Int =
        ((level.coerceIn(0, MAX_LIST_INDENT_LEVEL) * LIST_INDENT_STEP_DP + LIST_GUTTER_WIDTH_DP) * density).roundToInt()

    override fun drawLeadingMargin(
        c: Canvas,
        p: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout?,
    ) {
        if (!first) return
        if (text is Spanned && text.getSpanStart(this) != start) return

        val oldStyle = p.style
        val oldColor = p.color
        val oldAlign = p.textAlign
        val oldAntiAlias = p.isAntiAlias

        p.style = Paint.Style.FILL
        p.color = color
        p.isAntiAlias = true
        p.textAlign = if (dir >= 0) Paint.Align.RIGHT else Paint.Align.LEFT

        val clampedLevel = level.coerceIn(0, MAX_LIST_INDENT_LEVEL)
        val labelRight = x + dir * ((clampedLevel * LIST_INDENT_STEP_DP + LIST_GUTTER_WIDTH_DP - 6f) * density)
        c.drawText("$number.", labelRight, baseline.toFloat(), p)

        p.style = oldStyle
        p.color = oldColor
        p.textAlign = oldAlign
        p.isAntiAlias = oldAntiAlias
    }
}

/**
 * Interactive circular checkbox list span (`<ul data-type="checkbox"><li [checked]>`).
 * Implements [LeadingMarginSpan] ONLY — never [MetricAffectingSpan].
 * Uses direct hardware-accelerated stroke in [checkCutoutColor] without software layer overhead.
 */
class CheckboxListSpan(
    override val level: Int,
    var checked: Boolean,
    val strokeColor: Int,
    val fillColor: Int,
    val checkCutoutColor: Int,
    val density: Float,
    var animProgress: Float = if (checked) 1f else 0f,
) : CharacterStyle(), UpdateAppearance, LeadingMarginSpan, ListLineSpan {

    override fun updateDrawState(tp: TextPaint) {
        // Completion is derived from the checkbox, independent of explicit strike formatting.
        if (checked) tp.isStrikeThruText = true
    }

    override val kind: String = "checkbox"

    private val tickPath: Path = Path()

    override fun getLeadingMargin(first: Boolean): Int =
        ((level.coerceIn(0, MAX_LIST_INDENT_LEVEL) * LIST_INDENT_STEP_DP + LIST_GUTTER_WIDTH_DP) * density).roundToInt()

    override fun drawLeadingMargin(
        c: Canvas,
        p: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout?,
    ) {
        if (!first) return
        if (text is Spanned && text.getSpanStart(this) != start) return

        val oldStyle = p.style
        val oldColor = p.color
        val oldStrokeWidth = p.strokeWidth
        val oldCap = p.strokeCap
        val oldJoin = p.strokeJoin
        val oldAntiAlias = p.isAntiAlias

        p.isAntiAlias = true
        val progress = animProgress.coerceIn(0f, 1f)
        val clampedLevel = level.coerceIn(0, MAX_LIST_INDENT_LEVEL)
        val cx = x + dir * ((clampedLevel * LIST_INDENT_STEP_DP + LIST_GUTTER_WIDTH_DP * 0.5f) * density)
        val cy = baseline + (p.ascent() + p.descent()) * 0.5f
        val radius = 8.5f * density

        if (progress < 1f) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.75f * density
            p.color = strokeColor
            c.drawCircle(cx, cy, radius, p)
        }

        if (progress > 0f) {
            val fillAlpha = (Color.alpha(fillColor) * progress).roundToInt().coerceIn(0, 255)
            val animatedFill = (fillColor and 0x00FFFFFF) or (fillAlpha shl 24)
            val scaledRadius = radius * (0.86f + 0.14f * progress)

            p.style = Paint.Style.FILL
            p.color = animatedFill
            c.drawCircle(cx, cy, scaledRadius, p)

            // Crisp tick cutout rendered directly in background/cutout ink (hardware-accelerated safe)
            val x1 = cx - radius * 0.42f
            val y1 = cy + radius * 0.02f
            val x2 = cx - radius * 0.10f
            val y2 = cy + radius * 0.34f
            val x3 = cx + radius * 0.46f
            val y3 = cy - radius * 0.30f

            tickPath.reset()
            tickPath.moveTo(x1, y1)
            if (progress <= 0.42f) {
                val segT = (progress / 0.42f).coerceIn(0f, 1f)
                tickPath.lineTo(x1 + (x2 - x1) * segT, y1 + (y2 - y1) * segT)
            } else {
                tickPath.lineTo(x2, y2)
                val segT = ((progress - 0.42f) / 0.58f).coerceIn(0f, 1f)
                tickPath.lineTo(x2 + (x3 - x2) * segT, y2 + (y3 - y2) * segT)
            }

            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.0f * density
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            p.color = checkCutoutColor
            c.drawPath(tickPath, p)
        }

        p.style = oldStyle
        p.color = oldColor
        p.strokeWidth = oldStrokeWidth
        p.strokeCap = oldCap
        p.strokeJoin = oldJoin
        p.isAntiAlias = oldAntiAlias
    }

    /**
     * Hit-tests whether a touch at layout-relative [x] within `[lineTop, lineBottom]`
     * lands inside this checkbox's 40dp gutter target.
     */
    fun hitTestCheckbox(x: Float, lineTop: Int, lineBottom: Int, density: Float): Boolean {
        if (lineBottom < lineTop) return false
        val clampedLevel = level.coerceIn(0, MAX_LIST_INDENT_LEVEL)
        val centerX = (clampedLevel * LIST_INDENT_STEP_DP + LIST_GUTTER_WIDTH_DP * 0.5f) * density
        val hitHalfWidth = 20f * density
        return x >= (centerX - hitHalfWidth) && x <= (centerX + hitHalfWidth)
    }
}

/**
 * Blockquote paragraph span (`<blockquote><p>`).
 * Extends [CharacterStyle] and implements [LeadingMarginSpan] + [UpdateAppearance] ONLY —
 * NEVER [MetricAffectingSpan]!
 */
class QuoteSpan(
    val barColor: Int,
    val textColor: Int,
    val density: Float,
) : CharacterStyle(), LeadingMarginSpan, UpdateAppearance, DocumentStyle {

    private val barRect = RectF()
    private val barPath = Path()
    private val barRadii = FloatArray(8)

    override fun getLeadingMargin(first: Boolean): Int = (16f * density).roundToInt()

    override fun drawLeadingMargin(
        c: Canvas,
        p: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout?,
    ) {
        val oldStyle = p.style
        val oldColor = p.color
        val oldAntiAlias = p.isAntiAlias

        p.style = Paint.Style.FILL
        p.color = barColor
        p.isAntiAlias = true

        val barWidth = 3f * density
        val barOffset = 2f * density
        val left = if (dir >= 0) x + barOffset else x - barOffset - barWidth
        val right = left + barWidth
        // One continuous bar per quote block: inset and round only its outer ends,
        // never the seams between wrapped lines or consecutive quote paragraphs.
        val (blockFirst, blockLast) = (text as? Spanned)?.blockEdges(this, start, end, QuoteSpan::class.java)
            ?: (true to true)
        val radius = barWidth * 0.5f
        barRect.set(left, if (blockFirst) top + 1f * density else top.toFloat(),
            right, if (blockLast) bottom - 1f * density else bottom.toFloat())
        barRadii.fill(0f)
        if (blockFirst) { barRadii[0] = radius; barRadii[1] = radius; barRadii[2] = radius; barRadii[3] = radius }
        if (blockLast) { barRadii[4] = radius; barRadii[5] = radius; barRadii[6] = radius; barRadii[7] = radius }
        barPath.reset()
        barPath.addRoundRect(barRect, barRadii, Path.Direction.CW)
        c.drawPath(barPath, p)

        p.style = oldStyle
        p.color = oldColor
        p.isAntiAlias = oldAntiAlias
    }

    override fun updateDrawState(tp: TextPaint) {
        tp.color = textColor
    }
}

/**
 * Whether the visual line [start, end) is the first/last of the contiguous block of
 * [type] spans containing [span]. Consecutive paragraphs keep their own spans, so a
 * neighbouring span across the newline continues the block.
 */
internal fun Spanned.blockEdges(span: Any, start: Int, end: Int, type: Class<*>): Pair<Boolean, Boolean> {
    val s = getSpanStart(span)
    val e = getSpanEnd(span)
    if (s < 0 || e < 0) return true to true
    val prevContinues = s > 0 && this[s - 1] == '\n' &&
        getSpans(maxOf(0, s - 2), s, type).any { it !== span }
    val nextContinues = e < length && this[e] == '\n' &&
        getSpans(e + 1, minOf(length, e + 3), type).any { it !== span }
    return (start <= s && !prevContinues) to (end >= e && !nextContinues)
}

/**
 * Code block paragraph rhythm (`<codeblock><p>`), paired with [CodeBlockMonoSpan]. The panel
 * behind it is drawn by [NotesEditText]: Android skips span backgrounds on blank paragraphs,
 * which would cut a block in two at every empty line.
 */
class CodeBlockSpan(
    val bgColor: Int,
    val density: Float,
) : LineHeightSpan, LeadingMarginSpan, DocumentStyle {
    private val padV = (13f * density).roundToInt()

    /** The panel ends where the text around it does, so the code sits in from its edge. */
    override fun getLeadingMargin(first: Boolean): Int = (12f * density).roundToInt()

    // The editor draws the whole panel at once.
    override fun drawLeadingMargin(c: Canvas, p: Paint, x: Int, dir: Int, top: Int, baseline: Int, bottom: Int,
                                   text: CharSequence, start: Int, end: Int, first: Boolean, layout: Layout?) = Unit

    override fun chooseHeight(
        text: CharSequence,
        start: Int,
        end: Int,
        spanstartv: Int,
        lineHeight: Int,
        fm: Paint.FontMetricsInt,
    ) {
        val spanned = text as? Spanned ?: return
        // An empty paragraph's span also touches the end of the line before it.
        if (start < end && spanned.getSpanStart(this) >= end) return
        val (blockFirst, blockLast) = spanned.blockEdges(this, start, end, CodeBlockSpan::class.java)
        val size = EditorType.codeTextPx(density)
        val line = EditorType.codeLinePx(density)
        var above = (size * 0.84f).roundToInt()
        var below = line - above
        // Measured to the capitals above and the baseline below, so both gaps look equal.
        if (blockFirst) above = (size * CAP_HEIGHT).roundToInt() + padV
        if (blockLast) below = padV
        // A link card inside code keeps the room it reserved.
        if (spanned.getSpans(start, end, LinkInk::class.java).isNotEmpty()) above = maxOf(above, -fm.ascent)
        EditorType.fitLine(fm, above, below, density, EditorType.isLastLine(text, start, end))
    }

    private companion object {
        const val CAP_HEIGHT = 0.7f
    }
}

/**
 * Monospace typeface companion span applied exclusively to `<codeblock>` paragraphs so
 * [SpannableHtmlBridge.toDocLines] distinguishes block code from inline [InlineCodeSpan].
 */
class CodeBlockMonoSpan : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) = EditorType.applyCode(tp, inline = false)
    override fun updateMeasureState(textPaint: TextPaint) = EditorType.applyCode(textPaint, inline = false)
}

/**
 * Roundtrippable inline mark contract mapping Android spans back to `:core` [Mark] values.
 */
interface InlineMarkSpan : DocumentStyle {
    fun toMark(): Mark
}

class BoldMarkSpan(
    val sourceMark: Mark? = null,
) : StyleSpan(Typeface.BOLD), InlineMarkSpan {
    override fun toMark(): Mark = sourceMark ?: Mark(tag = "b", key = "", open = "<b>")
}

class ItalicMarkSpan(
    val sourceMark: Mark? = null,
) : StyleSpan(Typeface.ITALIC), InlineMarkSpan {
    override fun toMark(): Mark = sourceMark ?: Mark(tag = "i", key = "", open = "<i>")
}

class UnderlineMarkSpan(
    val sourceMark: Mark? = null,
) : UnderlineSpan(), InlineMarkSpan {
    override fun toMark(): Mark = sourceMark ?: Mark(tag = "u", key = "", open = "<u>")
}

/**
 * Strikethrough span that BOTH draws the strike line AND dims text ink to 68% alpha (Expo patch 0016).
 */
class StrikethroughInkSpan(
    val inkColorWithAlpha: Int,
    val sourceMark: Mark? = null,
) : CharacterStyle(), UpdateAppearance, InlineMarkSpan {

    override fun updateDrawState(tp: TextPaint) {
        tp.isStrikeThruText = true
        tp.color = inkColorWithAlpha
    }

    override fun toMark(): Mark = sourceMark ?: Mark(tag = "s", key = "", open = "<s>")

    companion object {
        const val STRIKE_ALPHA_FACTOR: Float = 0.68f

        fun withStrikeAlpha(baseColor: Int): Int {
            val baseAlpha = Color.alpha(baseColor)
            val targetAlpha = (baseAlpha * STRIKE_ALPHA_FACTOR).roundToInt().coerceIn(0, 255)
            return (baseColor and 0x00FFFFFF) or (targetAlpha shl 24)
        }
    }
}

class InlineCodeSpan(
    val bgColor: Int,
    val sourceMark: Mark? = null,
) : MetricAffectingSpan(), InlineMarkSpan {

    override fun updateDrawState(tp: TextPaint) {
        applyCodePaint(tp)
        // Background pill is drawn centered with rounded corners by NotesEditText.onDraw.
    }

    override fun updateMeasureState(textPaint: TextPaint) {
        applyCodePaint(textPaint)
    }

    private fun applyCodePaint(tp: TextPaint) = EditorType.applyCode(tp, inline = true)

    override fun toMark(): Mark = sourceMark ?: Mark(tag = "code", key = "", open = "<code>")
}

class HighlightMarkSpan(
    val bgColor: Int,
    val textColor: Int? = null,
    val sourceMark: Mark? = null,
) : CharacterStyle(), UpdateAppearance, InlineMarkSpan {

    override fun updateDrawState(tp: TextPaint) {
        if (textColor != null) {
            tp.color = textColor
        }
    }

    override fun toMark(): Mark {
        sourceMark?.let { return it }
        if (textColor != null) {
            HighlightPalette.hueOfArgb(textColor)?.let { hue ->
                val (_, expectedBg) = HighlightPalette.styleColors(hue)
                if (bgColor == expectedBg) {
                    return HighlightPalette.toMark(hue)
                }
            }
        }
        val bgHex = HighlightPalette.argbToCssHex(bgColor)
        val declarations = ArrayList<String>(2)
        val keyDeclarations = ArrayList<String>(2)
        if (textColor != null) {
            val fgHex = HighlightPalette.argbToCssHex(textColor)
            declarations.add("color: $fgHex")
            keyDeclarations.add("color:${fgHex.lowercase(Locale.ROOT)}")
        }
        declarations.add("background-color: $bgHex")
        keyDeclarations.add("background-color:${bgHex.lowercase(Locale.ROOT)}")
        keyDeclarations.sort()
        val styleAttr = declarations.joinToString("; ")
        val key = "style=${keyDeclarations.joinToString(";")}"
        return Mark(
            tag = "span",
            key = key,
            open = "<span style=\"${HtmlCodec.escapeAttr(styleAttr)}\">",
        )
    }
}

class LinkMarkSpan(
    val url: String,
    val linkColor: Int,
    val sourceMark: Mark? = null,
) : CharacterStyle(), UpdateAppearance, InlineMarkSpan {

    private companion object {
        val layoutAttr = Regex("""\sdata-notes-layout="([^"]*)"""")
    }

    val layout: LinkStyle = sourceMark?.open?.let { layoutAttr.find(it)?.groupValues?.get(1) }
        ?.let { value -> LinkStyle.entries.firstOrNull { it.name.equals(value, true) } } ?: LinkStyle.TITLE

    internal fun edited(address: String = url, preview: LinkPreview? = null): LinkMarkSpan {
        var open = toMark().open
        if (address != url) {
            open = Regex("""\shref="[^"]*"""").replace(open) { " href=\"" + HtmlCodec.escapeAttr(address) + "\"" }
        }
        for ((name, value) in listOf("title" to preview?.title, "image" to preview?.imageUrl)) {
            if (address == url && value.isNullOrBlank()) continue
            open = Regex("""\sdata-notes-$name="[^"]*"""").replace(open, "")
            if (!value.isNullOrBlank()) open = open.dropLast(1) + " data-notes-$name=\"" + HtmlCodec.escapeAttr(value) + "\">"
        }
        val mark = HtmlCodec.readLines(HtmlCodec.wrapBody("<p>"+open+"x</a></p>\n"))
            ?.firstOrNull()?.units?.firstOrNull()?.marks?.firstOrNull()
        return LinkMarkSpan(address, linkColor, mark)
    }

    fun styled(style: LinkStyle): LinkMarkSpan {
        val open = layoutAttr.replace(toMark().open, "").dropLast(1) +
            " data-notes-layout=\""+style.name.lowercase()+"\">"
        val mark = HtmlCodec.readLines(HtmlCodec.wrapBody("<p>"+open+"x</a></p>\n"))
            ?.firstOrNull()?.units?.firstOrNull()?.marks?.firstOrNull()
            ?: return this
        return LinkMarkSpan(url, linkColor, mark)
    }

    override fun updateDrawState(tp: TextPaint) {
        tp.color = linkColor
        tp.isUnderlineText = true
    }

    // Always the same one: the bridge tells two equal links apart by it.
    private val mark = sourceMark ?: Mark(
        tag = "a",
        key = "href=$url",
        open = "<a href=\"${HtmlCodec.escapeAttr(url)}\">",
    )

    override fun toMark(): Mark = mark
}

/**
 * Preserves inline void/atom HTML tokens (`<br>`, `<img ...>`) attached to [OBJECT_REPLACEMENT_CHAR]
 * inside a paragraph line so `Spanned` <-> `DocLine` roundtrips losslessly.
 */
class AtomUnitSpan(
    val rawHtml: String,
) : DocumentStyle {
    /** One of our own pictures, or null for anything else. */
    internal val image: NoteImage? by lazy { noteImage(rawHtml) }
}


/** The atom occupies a single cursor position and the rule uses the actual text column. */
internal class RuleInk(private val density: Float, private val ink: Int, var textWidth: Int = 0) : android.text.style.ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?) =
        (12 * density).roundToInt()

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float,
                      top: Int, y: Int, bottom: Int, paint: Paint) {
        val right = if (textWidth > 0) textWidth.toFloat() else canvas.clipBounds.right.toFloat()
        val inset = 14 * density
        val mid = (top + bottom) * .5f
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            alpha = 95
            strokeWidth = density
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(x + inset, mid, right - inset, mid, line)
    }
}
