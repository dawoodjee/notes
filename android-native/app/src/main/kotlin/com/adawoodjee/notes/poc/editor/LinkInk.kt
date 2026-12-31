package com.adawoodjee.notes.poc.editor

import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ReplacementSpan
import com.adawoodjee.notes.poc.ui.theme.LinkStyle
import kotlin.math.roundToInt

/** Presentation only. The editable label, URL and marks remain available for undo and export. */
internal class LinkInk(
    private val style: LinkStyle,
    private val label: String,
    private val host: String,
    private val picture: Bitmap?,
    private val colors: EditorStyleColors,
    private val available: Int,
    private val subtitle: String = "",
    private val warn: Boolean = false,
) : ReplacementSpan(), android.text.style.LineHeightSpan {
    private val d = colors.density
    private val pill = style == LinkStyle.PILL
    private val wide = style == LinkStyle.SQUARE
    // Keep the existing SQUARE wire value so older clients can still render the link.
    private val gutter = if (wide || pill) 4*d else 0f
    private val cardWidth = minOf(available - 2*gutter - 8*d, 480*d)
    private val height = if (wide) cardWidth * 9/16 else 54*d
    private val gap = (5*d).roundToInt()

    private val cardAscent = -kotlin.math.ceil(height).toInt() - gap
    private var textAscent = 0
    private var textTop = 0

    private fun reserveHeight(fm: Paint.FontMetricsInt) {
        if (fm.ascent <= cardAscent) return
        textAscent = fm.ascent
        textTop = fm.top
        fm.ascent = cardAscent
        fm.top = minOf(fm.top, fm.ascent)
        fm.descent = maxOf(fm.descent, gap)
        fm.bottom = maxOf(fm.bottom, fm.descent)
    }

    // DynamicLayout can use the surrounding font metrics after a reflow. Reserve
    // space on the actual visual line, never on its wrapped neighbours.
    override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int,
                              lineHeight: Int, fm: Paint.FontMetricsInt) {
        val spanned = text as? android.text.Spanned ?: return
        if (!wide && !pill) return
        val anchor = spanned.getSpanStart(this)
        if (anchor in start until end) {
            reserveHeight(fm)
        } else if (anchor < start && fm.ascent == cardAscent && textAscent < 0) {
            // StaticLayout carries the last metrics across a wrap inside a run
            // (e.g. a space after a card). Undo only this card's extra ascent.
            if (spanned.getSpans(start, end, LinkInk::class.java).any {
                (it.wide || it.pill) && it.cardAscent == cardAscent
            }) return
            fm.ascent = textAscent
            if (fm.top == cardAscent) fm.top = textTop
        }
    }

    private fun caption(p: Paint) = TextPaint(p).apply {
        isUnderlineText = false
        isAntiAlias = true
        textSize = 14*d
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private fun width(p: Paint) = when {
        wide -> cardWidth
        pill -> (72*d + maxOf(caption(p).measureText(label), caption(p).measureText(host))).coerceAtMost(available - 2*gutter)
        else -> p.measureText(label).coerceAtMost(available.toFloat())
    }

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        // A replacement run can contribute its metrics to adjacent wrapped lines.
        // Only chooseHeight knows which visual row contains the preview.
        if (fm != null) paint.getFontMetricsInt(fm)
        return kotlin.math.ceil(width(paint) + 2*gutter).toInt().coerceAtMost(available)
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int,
                      y: Int, bottom: Int, paint: Paint) {
        val w = width(paint)
        if (!pill && !wide) {
            val p = TextPaint(paint).apply { color = colors.linkColor; isUnderlineText = true }
            canvas.drawText(TextUtils.ellipsize(label, p, w, TextUtils.TruncateAt.END).toString(), x, y.toFloat(), p)
            return
        }
        val save = canvas.save()
        canvas.translate(x + gutter, y-height)
        val p = caption(paint)
        val radius = 17*d
        val box = RectF(0f, 0f, w, height)
        canvas.clipPath(Path().apply { addRoundRect(box, radius, radius, Path.Direction.CW) })
        p.color = colors.background
        canvas.drawRect(box, p)
        val image = if (wide) box else RectF(5*d,5*d,49*d,49*d)
        val picSave = canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(image,12*d,12*d,Path.Direction.CW) })
        if (picture != null) {
            val scale = maxOf(image.width()/picture.width, image.height()/picture.height)
            val halfW = picture.width * scale / 2
            val halfH = picture.height * scale / 2
            val crop = RectF(image.centerX() - halfW, image.centerY() - halfH,
                image.centerX() + halfW, image.centerY() + halfH)
            canvas.drawBitmap(picture, null, crop, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            p.shader = LinearGradient(image.left, image.top, image.left, image.bottom,
                colors.codeBackground,
                androidx.core.graphics.ColorUtils.blendARGB(colors.codeBackground, colors.background, .5f),
                Shader.TileMode.CLAMP)
            canvas.drawRect(image,p)
            p.shader = null
            p.color = colors.linkColor
            p.alpha = 150
            p.textSize = if (wide) 32*d else 18*d
            p.textAlign = Paint.Align.CENTER
            canvas.drawText(host.take(1).uppercase(),image.centerX(),image.centerY()-(p.ascent()+p.descent())/2,p)
            p.textAlign = Paint.Align.LEFT
            p.alpha = 255
            p.textSize = 14*d
        }
        canvas.restoreToCount(picSave)
        if (wide) {
            p.shader = LinearGradient(0f,height*.48f,0f,height,Color.TRANSPARENT,0xb0000000.toInt(),Shader.TileMode.CLAMP)
            canvas.drawRect(box,p)
            p.shader = null
        }
        val left = if (wide) 11*d else 59*d
        val room = (w - left - 10*d).coerceAtLeast(0f)
        p.color = if (wide) Color.WHITE else colors.foreground
        canvas.drawText(TextUtils.ellipsize(label,p,room,TextUtils.TruncateAt.END).toString(),
            left, if (wide) height-12*d else 24*d,p)
        if (pill) {
            p.typeface = Typeface.DEFAULT
            p.textSize = 12*d
            p.color = colors.mutedForeground
            var textLeft = left
            if (warn) {
                p.color = 0xFFB98A2E.toInt()
                canvas.drawCircle(left + 2.5f*d, 36*d, 2.5f*d, p)
                p.color = colors.mutedForeground
                textLeft += 9*d
            }
            canvas.drawText(TextUtils.ellipsize(subtitle.ifEmpty { host },p,room - (textLeft - left),TextUtils.TruncateAt.END).toString(),textLeft,40*d,p)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2*d
        p.color = colors.mutedForeground
        p.alpha = 48
        canvas.drawRoundRect(box,radius,radius,p)
        canvas.restoreToCount(save)
    }
}
