package io.github.nitrean.stitchyaid.core.image

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A picture as plain numbers, so the picture-to-pattern steps run anywhere
 * (and can be tested without Android). [pixels] are 0xAARRGGBB.
 */
class RgbImage(val width: Int, val height: Int, val pixels: IntArray) {
    init {
        require(width > 0 && height > 0) { "Picture size must be positive" }
        require(pixels.size == width * height) { "Expected ${width * height} pixels" }
    }

    /** Cuts out part of the picture. The rectangle is in 0..1 of the width and height. */
    fun crop(rect: NormRect): RgbImage {
        val l = (rect.left * width).toInt().coerceIn(0, width - 1)
        val t = (rect.top * height).toInt().coerceIn(0, height - 1)
        val r = (rect.right * width).roundToInt().coerceIn(l + 1, width)
        val b = (rect.bottom * height).roundToInt().coerceIn(t + 1, height)
        val w = r - l
        val h = b - t
        val out = IntArray(w * h)
        for (y in 0 until h) System.arraycopy(pixels, (t + y) * width + l, out, y * w, w)
        return RgbImage(w, h, out)
    }

    /** Shrinks (or grows) to [w] x [h] by averaging, which keeps fine detail from flickering. */
    fun resize(w: Int, h: Int): RgbImage = toFloat().resize(w, h).toRgb()

    fun toFloat(): FloatImage {
        val n = pixels.size
        val r = FloatArray(n); val g = FloatArray(n); val b = FloatArray(n); val a = FloatArray(n)
        for (i in 0 until n) {
            val p = pixels[i]
            a[i] = ((p ushr 24) and 0xFF) / 255f
            r[i] = ((p shr 16) and 0xFF).toFloat()
            g[i] = ((p shr 8) and 0xFF).toFloat()
            b[i] = (p and 0xFF).toFloat()
        }
        return FloatImage(width, height, r, g, b, a)
    }
}

/** A rectangle measured in 0..1 of a picture's width and height. */
@kotlinx.serialization.Serializable
data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    fun normalized(): NormRect = NormRect(
        min(left, right).coerceIn(0f, 1f), min(top, bottom).coerceIn(0f, 1f),
        max(left, right).coerceIn(0f, 1f), max(top, bottom).coerceIn(0f, 1f),
    )
    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
}

/** Working copy of a picture: one float per channel (0..255) and alpha (0..1). */
class FloatImage(
    val width: Int,
    val height: Int,
    val r: FloatArray,
    val g: FloatArray,
    val b: FloatArray,
    val a: FloatArray,
) {
    val size: Int get() = width * height

    fun copy() = FloatImage(width, height, r.copyOf(), g.copyOf(), b.copyOf(), a.copyOf())

    fun toRgb(): RgbImage = RgbImage(width, height, IntArray(size) { i ->
        val alpha = (a[i] * 255f).roundToInt().coerceIn(0, 255)
        (alpha shl 24) or (c(r[i]) shl 16) or (c(g[i]) shl 8) or c(b[i])
    })

    /** Area-average resize: each output pixel is the average of the source pixels it covers. */
    fun resize(w: Int, h: Int): FloatImage {
        if (w == width && h == height) return copy()
        val n = w * h
        val or = FloatArray(n); val og = FloatArray(n); val ob = FloatArray(n); val oa = FloatArray(n)
        val sx = width.toFloat() / w
        val sy = height.toFloat() / h
        for (y in 0 until h) {
            val y0 = y * sy; val y1 = (y + 1) * sy
            for (x in 0 until w) {
                val x0 = x * sx; val x1 = (x + 1) * sx
                var tr = 0f; var tg = 0f; var tb = 0f; var ta = 0f; var tw = 0f
                var yy = y0.toInt()
                while (yy < y1 && yy < height) {
                    val wy = min(y1, yy + 1f) - max(y0, yy.toFloat())
                    var xx = x0.toInt()
                    while (xx < x1 && xx < width) {
                        val wx = min(x1, xx + 1f) - max(x0, xx.toFloat())
                        val wgt = wx * wy
                        val i = yy * width + xx
                        // Weight colour by alpha so see-through pixels don't darken the edges.
                        val wa = wgt * a[i]
                        tr += r[i] * wa; tg += g[i] * wa; tb += b[i] * wa
                        ta += wa; tw += wgt
                        xx++
                    }
                    yy++
                }
                val o = y * w + x
                if (ta > 0f) { or[o] = tr / ta; og[o] = tg / ta; ob[o] = tb / ta }
                oa[o] = if (tw > 0f) ta / tw else 0f
            }
        }
        return FloatImage(w, h, or, og, ob, oa)
    }

    private fun c(v: Float) = v.roundToInt().coerceIn(0, 255)
}
