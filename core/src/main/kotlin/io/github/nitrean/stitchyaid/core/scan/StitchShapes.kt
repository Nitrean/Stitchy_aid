package io.github.nitrean.stitchyaid.core.scan

import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.model.PartialKind
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Tells half, quarter and back stitches apart from full stitches on a straightened chart.
 *
 * Charts draw them in a few common ways, and these are what is looked for:
 * - **Half stitch:** half of the square filled as a triangle, cut along one diagonal, or a thick
 *   coloured line from corner to corner.
 * - **Quarter stitch:** only one corner quarter of the square filled (or, on black and white charts,
 *   a small symbol tucked into one corner).
 * - **Three-quarter stitch:** three quarters filled. Stored as a half stitch plus a quarter stitch.
 * - **Backstitch:** a line along the grid that is clearly thicker (or more colourful) than the
 *   grid lines, or a thin line across an otherwise empty square.
 */
object StitchShapes {
    /** One fractional stitch found in a square, with the colour it was drawn in. */
    class Part(val kind: PartialKind, val rgb: Int)

    /** A short backstitch line in squares (grid points), with its colour. */
    class Line(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val rgb: Int)

    /** What a square holds. [parts] is empty for a plain full or empty square; [diagonal] is a backstitch across it. */
    class CellShape(val parts: List<Part>, val diagonal: Line? = null)

    private const val SOLID = 0.68f
    private const val EMPTY = 0.12f
    private const val EMPTY_QUARTER = 0.2f

    /** The paper's brightness: almost every chart is printed on white or near white. */
    fun paperLuma(img: RgbImage): Int {
        val lum = IntArray(img.pixels.size) { ChartFinder.luma(img.pixels[it]) }
        return ChartFinder.percentile(lum, 0.95)
    }

