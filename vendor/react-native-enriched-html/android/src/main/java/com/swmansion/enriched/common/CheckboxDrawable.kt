package com.swmansion.enriched.common

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.Drawable

class CheckboxDrawable(
  private val size: Int,
  private var color: Int,
  private var isChecked: Boolean,
) : Drawable() {
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val path = Path()

  /** Vendored: how filled the circle is, 0 to 1, while a tick grows in or out. */
  private var fill = if (isChecked) 1f else 0f

  fun update(
    checked: Boolean,
    fill: Float = if (checked) 1f else 0f,
  ) {
    this.isChecked = checked
    this.fill = fill
    invalidateSelf()
  }

  // A circle: a grey ring to do (one grey that reads on light and dark), filled with the tick cut out when done. Cutting
  // rather than painting the tick lets the note's own background show through it,
  // in either theme. The tick sits slightly below the middle, where it looks
  // centred.
  override fun draw(canvas: Canvas) {
    if (fill > 0f && fill < 1f) {
      drawState(canvas, false)
      val middle = size / 2f
      val scale = 0.4f + 0.6f * fill
      val layer = canvas.saveLayerAlpha(0f, 0f, size.toFloat(), size.toFloat(), (fill * 255).toInt())
      canvas.scale(scale, scale, middle, middle)
      drawState(canvas, true)
      canvas.restoreToCount(layer)
    } else {
      drawState(canvas, isChecked)
    }
  }

  private fun drawState(
    canvas: Canvas,
    isChecked: Boolean,
  ) {
    val side = size.toFloat()
    val saveCount = canvas.saveLayer(0f, 0f, side, side, null)

    paint.color = color

    if (isChecked) {
      paint.style = Paint.Style.FILL
      canvas.drawCircle(side / 2f, side / 2f, side / 2f, paint)

      paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
      paint.strokeWidth = side * 0.13f
      paint.style = Paint.Style.STROKE
      paint.strokeCap = Paint.Cap.ROUND
      paint.strokeJoin = Paint.Join.ROUND

      path.reset()
      path.moveTo(side * 0.27f, side * 0.52f)
      path.lineTo(side * 0.43f, side * 0.68f)
      path.lineTo(side * 0.73f, side * 0.34f)
      canvas.drawPath(path, paint)
      paint.xfermode = null
    } else {
      paint.style = Paint.Style.STROKE
      paint.strokeWidth = side * 0.1f
      paint.color = RING
      canvas.drawCircle(side / 2f, side / 2f, (side - paint.strokeWidth) / 2f, paint)
    }

    canvas.restoreToCount(saveCount)
  }

  private companion object {
    const val RING = 0xFF888B7F.toInt()
  }

  override fun setAlpha(alpha: Int) {
    paint.alpha = alpha
  }

  override fun setColorFilter(colorFilter: ColorFilter?) {
    paint.colorFilter = colorFilter
  }

  @Deprecated("Deprecated in Java")
  override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
