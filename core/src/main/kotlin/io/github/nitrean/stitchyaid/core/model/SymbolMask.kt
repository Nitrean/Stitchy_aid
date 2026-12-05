package io.github.nitrean.stitchyaid.core.model

import java.util.Base64
import kotlin.math.max
import kotlin.math.sqrt

/**
 * A chart symbol copied from the designer's chart, kept as a small square greyscale picture:
 * 0 is empty, 255 is ink. The app draws it in any colour, so the screen shows the very same
 * symbols as the paper chart, however the designer's PDF drew them (font, drawing or picture).
 */
object SymbolMask {
    /** Side of the stored picture, in pixels. */
    const val SIZE = 40

    /**
     * Makes a symbol picture from pictures of the same symbol in a few squares, each [side] × [side]
     * RGB pixels covering exactly one chart square. The edge of each square (where grid lines are)
     * is left out. Each sample is read on its own, against its own square's colour; the samples are
     * then checked against each other, and the median of the ones that agree is kept, so a sample
     * with a stray line or a neighbour's backstitch doesn't spoil it. Null when there is no clear symbol.
     */
    fun fromSquares(squares: List<IntArray>, side: Int): ByteArray? {
        val masks = squares.mapNotNull { fromSquare(it, side) }
        if (masks.isEmpty()) return null
        if (masks.size == 1) return masks[0]
        // Keep the samples that look like the others.
        val keep = masks.filter { m -> masks.count { it !== m && similarity(it, m) >= 0.8 } >= 1 }.ifEmpty { listOf(masks[0]) }
        return ByteArray(SIZE * SIZE) { i ->
            val v = keep.map { it[i].toInt() and 0xFF }.sorted()
            v[v.size / 2].toByte()
        }
    }

    /** One square's symbol, or null when the square is blank or all ink. */
    fun fromSquare(rgb: IntArray, side: Int): ByteArray? {
        if (rgb.size != side * side || side < 12) return null
        val inset = max(1, side / 12)
        val inner = side - 2 * inset
        // The square's own colour: the most common colour round the inside of the edge.
        val ring = ArrayList<Int>()
        for (k in 0 until inner) {
            ring += rgb[inset * side + inset + k]
            ring += rgb[(side - inset - 1) * side + inset + k]
            ring += rgb[(inset + k) * side + inset]
            ring += rgb[(inset + k) * side + side - inset - 1]
        }
        val mode = ring.groupingBy { quantise(it) }.eachCount().maxBy { it.value }.key
        val same = ring.filter { quantise(it) == mode }
        val bg = (same.sumOf { (it shr 16) and 0xFF } / same.size shl 16) or
            (same.sumOf { (it shr 8) and 0xFF } / same.size shl 8) or
            (same.sumOf { it and 0xFF } / same.size)
        val out = ByteArray(SIZE * SIZE)
        var ink = 0
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            // Nearest pixel inside the inset area.
            val sx = inset + (x * inner + inner / 2) / SIZE
            val sy = inset + (y * inner + inner / 2) / SIZE
            val d = distance(rgb[sy * side + sx], bg)
            val a = ((d - 25.0) / 70.0).coerceIn(0.0, 1.0)
            out[y * SIZE + x] = (a * 255).toInt().toByte()
            if (a > 0.5) ink++
        }
        val share = ink.toDouble() / (SIZE * SIZE)
        return if (share < 0.01 || share > 0.75) null else out
    }

    /** How alike two symbol pictures are, 0 to 1 (shared ink over all ink). */
    fun similarity(a: ByteArray, b: ByteArray): Double {
        var both = 0; var either = 0
        for (i in a.indices) {
            val x = (a[i].toInt() and 0xFF) > 127
            val y = (b[i].toInt() and 0xFF) > 127
            if (x && y) both++
            if (x || y) either++
        }
        return if (either == 0) 1.0 else both.toDouble() / either
    }

    fun encode(mask: ByteArray): String = Base64.getEncoder().encodeToString(mask)

    fun decode(text: String): ByteArray? =
        if (text.isEmpty()) null else runCatching { Base64.getDecoder().decode(text) }.getOrNull()?.takeIf { it.size == SIZE * SIZE }

    private fun quantise(rgb: Int): Int = rgb and 0xF0F0F0

    private fun distance(a: Int, b: Int): Double {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return sqrt((dr * dr + dg * dg + db * db).toDouble())
    }
}
