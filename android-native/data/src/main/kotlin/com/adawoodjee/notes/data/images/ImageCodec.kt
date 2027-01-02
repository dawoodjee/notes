package com.adawoodjee.notes.data.images

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.os.Build
import androidx.annotation.RequiresApi
import com.adawoodjee.notes.core.images.ImageFile
import com.adawoodjee.notes.core.images.LONGEST_SIDE
import com.adawoodjee.notes.core.images.MAX_FILE
import com.adawoodjee.notes.core.images.MAX_INPUT
import com.adawoodjee.notes.core.images.MAX_PIXELS
import com.adawoodjee.notes.core.images.Picture
import com.adawoodjee.notes.core.images.fitInside
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Makes pictures smaller, and draws them. Sizes and qualities are measured in dev-docs/parity-plan.md, stage 4b. */
object ImageCodec {
    private const val WEBP_QUALITY = 85

    /** Null when it is more than a picture may be. */
    fun read(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return out.toByteArray()
            out.write(buffer, 0, count)
            if (out.size() > MAX_INPUT) return null
        }
    }

    /**
     * Null when this device can't open it. New pixels are written, so nothing else from the original
     * comes along: not the place it was taken, nor the camera.
     */
    fun prepare(source: ByteArray): PreparedPicture? {
        var longest = LONGEST_SIDE
        while (longest > 0) {
            val bitmap = decode(source, longest) ?: return null
            try {
                val webp = encode(bitmap, webp())
                // Screenshots are often smaller as PNG, and stay sharp. Photos never are, and it is slow.
                val png = if (isPng(source)) encode(bitmap, Bitmap.CompressFormat.PNG) else null
                val picture = if (png != null && png.size <= webp.size) Picture("image/png", png) else Picture("image/webp", webp)
                if (picture.bytes.size + ImageFile.OVERHEAD <= MAX_FILE) return PreparedPicture(picture, bitmap.width, bitmap.height)
            } finally {
                bitmap.recycle()
            }
            longest = longest * 4 / 5
        }
        return null
    }

    fun size(source: ByteArray): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(source, 0, source.size, options)
        return if (options.outWidth > 0 && options.outHeight > 0) options.outWidth to options.outHeight else null
    }

    /** At most [longest] pixels on its longest side, the right way up. */
    fun decode(source: ByteArray, longest: Int): Bitmap? = try {
        if (source.size > MAX_INPUT) null
        else if (Build.VERSION.SDK_INT >= 28) decodeNew(source, longest)
        else decodeOld(source, longest)
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    @RequiresApi(28)
    private fun decodeNew(source: ByteArray, longest: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(source))) { decoder, info, _ ->
            require(info.size.width.toLong() * info.size.height <= MAX_PIXELS)
            val (width, height) = fitInside(info.size.width, info.size.height, longest)
            decoder.setTargetSize(width, height)
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    private fun decodeOld(source: ByteArray, longest: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(source, 0, source.size, options)
        val width = options.outWidth
        val height = options.outHeight
        if (width <= 0 || height <= 0 || width.toLong() * height > MAX_PIXELS) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = Integer.highestOneBit(maxOf(1, maxOf(width, height) / longest))
        val rough = BitmapFactory.decodeByteArray(source, 0, source.size, options) ?: return null
        val turn = Matrix()
        when (runCatching { orientation(source) }.getOrDefault(1)) {
            2 -> turn.setScale(-1f, 1f)
            3 -> turn.setRotate(180f)
            4 -> turn.setScale(1f, -1f)
            5 -> { turn.setRotate(90f); turn.postScale(-1f, 1f) }
            6 -> turn.setRotate(90f)
            7 -> { turn.setRotate(-90f); turn.postScale(-1f, 1f) }
            8 -> turn.setRotate(-90f)
        }
        val scale = minOf(1f, longest.toFloat() / maxOf(rough.width, rough.height))
        turn.postScale(scale, scale)
        if (turn.isIdentity) return rough
        return Bitmap.createBitmap(rough, 0, 0, rough.width, rough.height, turn, true).also { if (it !== rough) rough.recycle() }
    }

    /** How a JPEG says it is turned, 1 to 8. Android 8's own reader misses it in some files. */
    private fun orientation(source: ByteArray): Int {
        val data = ByteBuffer.wrap(source)
        if (data.getShort(0).toInt() != 0xffd8.toShort().toInt()) return 1
        var at = 2
        while (source[at] == 0xff.toByte() && source[at + 1] != 0xda.toByte()) {
            if (source[at + 1] == 0xe1.toByte() && data.getInt(at + 4) == 0x45786966) {
                val start = at + 10
                data.order(if (source[start] == 'I'.code.toByte()) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
                val table = start + data.getInt(start + 4)
                for (i in 0 until data.getShort(table)) {
                    val entry = table + 2 + 12 * i
                    if (data.getShort(entry).toInt() == 0x0112) return data.getShort(entry + 8).toInt()
                }
                return 1
            }
            at += 2 + (data.getShort(at + 2).toInt() and 0xffff)
        }
        return 1
    }

    @Suppress("DEPRECATION")
    private fun webp() = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP

    private fun encode(bitmap: Bitmap, format: Bitmap.CompressFormat): ByteArray {
        val out = ByteArrayOutputStream()
        check(bitmap.compress(format, if (format == Bitmap.CompressFormat.PNG) 100 else WEBP_QUALITY, out))
        return out.toByteArray()
    }

    private fun isPng(source: ByteArray) = source.size > 4 && source[0] == 0x89.toByte() && source[1] == 'P'.code.toByte()
}
