package io.github.nitrean.stitchyaid.core.pdf

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Where a chart's squares are on a page: the top-left corner, the size of one square and how many. */
data class ChartGrid(
    val x0: Float, val y0: Float,
    val pitchX: Float, val pitchY: Float,
    val cols: Int, val rows: Int,
    /** The ways of finding the grid that agreed with the answer (lines, coloured squares, symbols). */
    val agreeing: List<String>,
    /** The ways that were tried and found a grid. */
    val tried: List<String>,
) {
    val right: Float get() = x0 + cols * pitchX
    val bottom: Float get() = y0 + rows * pitchY
    fun col(x: Float): Int = floor((x - x0) / pitchX).toInt()
    fun row(y: Float): Int = floor((y - y0) / pitchY).toInt()
    fun inside(x: Float, y: Float): Boolean = x >= x0 && y >= y0 && x < right && y < bottom
}

/**
 * Finds the chart grid three separate ways and checks them against each other:
 * 1. the grid lines (evenly spaced lines),
 * 2. the coloured squares (evenly spaced squares of one size),
 * 3. the symbols (characters sitting on an even lattice).
 * A grid is only trusted when at least two ways agree, or when one way is very clear.
 */
object GridFinder {
    /** A run of evenly spaced positions. */
    data class Run(val start: Float, val pitch: Float, val count: Int) {
        val end: Float get() = start + pitch * (count - 1)
    }

    private class Axis(val pitch: Float, val origin: Float, val lo: Float, val hi: Float, val strength: Int)
    private class PassResult(val name: String, val x: Axis, val y: Axis)

    const val MIN_PITCH = 2.5f
    const val MAX_PITCH = 60f

    fun find(page: VectorPage): ChartGrid? {
        val passes = listOfNotNull(fromLines(page), fromSquares(page), fromGlyphs(page))
        if (passes.isEmpty()) return null
        // Pick the pair of passes that agree; failing that, the strongest single pass.
        fun agree(a: Axis, b: Axis) = abs(a.pitch - b.pitch) <= 0.04f * max(a.pitch, b.pitch) && phaseClose(a.origin, b.origin, a.pitch)
        var best: PassResult? = null
        var bestAgree = emptyList<String>()
        for (p in passes) {
            val agreeing = passes.filter { q -> q === p || (agree(p.x, q.x) && agree(p.y, q.y)) }
            val better = agreeing.size > bestAgree.size ||
                (agreeing.size == bestAgree.size && best != null && p.x.strength + p.y.strength > best.x.strength + best.y.strength)
            if (best == null || better) { best = p; bestAgree = agreeing.map { it.name } }
        }
        val b = best ?: return null
        val agreeing = passes.filter { it.name in bestAgree }
        // A single pass is only trusted when it is clear: many evenly spaced items both ways.
        if (agreeing.size < 2 && (b.x.strength < 8 || b.y.strength < 8)) return null
        // Lines give the most exact positions, then squares, then symbols.
        val lead = agreeing.firstOrNull { it.name == LINES } ?: agreeing.firstOrNull { it.name == SQUARES } ?: b
        val px = lead.x.pitch; val py = lead.y.pitch
        // The chart's edges come from the lead pass: grid lines mark the chart exactly, while
        // symbols and squares can carry on into the colour key below it.
        val lo = lead.x.lo; val hi = lead.x.hi
        val top = lead.y.lo; val bottom = lead.y.hi
        // Line up the start with the lead pass's lattice.
        val x0 = snapDown(lo, lead.x.origin, px)
        val y0 = snapDown(top, lead.y.origin, py)
        val cols = ((hi - x0) / px).roundToInt()
        val rows = ((bottom - y0) / py).roundToInt()
        if (cols < 2 || rows < 2) return null
        return ChartGrid(x0, y0, px, py, cols, rows, agreeing.map { it.name }, passes.map { it.name })
    }

    const val LINES = "grid lines"
    const val SQUARES = "coloured squares"
    const val SYMBOLS = "symbols"

    private fun phaseClose(a: Float, b: Float, pitch: Float): Boolean {
        val d = ((a - b) / pitch) - floor((a - b) / pitch)
        return d < 0.3f || d > 0.7f
    }

    private fun snapDown(v: Float, origin: Float, pitch: Float): Float {
        val k = ((v - origin) / pitch).roundToInt()
        return origin + k * pitch
    }

    /** Pass 1: evenly spaced lines. Grid lines drawn as thin filled boxes count too. */
    private fun fromLines(page: VectorPage): PassResult? {
        val hs = ArrayList<Float>(); val vs = ArrayList<Float>()
        val hSpan = ArrayList<Pair<Float, Float>>(); val vSpan = ArrayList<Pair<Float, Float>>()
        for (s in page.strokes) {
            if (s.length < 1f) continue
            if (s.horizontal) { hs += (s.y1 + s.y2) / 2; hSpan += s.left to s.right }
            else if (s.vertical) { vs += (s.x1 + s.x2) / 2; vSpan += s.top to s.bottom }
        }
        for (f in page.fills) {
            if (!f.isRect) continue
            if (f.height < 1.2f && f.width > f.height * 4) { hs += (f.top + f.bottom) / 2; hSpan += f.left to f.right }
            else if (f.width < 1.2f && f.height > f.width * 4) { vs += (f.left + f.right) / 2; vSpan += f.top to f.bottom }
        }
        val rx = bestRun(vs) ?: return null
        val ry = bestRun(hs) ?: return null
        if (rx.count < 3 || ry.count < 3) return null
        return PassResult(LINES, Axis(rx.pitch, rx.start, rx.start, rx.end, rx.count), Axis(ry.pitch, ry.start, ry.start, ry.end, ry.count))
    }

