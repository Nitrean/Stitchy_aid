package io.github.nitrean.stitchyaid.core.scan

import io.github.nitrean.stitchyaid.core.image.RgbImage
import kotlin.math.floor
import kotlinx.serialization.Serializable

/** A point measured in 0..1 of a picture's width and height. */
@Serializable
data class Pt(val x: Float, val y: Float)

/** The four corners of the chart in a picture, in 0..1 of its width and height. */
@Serializable
data class Quad(val topLeft: Pt, val topRight: Pt, val bottomRight: Pt, val bottomLeft: Pt) {
    val corners: List<Pt> get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun with(index: Int, p: Pt): Quad = when (index) {
        0 -> copy(topLeft = p)
        1 -> copy(topRight = p)
        2 -> copy(bottomRight = p)
        else -> copy(bottomLeft = p)
    }

    companion object {
        fun inset(margin: Float) = Quad(Pt(margin, margin), Pt(1 - margin, margin), Pt(1 - margin, 1 - margin), Pt(margin, 1 - margin))
    }
}

/**
 * Straightens a photographed page: maps the unit square onto any four-sided shape
 * (a perspective transform), so a chart photographed at an angle comes out square.
 */
class Homography private constructor(private val m: DoubleArray) {
    /** Where the point (u, v) of the unit square lands. */
    fun map(u: Double, v: Double, out: DoubleArray) {
        val w = m[6] * u + m[7] * v + 1.0
        out[0] = (m[0] * u + m[1] * v + m[2]) / w
        out[1] = (m[3] * u + m[4] * v + m[5]) / w
    }

    companion object {
        /** Corners in order top-left, top-right, bottom-right, bottom-left, in pixels. */
        fun squareToQuad(x: DoubleArray, y: DoubleArray): Homography {
            val dx1 = x[1] - x[2]; val dx2 = x[3] - x[2]; val dx3 = x[0] - x[1] + x[2] - x[3]
            val dy1 = y[1] - y[2]; val dy2 = y[3] - y[2]; val dy3 = y[0] - y[1] + y[2] - y[3]
            val det = dx1 * dy2 - dx2 * dy1
            val g = if (det == 0.0) 0.0 else (dx3 * dy2 - dx2 * dy3) / det
            val h = if (det == 0.0) 0.0 else (dx1 * dy3 - dx3 * dy1) / det
            return Homography(doubleArrayOf(
                x[1] - x[0] + g * x[1], x[3] - x[0] + h * x[3], x[0],
                y[1] - y[0] + g * y[1], y[3] - y[0] + h * y[3], y[0],
                g, h,
            ))
        }
    }
}

object Warp {
    /** Cuts the [quad] out of [src] and straightens it into a [w] x [h] picture. */
    fun rectify(src: RgbImage, quad: Quad, w: Int, h: Int): RgbImage {
        val c = quad.corners
        val xs = DoubleArray(4) { c[it].x.toDouble() * src.width }
        val ys = DoubleArray(4) { c[it].y.toDouble() * src.height }
        val hm = Homography.squareToQuad(xs, ys)
        val out = IntArray(w * h)
        val p = DoubleArray(2)
        // When the output is much smaller than the source area, average a few samples per pixel.
        val srcW = maxOf(dist(xs[0], ys[0], xs[1], ys[1]), dist(xs[3], ys[3], xs[2], ys[2]))
        val srcH = maxOf(dist(xs[0], ys[0], xs[3], ys[3]), dist(xs[1], ys[1], xs[2], ys[2]))
        val ss = (maxOf(srcW / w, srcH / h)).toInt().coerceIn(1, 3)
        for (yy in 0 until h) {
            for (xx in 0 until w) {
                var r = 0; var g = 0; var b = 0
                for (sy in 0 until ss) for (sx in 0 until ss) {
                    hm.map((xx + (sx + 0.5) / ss) / w, (yy + (sy + 0.5) / ss) / h, p)
                    val s = bilinear(src, p[0] - 0.5, p[1] - 0.5)
                    r += (s shr 16) and 0xFF; g += (s shr 8) and 0xFF; b += s and 0xFF
                }
                val n = ss * ss
                out[yy * w + xx] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        return RgbImage(w, h, out)
    }

    private fun dist(x1: Double, y1: Double, x2: Double, y2: Double) = kotlin.math.hypot(x2 - x1, y2 - y1)

    private fun bilinear(img: RgbImage, x: Double, y: Double): Int {
        val x0 = floor(x).toInt(); val y0 = floor(y).toInt()
        val fx = x - x0; val fy = y - y0
        fun px(xx: Int, yy: Int) = img.pixels[yy.coerceIn(0, img.height - 1) * img.width + xx.coerceIn(0, img.width - 1)]
        val a = px(x0, y0); val b = px(x0 + 1, y0); val c = px(x0, y0 + 1); val d = px(x0 + 1, y0 + 1)
        fun ch(shift: Int): Int {
            val top = ((a shr shift) and 0xFF) * (1 - fx) + ((b shr shift) and 0xFF) * fx
            val bot = ((c shr shift) and 0xFF) * (1 - fx) + ((d shr shift) and 0xFF) * fx
            return (top * (1 - fy) + bot * fy).toInt().coerceIn(0, 255)
        }
        return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Combines several straightened photos of the same chart: the middle value of each pixel wins, so glare and shadows in one photo drop out. */
    fun median(images: List<RgbImage>): RgbImage {
        require(images.isNotEmpty())
        if (images.size == 1) return images[0]
        val w = images[0].width; val h = images[0].height
        require(images.all { it.width == w && it.height == h })
        val n = images.size
        val tmp = IntArray(n)
        val out = IntArray(w * h)
        for (i in 0 until w * h) {
            var rgb = 0xFF shl 24
            for (shift in intArrayOf(16, 8, 0)) {
                for (k in 0 until n) tmp[k] = (images[k].pixels[i] shr shift) and 0xFF
                tmp.sort()
                val v = if (n % 2 == 1) tmp[n / 2] else (tmp[n / 2 - 1] + tmp[n / 2]) / 2
                rgb = rgb or (v shl shift)
            }
            out[i] = rgb
        }
        return RgbImage(w, h, out)
    }
}
