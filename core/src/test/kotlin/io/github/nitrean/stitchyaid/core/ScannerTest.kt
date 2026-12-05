package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.scan.ChartFinder
import io.github.nitrean.stitchyaid.core.scan.ChartStyle
import io.github.nitrean.stitchyaid.core.scan.ColourFix
import io.github.nitrean.stitchyaid.core.scan.ColourSettings
import io.github.nitrean.stitchyaid.core.scan.GridCounter
import io.github.nitrean.stitchyaid.core.scan.Homography
import io.github.nitrean.stitchyaid.core.scan.KeyFinder
import io.github.nitrean.stitchyaid.core.scan.PatternScanner
import io.github.nitrean.stitchyaid.core.scan.ScanSettings
import io.github.nitrean.stitchyaid.core.scan.Shot
import io.github.nitrean.stitchyaid.core.scan.Warp
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScannerTest {
    private val red = 0xC72B3B; private val blue = 0x3366CC; private val yellow = 0xF3D54E

    /**
     * A page with a title bar and a 20 x 15 chart of coloured squares (with grid lines),
     * drawn slightly tilted, and a warm paper tint like a phone photo.
     */
    private fun page(symbols: Boolean = false): RgbImage {
        val w = 900; val h = 760
        val paper = 0xF2E8D0
        val px = IntArray(w * h) { (0xFF shl 24) or paper }
        // Title: dark blobs that are not part of the chart.
        for (y in 30 until 50) for (x in 100 until 600) if ((x / 14) % 2 == 0) px[y * w + x] = (0xFF shl 24) or 0x202020
        val cols = 20; val rows = 15; val cell = 30
        val left = 140; val top = 150
        val rnd = java.util.Random(3)
        for (cy in 0 until rows) for (cx in 0 until cols) {
            val c = when {
                cx < 2 -> -1 // empty columns
                (cx + cy) % 3 == 0 -> red
                (cx + cy) % 3 == 1 -> blue
                else -> yellow
            }
            for (yy in 0 until cell) for (xx in 0 until cell) {
                // A small shear stands in for the camera angle.
                val x = left + cx * cell + xx + (cy * cell + yy) / 20
                val y = top + cy * cell + yy
                val onLine = xx == 0 || yy == 0
                val noise = rnd.nextInt(16) - 8
                val rgb = when {
                    onLine -> 0x303030
                    symbols && c >= 0 -> {
                        val inSymbol = when (c) {
                            red -> abs(xx - yy) < 3 && xx in 8..22 // diagonal
                            blue -> xx in 8..22 && yy in 13..17 // dash
                            else -> (xx - 15) * (xx - 15) + (yy - 15) * (yy - 15) < 30 // dot
                        }
                        if (inSymbol) 0x111111 else paper
                    }
                    c < 0 -> paper
                    else -> c
                }
                px[y * w + x] = (0xFF shl 24) or ColorMath(rgb, noise)
            }
        }
        // Closing border lines on the right and bottom.
        for (yy in 0..rows * cell) { val y = top + yy; val x = left + cols * cell + yy / 20; px[y * w + x] = 0xFF303030.toInt() }
        for (xx in 0..cols * cell) { val y = top + rows * cell; val x = left + xx + rows * cell / 20; px[y * w + x] = 0xFF303030.toInt() }
        return RgbImage(w, h, px)
    }

    @Suppress("FunctionName")
    private fun ColorMath(rgb: Int, noise: Int): Int = io.github.nitrean.stitchyaid.core.color.ColorMath.rgb(
        ((rgb shr 16) and 0xFF) + noise, ((rgb shr 8) and 0xFF) + noise, (rgb and 0xFF) + noise,
    )

    @Test fun homographyHitsCorners() {
        val xs = doubleArrayOf(10.0, 200.0, 220.0, 5.0); val ys = doubleArrayOf(20.0, 30.0, 180.0, 170.0)
        val hm = Homography.squareToQuad(xs, ys)
        val out = DoubleArray(2)
        val uv = listOf(0.0 to 0.0, 1.0 to 0.0, 1.0 to 1.0, 0.0 to 1.0)
        uv.forEachIndexed { i, (u, v) ->
            hm.map(u, v, out)
            assertTrue(abs(out[0] - xs[i]) < 1e-6 && abs(out[1] - ys[i]) < 1e-6, "corner $i")
        }
    }

    @Test fun findsTheChartNotTheTitle() {
        val img = page()
        val q = ChartFinder.find(img).quad
        // Chart spans x 140..~762, y 150..600 in a 900 x 760 page.
        assertTrue(abs(q.topLeft.x * 900 - 140) < 12 && abs(q.topLeft.y * 760 - 150) < 12, "top left ${q.topLeft}")
        assertTrue(abs(q.bottomRight.y * 760 - 600) < 12, "bottom right ${q.bottomRight}")
    }

    @Test fun countsSquaresAndReadsColours() {
        val img = page()
        val shot = Shot(img, ChartFinder.find(img).quad)
        val (across, down) = PatternScanner.countSquares(listOf(shot))
        assertEquals(20, across); assertEquals(15, down)

        val cp = PatternScanner.cellPixels(across, down)
        val straight = ColourFix.apply(PatternScanner.straighten(listOf(shot), across * cp, down * cp), ColourSettings())
        val r = PatternScanner.scan(straight, ScanSettings(across, down))
        val p = r.pattern
        assertEquals(ChartStyle.COLOUR, r.style)
        assertEquals(3, p.palette.size, p.palette.joinToString { it.thread.label })
        assertEquals(-1, p.colorAt(0, 3)); assertEquals(-1, p.colorAt(1, 7))
        assertEquals(18 * 15, p.totalStitches)
        // Same colour along the diagonals, different next door.
        assertEquals(p.colorAt(3, 0), p.colorAt(4, 2))
        assertTrue(p.colorAt(3, 0) != p.colorAt(4, 0))
        val redThread = p.palette[p.colorAt(3, 0)].thread
        assertTrue(io.github.nitrean.stitchyaid.core.color.ColorMath.deltaE(redThread.rgb, red) < 15, redThread.label)
    }

    @Test fun keyRestrictsThreads() {
        val img = page()
        val shot = Shot(img, ChartFinder.find(img).quad)
        val cp = PatternScanner.cellPixels(20, 15)
        val straight = ColourFix.apply(PatternScanner.straighten(listOf(shot), 20 * cp, 15 * cp), ColourSettings())
        val key = listOf("321", "797", "444", "310").map { ThreadCatalog.DMC.find(it)!! }
        val p = PatternScanner.scan(straight, ScanSettings(20, 15), key).pattern
        assertTrue(p.palette.all { e -> key.any { it.code == e.thread.code } })
        assertEquals(3, p.palette.size)
    }

    @Test fun symbolChartsGroupBySymbol() {
        val img = page(symbols = true)
        val shot = Shot(img, ChartFinder.find(img).quad)
        val (across, down) = PatternScanner.countSquares(listOf(shot))
        assertEquals(20, across); assertEquals(15, down)
        val cp = PatternScanner.cellPixels(across, down)
        val straight = PatternScanner.straighten(listOf(shot), across * cp, down * cp)
        val r = PatternScanner.scan(straight, ScanSettings(across, down))
        assertEquals(ChartStyle.SYMBOLS, r.style)
        assertEquals(3, r.pattern.palette.size)
        assertEquals(18 * 15, r.pattern.totalStitches)
    }

    @Test fun medianDropsGlare() {
        val a = RgbImage(2, 1, intArrayOf(0xFF102030.toInt(), 0xFF000000.toInt()))
        val glare = RgbImage(2, 1, intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt()))
        val m = Warp.median(listOf(a, a, glare))
        assertEquals(0xFF102030.toInt(), m.pixels[0])
    }

    @Test fun gridCounterOnPlainLines() {
        val profile = FloatArray(400) { if (it % 16 == 0) 100f else 2f }
        assertEquals(25, GridCounter.best(profile))
    }

    @Test fun readsColourKey() {
        val text = """
            Rose Garden
            Design size 120 x 80 stitches, 14 count Aida
            Symbol  DMC   Colour
            X       321   Red
            O       DMC 3865 Winter White
            /       blanc
            Page 2 of 4
            Stitched with 2 strands. 310 Black backstitch
        """.trimIndent()
        val codes = KeyFinder.find(text).map { it.code }
        assertTrue("321" in codes && "3865" in codes && "White" in codes && "310" in codes, codes.toString())
        assertTrue("120" !in codes && "80" !in codes && "14" !in codes && "2" !in codes && "4" !in codes, codes.toString())
    }
}
