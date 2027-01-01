package com.adawoodjee.notes.poc.editor

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.util.TypedValue
import androidx.core.content.res.ResourcesCompat
import com.adawoodjee.notes.poc.R
import kotlin.math.roundToInt

/** Type sizes and line rhythm shared by the editor and its spans. */
internal object EditorType {
    const val BODY_SP = 17f
    const val LINE_ADD_DP = 5f
    const val LINE_MULTIPLIER = 1.15f

    private const val CODE_SP = 13f
    private const val INLINE_CODE_SP = 14.5f
    private const val CODE_LINE = 1.42f

    var mono: Typeface = Typeface.MONOSPACE
        private set
    private var codeTextPx = 0f

    /** Spans have no context, so the editor supplies the font before any are measured. */
    fun load(context: Context) {
        if (mono === Typeface.MONOSPACE) {
            runCatching { ResourcesCompat.getFont(context.applicationContext, R.font.sometype_mono) }
                .getOrNull()?.let { mono = it }
        }
        codeTextPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, CODE_SP, context.resources.displayMetrics)
    }

    fun codeTextPx(density: Float): Float = if (codeTextPx > 0f) codeTextPx else CODE_SP * density
    fun codeLinePx(density: Float): Int = (codeTextPx(density) * CODE_LINE).roundToInt()

    fun applyCode(paint: TextPaint, inline: Boolean) {
        // Bold and italic marks may already be on the paint.
        val style = paint.typeface?.style ?: Typeface.NORMAL
        paint.typeface = if (style == Typeface.NORMAL) mono else Typeface.create(mono, style)
        paint.textSize *= (if (inline) INLINE_CODE_SP else CODE_SP) / BODY_SP
    }

    /** Android skips line spacing on the very last line of a layout. */
    fun isLastLine(text: CharSequence, start: Int, end: Int): Boolean =
        end >= text.length && (start >= text.length || text.last() != '\n')

    /**
     * Makes the line reach exactly [above] and [below] its baseline. The editor's line
     * spacing scales with line height, which suits prose but would leave a wide band
     * under a tall card and pull code lines apart, so it is solved for here.
     */
    fun fitLine(fm: Paint.FontMetricsInt, above: Int, below: Int, density: Float, last: Boolean) {
        fm.ascent = -above
        fm.descent = if (last) below else
            ((below - LINE_ADD_DP * density - above * (LINE_MULTIPLIER - 1)) / LINE_MULTIPLIER).roundToInt()
        fm.top = fm.ascent
        fm.bottom = fm.descent
    }
}
