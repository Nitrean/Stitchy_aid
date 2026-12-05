package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.pdf.GridFinder
import io.github.nitrean.stitchyaid.core.pdf.PdfChartReader
import io.github.nitrean.stitchyaid.core.pdf.VFill
import io.github.nitrean.stitchyaid.core.pdf.VGlyph
import io.github.nitrean.stitchyaid.core.pdf.VStroke
import io.github.nitrean.stitchyaid.core.pdf.VectorPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PdfChartTest {
    private val pitch = 10f
    private val red = 0xC72B3B; private val blue = 0x3366CC; private val green = 0x2E8B57

    /** The whole design: colour index per square (-1 empty). 3 threads in diagonal bands. */
    private fun design(w: Int, h: Int) = Array(h) { y -> IntArray(w) { x -> if (x == 0 && y == 0) -1 else (x + y) % 3 } }
    private val colours = intArrayOf(red, blue, green)
    private val glyphKeys = arrayOf("Sym|65", "Sym|66", "Sym|67")
    private val codes = arrayOf("321", "797", "910")

    /**
     * Draws part of the design as a PDF page would: coloured squares, a symbol in each, grid lines,
     * numbers every 10 squares along the top and left (when [numbers]), and the key when [key].
     */
    private fun page(
        index: Int, d: Array<IntArray>, fromX: Int, fromY: Int, cols: Int, rows: Int,
        numbers: Boolean = true, key: Boolean = false, colour: Boolean = true, symbols: Boolean = true,
        extra: (MutableList<VFill>, MutableList<VStroke>, MutableList<VGlyph>, Float, Float) -> Unit = { _, _, _, _, _ -> },
    ): VectorPage {
        val x0 = 50f; val y0 = 80f
        val fills = ArrayList<VFill>(); val strokes = ArrayList<VStroke>(); val glyphs = ArrayList<VGlyph>()
        fills += VFill.rect(0f, 0f, 600f, 800f, 0xFFFFFF) // white page
        for (r in 0 until rows) for (c in 0 until cols) {
            val v = d[fromY + r][fromX + c]
            if (v < 0) continue
            if (colour) fills += VFill.rect(x0 + c * pitch, y0 + r * pitch, pitch, pitch, colours[v])
            if (symbols) glyphs += VGlyph(x0 + c * pitch + 2.5f, y0 + r * pitch + 2f, 5f, 6f, "", glyphKeys[v], 0)
        }
        for (c in 0..cols) strokes += VStroke(x0 + c * pitch, y0, x0 + c * pitch, y0 + rows * pitch, if ((fromX + c) % 10 == 0) 1f else 0.3f, 0x000000)
        for (r in 0..rows) strokes += VStroke(x0, y0 + r * pitch, x0 + cols * pitch, y0 + r * pitch, if ((fromY + r) % 10 == 0) 1f else 0.3f, 0x000000)
        if (numbers) {
            for (c in 0..cols) if ((fromX + c) % 10 == 0 && fromX + c > 0) addText(glyphs, (fromX + c).toString(), x0 + c * pitch, y0 - 12f, centre = true)
            for (r in 0..rows) if ((fromY + r) % 10 == 0 && fromY + r > 0) addText(glyphs, (fromY + r).toString(), x0 - 20f, y0 + r * pitch - 3f)
        }
        if (key) {
            for (i in 0..2) {
                val y = y0 + rows * pitch + 40f + i * 16f
                glyphs += VGlyph(x0, y, 5f, 6f, "", glyphKeys[i], 0)
                addText(glyphs, "DMC", x0 + 20f, y)
                addText(glyphs, codes[i], x0 + 50f, y)
            }
        }
        extra(fills, strokes, glyphs, x0, y0)
        return VectorPage(index, 600f, 800f, fills, strokes, glyphs)
    }

    private fun addText(glyphs: MutableList<VGlyph>, text: String, x: Float, y: Float, centre: Boolean = false) {
        val cw = 4f
        val start = if (centre) x - text.length * cw / 2 else x
        text.forEachIndexed { i, ch -> glyphs += VGlyph(start + i * cw, y, cw * 0.9f, 6f, ch.toString(), "Helv|${ch.code}", 0) }
    }

    @Test fun gridIsFoundThreeWaysAndAgrees() {
        val d = design(20, 15)
        val g = assertNotNull(GridFinder.find(page(0, d, 0, 0, 20, 15)))
        assertEquals(20, g.cols); assertEquals(15, g.rows)
        assertEquals(10f, g.pitchX, 0.01f)
        assertEquals(setOf(GridFinder.LINES, GridFinder.SQUARES, GridFinder.SYMBOLS), g.agreeing.toSet())
    }

    @Test fun readsColourChartWithKeyExactly() {
        val d = design(20, 15)
        val r = assertNotNull(PdfChartReader.read(listOf(page(0, d, 0, 0, 20, 15, key = true)), "Test"))
        val p = r.pattern
        assertEquals(20, p.width); assertEquals(15, p.height)
        assertEquals(3, p.palette.size)
        assertEquals(3, r.report.fromKey)
        for (y in 0 until 15) for (x in 0 until 20) {
            val v = d[y][x]
            if (v < 0) assertEquals(-1, p.colorAt(x, y)) else assertEquals(codes[v], p.palette[p.colorAt(x, y)].thread.code, "square $x,$y")
        }
    }

    @Test fun symbolOnlyChartUsesTheKey() {
        val d = design(15, 12)
        val r = assertNotNull(PdfChartReader.read(listOf(page(0, d, 0, 0, 15, 12, key = true, colour = false)), "Test"))
        assertEquals(setOf("321", "797", "910"), r.pattern.palette.map { it.thread.code }.toSet())
        assertEquals(3, r.report.fromKey)
    }

    @Test fun partStitchesAndBackstitchFromTheDrawing() {
        val d = design(20, 15)
        // Square (5,12) and (7,12) are emptied and redrawn as a half and a quarter; a black backstitch runs along row 3.
        d[12][5] = -1; d[12][7] = -1; d[12][9] = -1
        val pg = page(0, d, 0, 0, 20, 15, key = true) { fills, strokes, glyphs, x0, y0 ->
            val l = x0 + 5 * pitch; val t = y0 + 12 * pitch
            fills += VFill(floatArrayOf(l, l + pitch, l), floatArrayOf(t, t, t + pitch), red) // triangle above "/"
            val l2 = x0 + 7 * pitch
            fills += VFill.rect(l2 + pitch / 2, t + pitch / 2, pitch / 2, pitch / 2, blue) // bottom-right quarter
            glyphs += VGlyph(x0 + 9 * pitch + 0.5f, t + 0.5f, 3f, 3.5f, "", glyphKeys[2], 0) // small symbol, top-left corner
            strokes += VStroke(x0 + 2 * pitch, y0 + 3 * pitch, x0 + 8 * pitch, y0 + 3 * pitch, 1.6f, 0x111111)
            strokes += VStroke(x0 + 10 * pitch, y0 + 6 * pitch, x0 + 12 * pitch, y0 + 8 * pitch, 1.2f, 0x111111)
        }
        val p = assertNotNull(PdfChartReader.read(listOf(pg), "Test")).pattern
        fun at(x: Int, y: Int) = p.partials.filter { it.x == x && it.y == y }
        assertEquals(listOf(PartialKind.HALF_FORWARD), at(5, 12).map { it.kind })
        assertEquals("321", p.palette[at(5, 12)[0].color].thread.code)
        assertEquals(listOf(PartialKind.QUARTER_BOTTOM_RIGHT), at(7, 12).map { it.kind })
        assertEquals("797", p.palette[at(7, 12)[0].color].thread.code)
        assertEquals(listOf(PartialKind.QUARTER_TOP_LEFT), at(9, 12).map { it.kind })
        assertEquals("910", p.palette[at(9, 12)[0].color].thread.code)
        assertEquals(2, p.backstitches.size, p.backstitches.map { listOf(it.x1, it.y1, it.x2, it.y2) }.toString())
        assertTrue(p.backstitches.any { it.y1 == 3f && it.y2 == 3f && minOf(it.x1, it.x2) == 2f && maxOf(it.x1, it.x2) == 8f })
        assertTrue(p.backstitches.any { it.x1 != it.x2 && it.y1 != it.y2 })
    }

    @Test fun joinsPagesByPrintedNumbers() {
        val d = design(40, 30)
        val pages = listOf(
            page(0, d, 0, 0, 20, 15), page(1, d, 20, 0, 20, 15),
            page(2, d, 0, 15, 20, 15), page(3, d, 20, 15, 20, 15, key = true),
        )
        val r = assertNotNull(PdfChartReader.read(pages, "Test"))
        assertEquals(40, r.pattern.width); assertEquals(30, r.pattern.height)
        assertTrue(r.report.join.placements.all { it.how == "printed numbers" })
        assertTrue(r.report.join.notes.none { "check" in it }, r.report.join.notes.toString())
        for (y in 0 until 30) for (x in 0 until 40) {
            val v = d[y][x]
            if (v >= 0) assertEquals(codes[v], r.pattern.palette[r.pattern.colorAt(x, y)].thread.code, "square $x,$y")
        }
    }

    @Test fun joinsPagesByOverlapWithoutNumbers() {
        // Random-ish design so overlaps are unique; pages repeat 3 columns.
        val rnd = java.util.Random(7)
        val d = Array(14) { IntArray(37) { rnd.nextInt(3) } }
        val pages = listOf(page(0, d, 0, 0, 20, 14, numbers = false), page(1, d, 17, 0, 20, 14, numbers = false, key = true))
        val r = assertNotNull(PdfChartReader.read(pages, "Test"))
        assertEquals(37, r.pattern.width)
        assertEquals(14, r.pattern.height)
        assertEquals(0, r.report.join.conflicts)
        assertTrue(r.report.join.overlapMatches >= 3 * 14 - 1)
        for (y in 0 until 14) for (x in 0 until 37) assertEquals(codes[d[y][x]], r.pattern.palette[r.pattern.colorAt(x, y)].thread.code)
    }

    @Test fun wrongNumbersAreCaughtByTheOverlap() {
        val rnd = java.util.Random(11)
        val d = Array(14) { IntArray(37) { rnd.nextInt(3) } }
        // Page 2 really starts at column 17 (3 repeated columns), but its numbers are printed as if it started at 20.
        val p2 = page(1, d, 17, 0, 20, 14, numbers = false, key = true) { _, _, glyphs, x0, y0 ->
            for (c in listOf(0, 10, 20)) addText(glyphs, (20 + c).toString(), x0 + c * pitch, y0 - 12f, centre = true)
            for (r in listOf(10)) addText(glyphs, r.toString(), x0 - 20f, y0 + r * pitch - 3f)
        }
        val p1 = page(0, d, 0, 0, 20, 14, numbers = false) { _, _, glyphs, x0, y0 ->
            for (c in listOf(10, 20)) addText(glyphs, c.toString(), x0 + c * pitch, y0 - 12f, centre = true)
            addText(glyphs, "10", x0 - 20f, y0 + 10 * pitch - 3f)
        }
        val r = assertNotNull(PdfChartReader.read(listOf(p1, p2), "Test"))
        assertEquals(37, r.pattern.width)
        assertTrue(r.report.join.notes.any { "check" in it })
    }

    @Test fun scannedPdfWithoutDrawingFallsBack() {
        val pg = VectorPage(0, 600f, 800f, listOf(VFill.rect(0f, 0f, 600f, 800f, 0xFFFFFF)), emptyList(), emptyList())
        assertNull(PdfChartReader.read(listOf(pg), "Test"))
    }
}
