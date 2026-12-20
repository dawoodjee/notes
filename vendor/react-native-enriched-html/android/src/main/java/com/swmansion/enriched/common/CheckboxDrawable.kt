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

  fun update(checked: Boolean) {
    this.isChecked = checked
    invalidateSelf()
  }

  // A circle: a quiet ring to do, filled with the tick cut out when done. Cutting
  // rather than painting the tick lets the note's own background show through it,
  // in either theme. The tick sits slightly below the middle, where it looks
  // centred.
  override fun draw(canvas: Canvas) {
    val side = size.toFloat()
    val saveCount = canvas.saveLayer(0f, 0f, side, side, null)

    paint.color = color

    if (isChecked) {
      paint.style = Paint.Style.FILL
      canvas.drawCircle(side / 2f, side / 2f, side / 2f, paint)

      paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
      paint.strokeWidth = side * 0.1f
      paint.style = Paint.Style.STROKE
      paint.strokeCap = Paint.Cap.ROUND
      paint.strokeJoin = Paint.Join.ROUND

      path.reset()
      path.moveTo(side * 0.29f, side * 0.54f)
      path.lineTo(side * 0.44f, side * 0.69f)
      path.lineTo(side * 0.71f, side * 0.38f)
      canvas.drawPath(path, paint)
      paint.xfermode = null
    } else {
      paint.style = Paint.Style.STROKE
      paint.strokeWidth = side * 0.08f
      paint.alpha = (paint.alpha * 0.6f).toInt()
      canvas.drawCircle(side / 2f, side / 2f, (side - paint.strokeWidth) / 2f, paint)
    }

    canvas.restoreToCount(saveCount)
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