    /** Pass 2: coloured squares of one size, evenly spaced. */
    private fun fromSquares(page: VectorPage): PassResult? {
        val sq = page.fills.filter { f ->
            f.isRect && f.width >= MIN_PITCH * 0.6f && f.width <= MAX_PITCH && abs(f.width - f.height) <= 0.08f * max(f.width, f.height) && !isPaper(f.rgb)
        }
        if (sq.size < 6) return null
        val rx = bestRun(sq.map { it.left }) ?: return null
        val ry = bestRun(sq.map { it.top }) ?: return null
        val onX = sq.filter { phaseClose(it.left, rx.start, rx.pitch) }
        val onY = sq.filter { phaseClose(it.top, ry.start, ry.pitch) }
        if (onX.isEmpty() || onY.isEmpty()) return null
        // Squares may be drawn a little smaller than the cell; the cell runs to the next square.
        return PassResult(
            SQUARES,
            Axis(rx.pitch, rx.start, onX.minOf { it.left }, onX.maxOf { it.left } + rx.pitch, onX.size),
            Axis(ry.pitch, ry.start, onY.minOf { it.top }, onY.maxOf { it.top } + ry.pitch, onY.size),
        )
    }

    /** Pass 3: symbols sitting on an even lattice. */
    private fun fromGlyphs(page: VectorPage): PassResult? {
        val gs = page.glyphs.filter { it.w > 0.5f && it.h > 0.5f && it.h <= MAX_PITCH }
        if (gs.size < 6) return null
        val rx = bestRun(gs.map { it.cx }, clusterTol = 0.6f) ?: return null
        val ry = bestRun(gs.map { it.cy }, clusterTol = 0.6f) ?: return null
        val on = gs.filter { phaseClose(it.cx, rx.start, rx.pitch) && phaseClose(it.cy, ry.start, ry.pitch) && it.h <= max(rx.pitch, ry.pitch) * 1.3f }
        if (on.size < 6) return null
        return PassResult(
            SYMBOLS,
            Axis(rx.pitch, rx.start - rx.pitch / 2, on.minOf { it.cx } - rx.pitch / 2, on.maxOf { it.cx } + rx.pitch / 2, rx.count),
            Axis(ry.pitch, ry.start - ry.pitch / 2, on.minOf { it.cy } - ry.pitch / 2, on.maxOf { it.cy } + ry.pitch / 2, ry.count),
        )
    }

    /**
     * The longest run of evenly spaced positions. Positions closer than [clusterTol] are one.
     * Gaps of a whole number of steps are allowed (a row of empty squares has no symbols).
     */
    fun bestRun(values: List<Float>, clusterTol: Float = 0.35f): Run? {
        if (values.size < 3) return null
        val sorted = values.sorted()
        val uniq = ArrayList<Float>()
        var groupStart = sorted[0]; var sum = sorted[0]; var n = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] - groupStart <= clusterTol) { sum += sorted[i]; n++ }
            else { uniq += sum / n; groupStart = sorted[i]; sum = sorted[i]; n = 1 }
        }
        uniq += sum / n
        if (uniq.size < 3) return null
        // The most common step between neighbours (within 3%) is the square size.
        val diffs = (1 until uniq.size).map { uniq[it] - uniq[it - 1] }.filter { it in MIN_PITCH..MAX_PITCH }
        if (diffs.isEmpty()) return null
        var pitch = 0f; var votes = 0
        for (d in diffs) {
            val c = diffs.count { abs(it - d) <= d * 0.03f }
            if (c > votes || (c == votes && d < pitch)) { votes = c; pitch = d }
        }
        if (votes < 2) return null
        pitch = diffs.filter { abs(it - pitch) <= pitch * 0.03f }.average().toFloat()
        // Longest chain where every step is a whole number of squares (at most 12 missing).
        var bestStart = 0; var bestLen = 1; var bestEnd = 0
        var start = 0; var members = 1
        for (i in 1 until uniq.size) {
            val steps = (uniq[i] - uniq[i - 1]) / pitch
            val k = steps.roundToInt()
            if (k in 1..12 && abs(steps - k) <= 0.06f * max(1, k)) {
                members++
            } else {
                start = i; members = 1
            }
            if (members > bestLen) { bestLen = members; bestStart = start; bestEnd = i }
        }
        if (bestLen < 3) return null
        val s = uniq[bestStart]; val e = uniq[bestEnd]
        val count = ((e - s) / pitch).roundToInt() + 1
        val refined = if (count > 1) (e - s) / (count - 1) else pitch
        return Run(s, refined, min(count, 2000)).takeIf { bestLen >= 3 }
    }

    fun isPaper(rgb: Int): Boolean {
        val r = (rgb shr 16) and 0xFF; val g = (rgb shr 8) and 0xFF; val b = rgb and 0xFF
        return r > 236 && g > 236 && b > 236
    }
}
