package io.github.nitrean.stitchyaid.core.image

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Whole-picture filters for turning a photo into something pleasant to stitch.
 * Every one works on the picture as a whole; [Brushes] uses some of them on a painted part.
 * All work in place on a [FloatImage] and return it.
 */
object ImageFilters {

    /** [brightness], [contrast] and [saturation] are -1..1, 0 = unchanged. */
    fun adjust(img: FloatImage, brightness: Float, contrast: Float, saturation: Float): FloatImage {
        if (brightness == 0f && contrast == 0f && saturation == 0f) return img
        val add = brightness * 110f
        // Contrast curve around mid grey: -1 flattens to grey, 1 is roughly 3x.
        val k = if (contrast >= 0f) 1f + contrast * 2f else 1f + contrast
        val s = 1f + saturation
        for (i in 0 until img.size) {
            var r = img.r[i]; var g = img.g[i]; var b = img.b[i]
            val grey = 0.299f * r + 0.587f * g + 0.114f * b
            r = grey + (r - grey) * s; g = grey + (g - grey) * s; b = grey + (b - grey) * s
            r = (r - 128f) * k + 128f + add
            g = (g - 128f) * k + 128f + add
            b = (b - 128f) * k + 128f + add
            img.r[i] = clamp(r); img.g[i] = clamp(g); img.b[i] = clamp(b)
        }
        return img
    }

    /** Soft blur. Three box blurs in a row look almost exactly like a Gaussian blur. */
    fun blur(img: FloatImage, radius: Int): FloatImage {
        if (radius <= 0) return img
        repeat(3) {
            for (ch in listOf(img.r, img.g, img.b)) boxBlur(ch, img.width, img.height, radius)
        }
        return img
    }

    fun blurChannel(ch: FloatArray, w: Int, h: Int, radius: Int) {
        if (radius <= 0) return
        repeat(3) { boxBlur(ch, w, h, radius) }
    }

    private fun boxBlur(ch: FloatArray, w: Int, h: Int, r: Int) {
        val tmp = FloatArray(ch.size)
        // Horizontal
        for (y in 0 until h) {
            val row = y * w
            var sum = 0f
            for (k in -r..r) sum += ch[row + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = sum / (2 * r + 1)
                sum += ch[row + (x + r + 1).coerceAtMost(w - 1)] - ch[row + (x - r).coerceAtLeast(0)]
            }
        }
        // Vertical
        for (x in 0 until w) {
            var sum = 0f
            for (k in -r..r) sum += tmp[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                ch[y * w + x] = sum / (2 * r + 1)
                sum += tmp[(y + r + 1).coerceAtMost(h - 1) * w + x] - tmp[(y - r).coerceAtLeast(0) * w + x]
            }
        }
    }