    /**
     * Looks at one square. [symbols] is true for black and white symbol charts, where the
     * ink is a symbol rather than a filled colour. Returns null for an ordinary square.
     */
    fun cell(img: RgbImage, cx: Int, cy: Int, across: Int, down: Int, inset: Float, paper: Int, symbols: Boolean): CellShape? {
        val x0f = img.width.toFloat() * cx / across; val x1f = img.width.toFloat() * (cx + 1) / across
        val y0f = img.height.toFloat() * cy / down; val y1f = img.height.toFloat() * (cy + 1) / down
        // A smaller inset than for colours: the corners matter here.
        val ins = (inset * 0.6f).coerceIn(0.06f, 0.2f)
        val x0 = (x0f + (x1f - x0f) * ins).toInt(); val x1 = max(x0 + 2, (x1f - (x1f - x0f) * ins).roundToInt()).coerceAtMost(img.width)
        val y0 = (y0f + (y1f - y0f) * ins).toInt(); val y1 = max(y0 + 2, (y1f - (y1f - y0f) * ins).roundToInt()).coerceAtMost(img.height)
        val w = x1 - x0; val h = y1 - y0
        if (w < 4 || h < 4) return null

        val q = Region(); val qs = Array(4) { Region() }
        val tUL = Region(); val tLR = Region(); val tUR = Region(); val tLL = Region()
        val bandF = Region(); val bandB = Region()
        val corner = Array(4) { Region() }
        var inkMinU = 1f; var inkMaxU = 0f; var inkMinV = 1f; var inkMaxV = 0f
        for (y in y0 until y1) for (x in x0 until x1) {
            val p = img.pixels[y * img.width + x]
            val l = ChartFinder.luma(p)
            val filled = if (symbols) l < paper - 45 else (l < paper - 38 || ChartFinder.chroma(p) > 34)
            val u = (x - x0 + 0.5f) / w; val v = (y - y0 + 0.5f) / h
            q.add(filled, p)
            qs[(if (u >= 0.5f) 1 else 0) + (if (v >= 0.5f) 2 else 0)].add(filled, p)
            val f = u + v - 1f; val b = u - v
            if (f < -0.1f) tUL.add(filled, p) else if (f > 0.1f) tLR.add(filled, p)
            if (b > 0.1f) tUR.add(filled, p) else if (b < -0.1f) tLL.add(filled, p)
            if (abs(f) < 0.12f) bandF.add(filled, p)
            if (abs(b) < 0.12f) bandB.add(filled, p)
            if (u < 0.3f && v < 0.3f) corner[0].add(filled, p)
            if (u > 0.7f && v < 0.3f) corner[1].add(filled, p)
            if (u < 0.3f && v > 0.7f) corner[2].add(filled, p)
            if (u > 0.7f && v > 0.7f) corner[3].add(filled, p)
            if (filled) { inkMinU = min(inkMinU, u); inkMaxU = max(inkMaxU, u); inkMinV = min(inkMinV, v); inkMaxV = max(inkMaxV, v) }
        }
        val all = q.fill
        if (all < 0.015f) return null

        // A triangle filled on one side of a diagonal and empty on the other: a half stitch.
        fun half(a: Region, b: Region, kind: PartialKind): CellShape? = when {
            a.fill >= SOLID && b.fill <= EMPTY -> CellShape(listOf(Part(kind, a.colour())))
            b.fill >= SOLID && a.fill <= EMPTY -> CellShape(listOf(Part(kind, b.colour())))
            else -> null
        }
        half(tUL, tLR, PartialKind.HALF_FORWARD)?.let { return it }
        half(tUR, tLL, PartialKind.HALF_BACK)?.let { return it }

        // Quarters are judged a little more loosely: their edges never line up exactly with the print.
        val solid = qs.map { it.fill >= SOLID }
        val empty = qs.map { it.fill <= EMPTY_QUARTER }
        if (!symbols) {
            // One quarter filled.
            if (solid.count { it } == 1 && empty.count { it } == 3) {
                val i = solid.indexOf(true)
                return CellShape(listOf(Part(QUARTERS[i], qs[i].colour())))
            }
            // Three quarters filled: a half stitch through the far corner plus a quarter.
            if (solid.count { it } == 3 && empty.count { it } == 1) {
                val e = empty.indexOf(true)
                val opposite = 3 - e
                val halfKind = if (e == 1 || e == 2) PartialKind.HALF_BACK else PartialKind.HALF_FORWARD
                val rgb = qs[opposite].colour()
                return CellShape(listOf(Part(halfKind, rgb), Part(QUARTERS[opposite], rgb)))
            }
            // A line from corner to corner with the other two corners empty.
            fun line(band: Region, offA: Region, offB: Region, forward: Boolean): CellShape? {
                if (band.fill < 0.55f || offA.fill > EMPTY || offB.fill > EMPTY) return null
                return if (all > 0.24f) {
                    CellShape(listOf(Part(if (forward) PartialKind.HALF_FORWARD else PartialKind.HALF_BACK, band.colour())))
                } else {
                    val l = if (forward) Line(cx.toFloat(), cy + 1f, cx + 1f, cy.toFloat(), band.colour())
                    else Line(cx.toFloat(), cy.toFloat(), cx + 1f, cy + 1f, band.colour())
                    CellShape(emptyList(), l)
                }
            }
            line(bandF, corner[0], corner[3], forward = true)?.let { return it }
            line(bandB, corner[1], corner[2], forward = false)?.let { return it }
        } else {
            // Black and white charts: a small symbol that sits wholly inside one corner quarter.
            val spanU = inkMaxU - inkMinU; val spanV = inkMaxV - inkMinV
            if (all > 0.03f && spanU < 0.5f && spanV < 0.5f) {
                val left = inkMaxU <= 0.55f; val right = inkMinU >= 0.45f
                val top = inkMaxV <= 0.55f; val bottom = inkMinV >= 0.45f
                val i = when {
                    top && left -> 0; top && right -> 1; bottom && left -> 2; bottom && right -> 3; else -> -1
                }
                if (i >= 0) return CellShape(listOf(Part(QUARTERS[i], qs[i].colour())))
            }
        }
        return null
    }

