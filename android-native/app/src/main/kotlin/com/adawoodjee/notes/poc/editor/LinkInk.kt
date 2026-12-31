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
) : ReplacementSpan() {
    private val d = colors.density
    private val pill = style == LinkStyle.PILL
    private val square = style == LinkStyle.SQUARE
    private val height = if (square) minOf(available.toFloat(), 140*d) else 54*d
    private fun caption(p: Paint) = TextPaint(p).apply {
        isUnderlineText = false
        isAntiAlias = true
        textSize = 14*d
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private fun width(p: Paint) = when {
        square -> height
        pill -> (72*d + maxOf(caption(p).measureText(label), caption(p).measureText(host))).coerceAtMost(available.toFloat())
        else -> p.measureText(label).coerceAtMost(available.toFloat())
    }

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null && (pill || square)) {
            fm.ascent = -(height + 4*d).roundToInt()
            fm.top = fm.ascent
            fm.descent = (4*d).roundToInt()
            fm.bottom = fm.descent
        }
        return kotlin.math.ceil(width(paint)).toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int,
                      y: Int, bottom: Int, paint: Paint) {
        val w = width(paint)
        if (!pill && !square) {
            val p = TextPaint(paint).apply { color = colors.linkColor; isUnderlineText = true }
            canvas.drawText(TextUtils.ellipsize(label, p, w, TextUtils.TruncateAt.END).toString(), x, y.toFloat(), p)
            return
        }
        val save = canvas.save()
        canvas.translate(x, y-height)
        val p = caption(paint)
        val radius = 17*d
        val box = RectF(0f, 0f, w, height)
        canvas.clipPath(Path().apply { addRoundRect(box, radius, radius, Path.Direction.CW) })
        p.color = colors.background
        canvas.drawRect(box, p)
        val image = if (square) box else RectF(5*d,5*d,49*d,49*d)
        val picSave = canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(image,12*d,12*d,Path.Direction.CW) })
        if (picture != null) {
            val n = minOf(picture.width, picture.height)
            val l = (picture.width - n)/2
            val t = (picture.height - n)/2
            canvas.drawBitmap(picture, Rect(l,t,l+n,t+n), image, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            p.color = colors.codeBackground
            canvas.drawRect(image,p)
            p.color = colors.mutedForeground
            p.textSize = if (square) 32*d else 18*d
            p.textAlign = Paint.Align.CENTER
            canvas.drawText(host.take(1).uppercase(),image.centerX(),image.centerY()-(p.ascent()+p.descent())/2,p)
            p.textAlign = Paint.Align.LEFT
            p.textSize = 14*d
        }
        canvas.restoreToCount(picSave)
        if (square) {
            p.shader = LinearGradient(0f,height*.48f,0f,height,Color.TRANSPARENT,0xb0000000.toInt(),Shader.TileMode.CLAMP)
            canvas.drawRect(box,p)
            p.shader = null
        }
        val left = if (square) 11*d else 59*d
        val room = (w - left - 10*d).coerceAtLeast(0f)
        p.color = if (square) Color.WHITE else colors.foreground
        canvas.drawText(TextUtils.ellipsize(label,p,room,TextUtils.TruncateAt.END).toString(),
            left, if (square) height-12*d else 24*d,p)
        if (pill) {
            p.typeface = Typeface.DEFAULT
            p.textSize = 12*d
            p.color = colors.mutedForeground
            canvas.drawText(TextUtils.ellipsize(host,p,room,TextUtils.TruncateAt.END).toString(),left,40*d,p)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2*d
        p.color = colors.mutedForeground
        p.alpha = 48
        canvas.drawRoundRect(box,radius,radius,p)
        canvas.restoreToCount(save)
    }
}