    /** Removes speckles (camera noise, skin pores) while keeping edges: a 3x3 median, [passes] times. */
    fun median(img: FloatImage, passes: Int): FloatImage {
        if (passes <= 0) return img
        val w = img.width; val h = img.height
        val win = FloatArray(9)
        repeat(passes) {
            for (ch in listOf(img.r, img.g, img.b)) {
                val src = ch.copyOf()
                for (y in 0 until h) for (x in 0 until w) {
                    var n = 0
                    for (dy in -1..1) for (dx in -1..1) {
                        win[n++] = src[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
                    }
                    win.sort()
                    ch[y * w + x] = win[4]
                }
            }
        }
        return img
    }

    /**
     * Kuwahara filter: flattens areas into smooth patches of colour but keeps the
     * edges between them sharp. It is what makes a photo look painted.
     */
    fun kuwahara(img: FloatImage, radius: Int): FloatImage {
        if (radius <= 0) return img
        val w = img.width; val h = img.height
        // Summed-area tables make every window sum a few look-ups.
        val lum = FloatArray(img.size) { 0.299f * img.r[it] + 0.587f * img.g[it] + 0.114f * img.b[it] }
        val sR = integral(img.r, w, h); val sG = integral(img.g, w, h); val sB = integral(img.b, w, h)
        val sL = integral(lum, w, h)
        val sL2 = integral(FloatArray(img.size) { lum[it] * lum[it] }, w, h)
        val outR = FloatArray(img.size); val outG = FloatArray(img.size); val outB = FloatArray(img.size)
        for (y in 0 until h) for (x in 0 until w) {
            var bestVar = Double.MAX_VALUE
            var bestR = 0.0; var bestG = 0.0; var bestB = 0.0
            for (q in 0 until 4) {
                val x0 = if (q % 2 == 0) x - radius else x
                val x1 = if (q % 2 == 0) x else x + radius
                val y0 = if (q < 2) y - radius else y
                val y1 = if (q < 2) y else y + radius
                val cx0 = x0.coerceIn(0, w - 1); val cx1 = x1.coerceIn(0, w - 1)
                val cy0 = y0.coerceIn(0, h - 1); val cy1 = y1.coerceIn(0, h - 1)
                val n = ((cx1 - cx0 + 1) * (cy1 - cy0 + 1)).toDouble()
                val mean = rect(sL, w, cx0, cy0, cx1, cy1) / n
                val variance = rect(sL2, w, cx0, cy0, cx1, cy1) / n - mean * mean
                if (variance < bestVar) {
                    bestVar = variance
                    bestR = rect(sR, w, cx0, cy0, cx1, cy1) / n
                    bestG = rect(sG, w, cx0, cy0, cx1, cy1) / n
                    bestB = rect(sB, w, cx0, cy0, cx1, cy1) / n
                }
            }
            val i = y * w + x
            outR[i] = bestR.toFloat(); outG[i] = bestG.toFloat(); outB[i] = bestB.toFloat()
        }
        outR.copyInto(img.r); outG.copyInto(img.g); outB.copyInto(img.b)
        return img
    }

    private fun integral(ch: FloatArray, w: Int, h: Int): DoubleArray {
        val s = DoubleArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var row = 0.0
            for (x in 0 until w) {
                row += ch[y * w + x]
                s[(y + 1) * (w + 1) + x + 1] = s[y * (w + 1) + x + 1] + row
            }
        }
        return s
    }

    private fun rect(s: DoubleArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        val row = w + 1
        return s[(y1 + 1) * row + x1 + 1] - s[y0 * row + x1 + 1] - s[(y1 + 1) * row + x0] + s[y0 * row + x0]
    }

    /** Sharpens edges (unsharp mask). [amount] 0..1. */
    fun strengthenEdges(img: FloatImage, amount: Float): FloatImage {
        if (amount <= 0f) return img
        val soft = img.copy()
        val radius = max(1, (min(img.width, img.height) / 200f).roundToInt())
        blur(soft, radius)
        val k = amount * 2.5f
        for (i in 0 until img.size) {
            img.r[i] = clamp(img.r[i] + (img.r[i] - soft.r[i]) * k)
            img.g[i] = clamp(img.g[i] + (img.g[i] - soft.g[i]) * k)
            img.b[i] = clamp(img.b[i] + (img.b[i] - soft.b[i]) * k)
        }
        return img
    }