    private val QUARTERS = arrayOf(
        PartialKind.QUARTER_TOP_LEFT, PartialKind.QUARTER_TOP_RIGHT,
        PartialKind.QUARTER_BOTTOM_LEFT, PartialKind.QUARTER_BOTTOM_RIGHT,
    )

    /** Counts pixels and keeps the colours of the filled ones. */
    private class Region {
        var n = 0; var filledN = 0
        private val r = ArrayList<Int>()
        fun add(filled: Boolean, p: Int) { n++; if (filled) { filledN++; r += p } }
        val fill: Float get() = if (n == 0) 0f else filledN.toFloat() / n
        fun colour(): Int {
            if (r.isEmpty()) return 0
            fun med(shift: Int): Int { val a = IntArray(r.size) { (r[it] shr shift) and 0xFF }; a.sort(); return a[a.size / 2] }
            return (med(16) shl 16) or (med(8) shl 8) or med(0)
        }
    }

    /**
     * Finds backstitch along the grid lines: an edge between two squares whose line is clearly
     * thicker than that grid line is elsewhere, or clearly coloured where the grid is grey.
     * The outer border is left out, since it is always drawn thick.
     */
    fun gridLines(img: RgbImage, across: Int, down: Int): List<Line> {
        val sx = img.width.toFloat() / across; val sy = img.height.toFloat() / down
        if (sx < 5f || sy < 5f) return emptyList()
        val hThick = Array(down + 1) { IntArray(across) }
        val hRgb = Array(down + 1) { IntArray(across) }
        val vThick = Array(across + 1) { IntArray(down) }
        val vRgb = Array(across + 1) { IntArray(down) }
        for (j in 1 until down) for (i in 0 until across) {
            val (t, c) = edge(img, horizontal = true, line = j * sy, from = i * sx, len = sx, cross = sy)
            hThick[j][i] = t; hRgb[j][i] = c
        }
        for (i in 1 until across) for (j in 0 until down) {
            val (t, c) = edge(img, horizontal = false, line = i * sx, from = j * sy, len = sy, cross = sx)
            vThick[i][j] = t; vRgb[i][j] = c
        }
        val minorBase = medianOf((1 until down).filter { it % 10 != 0 }.flatMap { hThick[it].toList() } + (1 until across).filter { it % 10 != 0 }.flatMap { vThick[it].toList() })
        val majorBase = medianOf((1 until down).filter { it % 10 == 0 }.flatMap { hThick[it].toList() } + (1 until across).filter { it % 10 == 0 }.flatMap { vThick[it].toList() })
        val extra = max(2, ceil(min(sx, sy) * 0.09f).toInt())
        val out = ArrayList<Line>()
        fun isLine(thick: Int, rgb: Int, lineMedian: Int, major: Boolean): Boolean {
            val base = min(lineMedian, if (major && majorBase >= 0) majorBase else max(0, minorBase))
            return thick >= base + extra || (thick >= max(1, base) && thick > 0 && ChartFinder.chroma(rgb) > 70)
        }
        for (j in 1 until down) {
            val med = medianOf(hThick[j].toList())
            for (i in 0 until across) if (isLine(hThick[j][i], hRgb[j][i], med, j % 10 == 0)) out += Line(i.toFloat(), j.toFloat(), i + 1f, j.toFloat(), hRgb[j][i])
        }
        for (i in 1 until across) {
            val med = medianOf(vThick[i].toList())
            for (j in 0 until down) if (isLine(vThick[i][j], vRgb[i][j], med, i % 10 == 0)) out += Line(i.toFloat(), j.toFloat(), i.toFloat(), j + 1f, vRgb[i][j])
        }
        val edges = (down - 1) * across + (across - 1) * down
        // When a large share of the grid reads as backstitch, the grid itself was misread: keep none.
        return if (edges > 0 && out.size > edges * 0.22) emptyList() else out
    }

