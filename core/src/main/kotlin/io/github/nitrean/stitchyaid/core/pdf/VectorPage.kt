package io.github.nitrean.stitchyaid.core.pdf

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/*
 * What a PDF page draws, in plain numbers, so charts can be rebuilt exactly from the
 * designer's own drawing instead of from a picture of it. Points are PDF points with
 * the origin at the top left and y going down. The app fills these in while reading a PDF.
 */

/** A filled shape: a closed outline (a rectangle has 4 points). */
class VFill(val xs: FloatArray, val ys: FloatArray, val rgb: Int) {
    val left: Float = xs.minOrNull() ?: 0f
    val right: Float = xs.maxOrNull() ?: 0f
    val top: Float = ys.minOrNull() ?: 0f
    val bottom: Float = ys.maxOrNull() ?: 0f
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    /** True when the outline is a rectangle lined up with the page. */
    val isRect: Boolean = xs.size == 4 && xs.indices.all { i ->
        (abs(xs[i] - left) < 0.05f || abs(xs[i] - right) < 0.05f) && (abs(ys[i] - top) < 0.05f || abs(ys[i] - bottom) < 0.05f)
    }

    fun contains(x: Float, y: Float): Boolean {
        if (x < left || x > right || y < top || y > bottom) return false
        if (isRect) return true
        var inside = false
        var j = xs.size - 1
        for (i in xs.indices) {
            if ((ys[i] > y) != (ys[j] > y) && x < (xs[j] - xs[i]) * (y - ys[i]) / (ys[j] - ys[i]) + xs[i]) inside = !inside
            j = i
        }
        return inside
    }

    companion object {
        fun rect(x: Float, y: Float, w: Float, h: Float, rgb: Int) =
            VFill(floatArrayOf(x, x + w, x + w, x), floatArrayOf(y, y, y + h, y + h), rgb)
    }
}

/** A straight drawn line. Curves arrive already split into short straight pieces. */
class VStroke(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float, val rgb: Int) {
    val length: Float get() = hypot(x2 - x1, y2 - y1)
    val horizontal: Boolean get() = abs(y2 - y1) < max(0.25f, length * 0.01f)
    val vertical: Boolean get() = abs(x2 - x1) < max(0.25f, length * 0.01f)
    val left: Float get() = min(x1, x2)
    val right: Float get() = max(x1, x2)
    val top: Float get() = min(y1, y2)
    val bottom: Float get() = max(y1, y2)
}

/**
 * One character drawn with a font, with the box it covers. [key] names the exact glyph
 * (font and character code), which is how chart symbols are told apart even when their
 * letters mean nothing. [text] is its letter when the PDF says, otherwise empty.
 */
class VGlyph(
    val x: Float, val y: Float, val w: Float, val h: Float,
    val text: String,
    val key: String,
    val rgb: Int,
) {
    val cx: Float get() = x + w / 2
    val cy: Float get() = y + h / 2
}

class VectorPage(
    val index: Int,
    val width: Float,
    val height: Float,
    val fills: List<VFill>,
    val strokes: List<VStroke>,
    val glyphs: List<VGlyph>,
)