    /** How strong the edge is at each pixel, 0..1 (Sobel). */
    fun edgeMap(img: FloatImage): FloatArray {
        val w = img.width; val h = img.height
        val lum = FloatArray(img.size) { 0.299f * img.r[it] + 0.587f * img.g[it] + 0.114f * img.b[it] }
        val out = FloatArray(img.size)
        fun l(x: Int, y: Int) = lum[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)]
        for (y in 0 until h) for (x in 0 until w) {
            val gx = -l(x - 1, y - 1) - 2 * l(x - 1, y) - l(x - 1, y + 1) + l(x + 1, y - 1) + 2 * l(x + 1, y) + l(x + 1, y + 1)
            val gy = -l(x - 1, y - 1) - 2 * l(x, y - 1) - l(x + 1, y - 1) + l(x - 1, y + 1) + 2 * l(x, y + 1) + l(x + 1, y + 1)
            out[y * w + x] = (sqrt(gx * gx + gy * gy) / 1020f).coerceIn(0f, 1f)
        }
        return out
    }

    /** Draws dark "ink" lines where edges are strong, like a comic. [sensitivity] 0..1. */
    fun inkEdges(img: FloatImage, sensitivity: Float, darkness: Float = 0.85f): FloatImage {
        val edges = edgeMap(img)
        val threshold = 0.35f - sensitivity * 0.28f
        for (i in 0 until img.size) {
            val e = edges[i]
            if (e > threshold) {
                val k = 1f - darkness * ((e - threshold) / 0.15f).coerceIn(0f, 1f)
                img.r[i] *= k; img.g[i] *= k; img.b[i] *= k
            }
        }
        return img
    }

    /** Fewer shades per channel, for flat, poster-like areas. [levels] 2..32. */
    fun posterize(img: FloatImage, levels: Int): FloatImage {
        if (levels < 2) return img
        val step = 255f / (levels - 1)
        for (i in 0 until img.size) {
            img.r[i] = (img.r[i] / step).roundToInt() * step
            img.g[i] = (img.g[i] / step).roundToInt() * step
            img.b[i] = (img.b[i] / step).roundToInt() * step
        }
        return img
    }

    /** Like [posterize], but in steps of light and dark only, so skin and fur keep their own colour. */
    fun posterizeLight(img: FloatImage, levels: Int): FloatImage {
        val step = 255f / (levels - 1)
        for (i in 0 until img.size) {
            val light = 0.299f * img.r[i] + 0.587f * img.g[i] + 0.114f * img.b[i]
            val change = (light / step).roundToInt() * step - light
            img.r[i] = clamp(img.r[i] + change); img.g[i] = clamp(img.g[i] + change); img.b[i] = clamp(img.b[i] + change)
        }
        return img
    }

    fun grayscale(img: FloatImage, amount: Float = 1f): FloatImage {
        for (i in 0 until img.size) {
            val grey = 0.299f * img.r[i] + 0.587f * img.g[i] + 0.114f * img.b[i]
            img.r[i] += (grey - img.r[i]) * amount
            img.g[i] += (grey - img.g[i]) * amount
            img.b[i] += (grey - img.b[i]) * amount
        }
        return img
    }

    fun sepia(img: FloatImage): FloatImage {
        for (i in 0 until img.size) {
            val r = img.r[i]; val g = img.g[i]; val b = img.b[i]
            img.r[i] = clamp(0.393f * r + 0.769f * g + 0.189f * b)
            img.g[i] = clamp(0.349f * r + 0.686f * g + 0.168f * b)
            img.b[i] = clamp(0.272f * r + 0.534f * g + 0.131f * b)
        }
        return img
    }

    /** Mixes toward white by [amount] 0..1. */
    fun lighten(img: FloatImage, amount: Float, mask: FloatArray? = null): FloatImage {
        for (i in 0 until img.size) {
            val k = amount * (mask?.get(i) ?: 1f)
            img.r[i] += (255f - img.r[i]) * k
            img.g[i] += (255f - img.g[i]) * k
            img.b[i] += (255f - img.b[i]) * k
        }
        return img
    }

    /**
     * Levels, as in a photo program: [LevelSet.dark] and below becomes black, [LevelSet.light] and above
     * becomes white, and [LevelSet.middle] makes what is between lighter or darker. [all] works on the
     * whole picture, the others on one colour channel after it.
     */
    fun levels(img: FloatImage, all: LevelSet, red: LevelSet, green: LevelSet, blue: LevelSet): FloatImage {
        for ((ch, own) in listOf(img.r to red, img.g to green, img.b to blue)) {
            if (all.isPlain && own.isPlain) continue
            val table = FloatArray(256) { own.apply(all.apply(it / 255f)) * 255f }
            for (i in ch.indices) ch[i] = table[ch[i].roundToInt().coerceIn(0, 255)]
        }
        return img
    }

    /** [warmth] -1 (bluer) to 1 (more golden), [tint] -1 (greener) to 1 (pinker), [hue] turns every colour, in degrees. */
    fun colourShift(img: FloatImage, warmth: Float, tint: Float, hue: Float): FloatImage {
        if (warmth == 0f && tint == 0f && hue == 0f) return img
        val rad = Math.toRadians(hue.toDouble())
        val c = cos(rad).toFloat(); val s = sin(rad).toFloat()
        for (i in 0 until img.size) {
            val r = img.r[i]; val g = img.g[i]; val b = img.b[i]
            // Turning the hue round the grey axis keeps how light each colour is.
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            val u = 0.596f * r - 0.274f * g - 0.322f * b
            val v = 0.211f * r - 0.523f * g + 0.312f * b
            val u2 = u * c - v * s; val v2 = u * s + v * c
            img.r[i] = clamp(y + 0.956f * u2 + 0.621f * v2 + warmth * 32f + tint * 14f)
            img.g[i] = clamp(y - 0.272f * u2 - 0.647f * v2 + warmth * 6f - tint * 24f)
            img.b[i] = clamp(y - 1.106f * u2 + 1.703f * v2 - warmth * 38f + tint * 14f)
        }
        return img
    }

    /**
     * Hue, saturation and brightness of one range of colours at a time (see [ColourRange]). Colours in
     * between two ranges follow both, so no hard borders appear, and greys are left alone.
     */
    fun colourRanges(img: FloatImage, ranges: Map<ColourRange, HueShift>): FloatImage {
        val used = ranges.filterValues { !it.isPlain }
        if (used.isEmpty()) return img
        // For every degree of hue how much of each change it gets.
        val hue = FloatArray(360); val sat = FloatArray(360); val light = FloatArray(360)
        for (d in 0 until 360) for ((range, shift) in used) {
            val k = range.share(d.toFloat())
            hue[d] += shift.hue * k; sat[d] += shift.saturation * k; light[d] += shift.brightness * k
        }
        val one = FloatImage(1, 1, FloatArray(1), FloatArray(1), FloatArray(1), FloatArray(1))
        for (i in 0 until img.size) {
            val r = img.r[i]; val g = img.g[i]; val b = img.b[i]
            val top = max(r, max(g, b)); val spread = top - min(r, min(g, b))
            // Nearly grey: its hue is chance. A dark colour is judged by how strong it is for its darkness.
            val strength = ((spread / max(40f, top) - 0.08f) / 0.17f).coerceIn(0f, 1f)
            if (strength <= 0f) continue
            val d = when (top) {
                r -> 60f * ((g - b) / spread)
                g -> 60f * ((b - r) / spread + 2f)
                else -> 60f * ((r - g) / spread + 4f)
            }.let { it.roundToInt().mod(360) }
            if (hue[d] == 0f && sat[d] == 0f && light[d] == 0f) continue
            one.r[0] = r; one.g[0] = g; one.b[0] = b
            colourShift(one, 0f, 0f, hue[d] * strength)
            adjust(one, light[d] * strength, 0f, sat[d] * strength)
            img.r[i] = one.r[0]; img.g[i] = one.g[0]; img.b[i] = one.b[0]
        }
        return img
    }

    /** More ([amounts] above 0) or less contrast with what is round each pixel, so a dark corner doesn't just turn black. */
    fun localContrast(img: FloatImage, amounts: FloatArray): FloatImage {
        val round = FloatArray(img.size) { 0.299f * img.r[it] + 0.587f * img.g[it] + 0.114f * img.b[it] }
        val light = round.copyOf()
        blurChannel(round, img.width, img.height, max(2, img.width / 16))
        for (i in 0 until img.size) {
            val a = amounts[i]
            if (a == 0f) continue
            val add = (light[i] - round[i]) * (if (a > 0f) a * 2f else a)
            img.r[i] = clamp(img.r[i] + add); img.g[i] = clamp(img.g[i] + add); img.b[i] = clamp(img.b[i] + add)
        }
        return img
    }

    /** Makes every pixel differ more from [soft], a blurred copy, by its own amount. */
    fun sharpenFrom(img: FloatImage, soft: FloatImage, amounts: FloatArray): FloatImage {
        for (i in 0 until img.size) {
            val k = amounts[i] * 2.5f
            if (k <= 0f) continue
            img.r[i] = clamp(img.r[i] + (img.r[i] - soft.r[i]) * k)
            img.g[i] = clamp(img.g[i] + (img.g[i] - soft.g[i]) * k)
            img.b[i] = clamp(img.b[i] + (img.b[i] - soft.b[i]) * k)
        }
        return img
    }

    /** Blends [other] into [img] where [mask] is 1 (0 keeps [img]). */
    fun blend(img: FloatImage, other: FloatImage, mask: FloatArray): FloatImage {
        for (i in 0 until img.size) {
            val m = mask[i]
            if (m <= 0f) continue
            img.r[i] += (other.r[i] - img.r[i]) * m
            img.g[i] += (other.g[i] - img.g[i]) * m
            img.b[i] += (other.b[i] - img.b[i]) * m
        }
        return img
    }

    private fun clamp(v: Float) = if (v < 0f) 0f else if (v > 255f) 255f else v
}