    /** How many pixels thick the line along one edge is, and its colour. */
    private fun edge(img: RgbImage, horizontal: Boolean, line: Float, from: Float, len: Float, cross: Float): Pair<Int, Int> {
        val reach = max(2, (cross * 0.22f).roundToInt())
        // Compare with the squares just beside the line, so a colour change further in doesn't count.
        val sideOff = (reach + 1).toFloat()
        val thick = IntArray(5)
        val dark = ArrayList<Int>()
        val fractions = floatArrayOf(0.25f, 0.38f, 0.5f, 0.62f, 0.75f)
        fun px(along: Float, across: Float): Int {
            val x = (if (horizontal) along else across).roundToInt().coerceIn(0, img.width - 1)
            val y = (if (horizontal) across else along).roundToInt().coerceIn(0, img.height - 1)
            return img.pixels[y * img.width + x]
        }
        for ((k, f) in fractions.withIndex()) {
            val a = from + len * f
            val refA = ChartFinder.luma(px(a, line - sideOff)); val refB = ChartFinder.luma(px(a, line + sideOff))
            var n = 0
            for (d in -reach..reach) {
                val p = px(a, line + d)
                val ref = when { d < 0 -> refA; d > 0 -> refB; else -> max(refA, refB) }
                if (ChartFinder.luma(p) < ref - 50) { n++; dark += p }
            }
            thick[k] = n
        }
        thick.sort()
        val rgb = if (dark.isEmpty()) 0 else {
            fun med(shift: Int): Int { val a = IntArray(dark.size) { (dark[it] shr shift) and 0xFF }; a.sort(); return a[a.size / 2] }
            (med(16) shl 16) or (med(8) shl 8) or med(0)
        }
        return thick[2] to rgb
    }

    private fun medianOf(v: List<Int>): Int = if (v.isEmpty()) -1 else v.sorted()[v.size / 2]

    /**
     * Joins short pieces that carry on in a straight line in the same colour into longer lines,
     * so a backstitch outline reads as a few long stitches rather than hundreds of tiny ones.
     */
    fun <T> join(lines: List<T>, x1: (T) -> Float, y1: (T) -> Float, x2: (T) -> Float, y2: (T) -> Float, colour: (T) -> Int, make: (Float, Float, Float, Float, Int) -> T): List<T> {
        data class Seg(val ax: Int, val ay: Int, val bx: Int, val by: Int, val c: Int, val dx: Int, val dy: Int)
        // Work in half squares so the points are whole numbers.
        val segs = lines.map { l ->
            var ax = (x1(l) * 2).roundToInt(); var ay = (y1(l) * 2).roundToInt()
            var bx = (x2(l) * 2).roundToInt(); var by = (y2(l) * 2).roundToInt()
            if (bx < ax || (bx == ax && by < ay)) { val tx = ax; val ty = ay; ax = bx; ay = by; bx = tx; by = ty }
            val g = gcd(abs(bx - ax), abs(by - ay)).coerceAtLeast(1)
            Seg(ax, ay, bx, by, colour(l), (bx - ax) / g, (by - ay) / g)
        }
        val byStart = HashMap<List<Int>, Int>()
        segs.forEachIndexed { i, s -> byStart.putIfAbsent(listOf(s.ax, s.ay, s.dx, s.dy, s.c), i) }
        val byEnd = HashMap<List<Int>, Int>()
        segs.forEachIndexed { i, s -> byEnd.putIfAbsent(listOf(s.bx, s.by, s.dx, s.dy, s.c), i) }
        val used = BooleanArray(segs.size)
        val out = ArrayList<T>()
        for (i in segs.indices) {
            if (used[i]) continue
            used[i] = true
            var s = segs[i]
            var ax = s.ax; var ay = s.ay; var bx = s.bx; var by = s.by
            while (true) {
                val n = byStart[listOf(bx, by, s.dx, s.dy, s.c)] ?: break
                if (used[n]) break
                used[n] = true; bx = segs[n].bx; by = segs[n].by
            }
            while (true) {
                val n = byEnd[listOf(ax, ay, s.dx, s.dy, s.c)] ?: break
                if (used[n]) break
                used[n] = true; ax = segs[n].ax; ay = segs[n].ay
            }
            out += make(ax / 2f, ay / 2f, bx / 2f, by / 2f, s.c)
        }
        return out
    }

    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}
