package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.scan.ChartStyle
import io.github.nitrean.stitchyaid.core.scan.PatternScanner
import io.github.nitrean.stitchyaid.core.scan.ScanSettings
import io.github.nitrean.stitchyaid.core.scan.StitchShapes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StitchShapesTest {
    private val red = 0xC72B3B; private val blue = 0x3366CC
    private val cols = 12; private val rows = 8; private val cell = 20

    /**
     * A straightened chart on white paper with thin grey grid lines:
     * - rows 0..1: full red and blue squares
     * - (2,4) half triangle above the "/" diagonal, (4,4) half triangle below the "\" diagonal
     * - (6,4) top-right quarter, (8,4) three quarters with the top-right left empty
     * - a thick black backstitch along the top of row 6, from column 2 to 6
     * - a thin black line across the empty square (10,6)
     */
    private fun chart(symbols: Boolean = false): RgbImage {
        val w = cols * cell; val h = rows * cell
        val px = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        fun set(x: Int, y: Int, rgb: Int) { if (x in 0 until w && y in 0 until h) px[y * w + x] = (0xFF shl 24) or rgb }
        fun fill(cx: Int, cy: Int, rgb: Int, inside: (Float, Float) -> Boolean) {
            for (yy in 0 until cell) for (xx in 0 until cell) {
                val u = (xx + 0.5f) / cell; val v = (yy + 0.5f) / cell
                if (inside(u, v)) set(cx * cell + xx, cy * cell + yy, rgb)
            }
        }
        if (!symbols) {
            for (cy in 0..1) for (cx in 0 until cols) fill(cx, cy, if ((cx + cy) % 2 == 0) red else blue) { _, _ -> true }
            fill(2, 4, red) { u, v -> u + v < 1f }
            fill(4, 4, blue) { u, v -> v > u }
            fill(6, 4, red) { u, v -> u >= 0.5f && v < 0.5f }
            fill(8, 4, blue) { u, v -> !(u >= 0.5f && v < 0.5f) }
        } else {
            // Black and white: a cross symbol in full squares, a small dot in the bottom-left corner of (6,4).
            for (cy in 0..1) for (cx in 0 until cols) fill(cx, cy, 0x111111) { u, v -> (kotlin.math.abs(u - v) < 0.08f || kotlin.math.abs(u + v - 1) < 0.08f) && u in 0.3f..0.7f }
            fill(6, 4, 0x111111) { u, v -> (u - 0.25f) * (u - 0.25f) + (v - 0.75f) * (v - 0.75f) < 0.012f }
        }
        // Grid.
        for (i in 0..cols) for (y in 0 until h) set(i * cell, y, 0x9A9A9A)
        for (j in 0..rows) for (x in 0 until w) set(x, j * cell, 0x9A9A9A)
        // Thick backstitch on the line between rows 5 and 6, columns 2..6.
        for (x in 2 * cell until 6 * cell) for (d in -2..2) set(x, 6 * cell + d, 0x101010)
        if (!symbols) {
            // Thin diagonal backstitch across the empty square (10,6).
            for (t in 0 until cell) for (d in 0..1) set(10 * cell + t + d, 6 * cell + t, 0x101010)
        }
        return RgbImage(w, h, px)
    }

    private fun scan(img: RgbImage) = PatternScanner.scan(img, ScanSettings(across = cols, down = rows, keyOnly = false, style = null))

    private fun Pattern.partAt(x: Int, y: Int) = partials.filter { it.x == x && it.y == y }.map { it.kind }.toSet()

    @Test fun findsHalfQuarterAndThreeQuarterStitches() {
        val r = scan(chart())
        val p = r.pattern
        assertEquals(ChartStyle.COLOUR, r.style)
        assertEquals(setOf(PartialKind.HALF_FORWARD), p.partAt(2, 4))
        assertEquals(setOf(PartialKind.HALF_BACK), p.partAt(4, 4))
        assertEquals(setOf(PartialKind.QUARTER_TOP_RIGHT), p.partAt(6, 4))
        assertEquals(setOf(PartialKind.HALF_BACK, PartialKind.QUARTER_BOTTOM_LEFT), p.partAt(8, 4), "${p.partials.map { listOf(it.x, it.y, it.kind) }} c=${p.colorAt(8,4)}")
        // Part-stitch squares are not full stitches, and the full squares stay full.
        for (x in listOf(2, 4, 6, 8)) assertEquals(Pattern.EMPTY, p.colorAt(x, 4))
        for (x in 0 until cols) assertTrue(p.colorAt(x, 0) >= 0)
        // The half stitch keeps its colour.
        val half = p.partials.first { it.x == 2 && it.y == 4 }
        assertEquals(p.colorAt(0, 0), half.color)
    }

    @Test fun findsBackstitchAndJoinsIt() {
        val p = scan(chart()).pattern
        val along = p.backstitches.filter { it.y1 == 6f && it.y2 == 6f }
        assertEquals(1, along.size, "the line along the grid should be one joined stitch: ${p.backstitches.map { listOf(it.x1, it.y1, it.x2, it.y2) }}")
        assertEquals(2f, minOf(along[0].x1, along[0].x2)); assertEquals(6f, maxOf(along[0].x1, along[0].x2))
        val diag = p.backstitches.filter { it.x1 != it.x2 && it.y1 != it.y2 }
        assertEquals(1, diag.size)
        assertEquals(setOf(10f, 11f), setOf(diag[0].x1, diag[0].x2))
        // Plain grid lines are not backstitch.
        assertTrue(p.backstitches.size <= 2, "found ${p.backstitches.map { listOf(it.x1, it.y1, it.x2, it.y2) }}")
        // Black lines map to a dark thread.
        val rgb = p.palette[along[0].color].thread.rgb
        assertTrue(io.github.nitrean.stitchyaid.core.color.ColorMath.luminance(rgb) < 0.1)
    }

    @Test fun symbolChartQuarterInCorner() {
        val r = scan(chart(symbols = true))
        assertEquals(ChartStyle.SYMBOLS, r.style)
        assertEquals(setOf(PartialKind.QUARTER_BOTTOM_LEFT), r.pattern.partAt(6, 4))
        assertTrue(r.pattern.backstitches.any { it.y1 == 6f && it.y2 == 6f })
    }

    @Test fun canBeSwitchedOff() {
        val r = PatternScanner.scan(chart(), ScanSettings(across = cols, down = rows, keyOnly = false, findShapes = false))
        assertTrue(r.pattern.partials.isEmpty())
        assertTrue(r.pattern.backstitches.isEmpty())
    }

    @Test fun joinMergesStraightRuns() {
        val pieces = listOf(Backstitch(0f, 0f, 1f, 0f, 0), Backstitch(1f, 0f, 2f, 0f, 0), Backstitch(3f, 0f, 2f, 0f, 0), Backstitch(5f, 0f, 6f, 0f, 0), Backstitch(2f, 0f, 3f, 0f, 1))
        val joined = StitchShapes.join(pieces, { it.x1 }, { it.y1 }, { it.x2 }, { it.y2 }, { it.color }) { a, b, c, d, col -> Backstitch(a, b, c, d, col) }
        assertEquals(3, joined.size)
        assertTrue(joined.any { it.color == 0 && it.x1 == 0f && it.x2 == 3f })
    }
}
