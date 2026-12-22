package cn.shiwen.study

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import cn.shiwen.core.Box
import kotlin.math.roundToInt

// Inspect only a small copy. Uniform backgrounds and repeated horizontal ink
// bands permit sizing oversized classroom lettering without editing the source.
internal data class BoardSampling(
    val scale: Double = 1.0,
    val invert: Boolean = false,
    val lines: Int = 0,
)

internal fun boardSampling(frame: Bitmap): BoardSampling {
    val ratio = minOf(1.0, 480.0 / maxOf(frame.width, frame.height))
    val w = (frame.width * ratio).roundToInt()
    val h = (frame.height * ratio).roundToInt()
    if (w < 20 || h < 12) return BoardSampling()
    val small = Bitmap.createScaledBitmap(frame, w, h, true)
    val pixels = IntArray(w * h)
    small.getPixels(pixels, 0, w, 0, 0, w, h)
    if (small !== frame) small.recycle()
    val hist = IntArray(256)
    for (i in pixels.indices) {
        val c = pixels[i]
        val value = ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10
        pixels[i] = value
        hist[value]++
    }
    var count = 0
    val median =
        hist.indices.first {
            count += hist[it]
            count >= pixels.size / 2.0
        }
    if (median in 100..155) return BoardSampling()
    val background = (maxOf(median - 28, 0)..minOf(median + 28, 255)).sumOf { hist[it] }
    if (background < pixels.size * .65) return BoardSampling()
    val invert = median < 100
    val bands = mutableListOf<Int>()
    var start = -1
    var last = -1
    for (y in 0 until h + 2) {
        var ink = 0
        if (y < h)
            for (x in 0 until w) {
                val delta = pixels[y * w + x] - median
                if ((if (invert) delta else -delta) > 64) ink++
            }
        if (ink >= maxOf(2.0, w / 200.0) && ink < w * .85) {
            if (start < 0) start = y
            last = y
        } else if (start >= 0 && y - last >= 2) {
            if (last - start >= 3) bands.add(last - start + 1)
            start = -1
        }
    }
    if (bands.isEmpty()) return BoardSampling()
    bands.sort()
    val span = bands[(bands.size - 1) / 2]
    if (span > h * .9 || bands.last() > span * 2) return BoardSampling(invert = invert)
    return BoardSampling((36.0 * ratio / span).coerceIn(.5, 2.5), invert, bands.size)
}

internal fun readVideoBoard(ctx: Context, image: Bitmap, area: Box?): String {
    val crop = Paper.crop(image, area)
    try {
        val options = boardSampling(crop)
        if (options.lines < 2 && !enoughContrast(boardPixels(crop))) return ""
        val scale = minOf(options.scale, 2400.0 / maxOf(crop.width, crop.height))
        if (scale == 1.0 && !options.invert) return LocalMedia.readText(ctx, crop, null).trim()
        val w = (crop.width * scale).roundToInt().coerceAtLeast(1)
        val h = (crop.height * scale).roundToInt().coerceAtLeast(1)
        val sample = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        return try {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            if (options.invert)
                paint.colorFilter =
                    ColorMatrixColorFilter(
                        floatArrayOf(
                            -1f,
                            0f,
                            0f,
                            0f,
                            255f,
                            0f,
                            -1f,
                            0f,
                            0f,
                            255f,
                            0f,
                            0f,
                            -1f,
                            0f,
                            255f,
                            0f,
                            0f,
                            0f,
                            1f,
                            0f,
                        ),
                    )
            Canvas(sample).drawBitmap(crop, null, Rect(0, 0, w, h), paint)
            LocalMedia.readText(ctx, sample, null).trim()
        } finally {
            sample.recycle()
        }
    } finally {
        if (crop !== image) crop.recycle()
    }
}
