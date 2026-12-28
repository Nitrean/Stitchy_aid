package io.github.nitrean.stitchyaid.core.scan

import io.github.nitrean.stitchyaid.core.image.RgbImage
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.serialization.Serializable

/**
 * Colour fixes for a photo of a chart. Cameras tint paper yellow or blue and
 * make colours duller or brighter; these settings undo that.
 */
@Serializable
data class ColourSettings(
    /** 0..1: how strongly the paper is made white (this also takes out most colour tint). */
    val cleanPaper: Float = 0.8f,
    /** -180..180 degrees: turns every colour around the colour wheel. */
    val hue: Float = 0f,
    /** -1..1: duller to stronger colours. */
    val saturation: Float = 0f,
    /** -1..1: darker to lighter. */
    val brightness: Float = 0f,
    /** Colour wheel: the direction (degrees) of the tint to take out of the photo. */
    val castHue: Float = 0f,
    /** Colour wheel: how much of that tint to take out, 0..1. */
    val castAmount: Float = 0f,
) {
    val isNeutral: Boolean get() = cleanPaper == 0f && hue == 0f && saturation == 0f && brightness == 0f && castAmount == 0f
}

object ColourFix {
    fun apply(img: RgbImage, s: ColourSettings): RgbImage {
        if (s.isNeutral) return img
        val px = img.pixels
        // Paper colour: the average of the brightest tenth of the picture.
        val lum = IntArray(px.size) { ChartFinder.luma(px[it]) }
        val cut = ChartFinder.percentile(lum, 0.9)
        var pr = 0L; var pg = 0L; var pb = 0L; var pn = 0L
        for (i in px.indices) if (lum[i] >= cut) {
            pr += (px[i] shr 16) and 0xFF; pg += (px[i] shr 8) and 0xFF; pb += px[i] and 0xFF; pn++
        }
        val n = max(1L, pn).toFloat()
        fun gain(sum: Long) = 1f + (255f / max(40f, sum / n) - 1f) * s.cleanPaper
        var gr = gain(pr); var gg = gain(pg); var gb = gain(pb)

        // Colour wheel: take out a tint by turning down the channels it is made of.
        if (s.castAmount > 0f) {
            val t = hueToRgb(s.castHue)
            val avg = (t[0] + t[1] + t[2]) / 3f
            val k = 0.6f * s.castAmount
            gr *= 1f - k * (t[0] - avg); gg *= 1f - k * (t[1] - avg); gb *= 1f - k * (t[2] - avg)
        }
        val sat = 1f + s.saturation
        val bright = 90f * s.brightness
        val a = Math.toRadians(s.hue.toDouble())
        val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
        val out = IntArray(px.size)
        for (i in px.indices) {
            var r = ((px[i] shr 16) and 0xFF) * gr
            var g = ((px[i] shr 8) and 0xFF) * gg
            var b = (px[i] and 0xFF) * gb
            // Hue and saturation in YIQ: brightness stays put while colour turns.
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            var ii = 0.596f * r - 0.274f * g - 0.322f * b
            var q = 0.211f * r - 0.523f * g + 0.312f * b
            if (s.hue != 0f) { val ni = ii * ca - q * sa; q = ii * sa + q * ca; ii = ni }
            ii *= sat; q *= sat
            val yy = y + bright
            r = yy + 0.956f * ii + 0.621f * q
            g = yy - 0.272f * ii - 0.647f * q
            b = yy - 1.106f * ii + 1.703f * q
            out[i] = (0xFF shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
        }
        return RgbImage(img.width, img.height, out)
    }

    /** A fully saturated colour for a wheel angle, as 0..1 red, green and blue. */
    fun hueToRgb(deg: Float): FloatArray {
        val h = ((deg % 360f) + 360f) % 360f / 60f
        val x = 1f - kotlin.math.abs(h % 2f - 1f)
        return when (h.toInt()) {
            0 -> floatArrayOf(1f, x, 0f)
            1 -> floatArrayOf(x, 1f, 0f)
            2 -> floatArrayOf(0f, 1f, x)
            3 -> floatArrayOf(0f, x, 1f)
            4 -> floatArrayOf(x, 0f, 1f)
            else -> floatArrayOf(1f, 0f, x)
        }
    }

    private fun c(v: Float) = v.roundToInt().coerceIn(0, 255)
}
