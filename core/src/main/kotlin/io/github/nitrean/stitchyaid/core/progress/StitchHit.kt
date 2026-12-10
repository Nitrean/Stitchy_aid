package io.github.nitrean.stitchyaid.core.progress

import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.Pattern
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The kinds of stitch a tap can tick off. */
enum class StitchKind { FULL, PARTIAL, BACKSTITCH, KNOT }

/**
 * The stitch types the chart can show. The stitcher picks one or more; the others are hidden from
 * the chart and can't be marked. With full stitches hidden, small stitches get easy to hit: a tap
 * anywhere in the square (or near a line) is enough.
 */
enum class StitchFilter(val label: String) {
    FULL("Full"),
    HALF("Half"),
    QUARTER("Quarter"),
    BACKSTITCH("Backstitch"),
    KNOT("Knots & beads");

    fun allows(kind: StitchKind, part: PartialKind? = null): Boolean = when (this) {
        FULL -> kind == StitchKind.FULL
        BACKSTITCH -> kind == StitchKind.BACKSTITCH
        KNOT -> kind == StitchKind.KNOT
        HALF -> kind == StitchKind.PARTIAL && part != null && part.isHalf()
        QUARTER -> kind == StitchKind.PARTIAL && part != null && !part.isHalf()
    }

    companion object {
        /** Every type: nothing hidden. */
        val EVERY: Set<StitchFilter> = entries.toSet()

        fun typeOf(kind: StitchKind, part: PartialKind? = null): StitchFilter = when (kind) {
            StitchKind.FULL -> FULL
            StitchKind.BACKSTITCH -> BACKSTITCH
            StitchKind.KNOT -> KNOT
            StitchKind.PARTIAL -> if (part != null && part.isHalf()) HALF else QUARTER
        }

        fun shows(types: Set<StitchFilter>, kind: StitchKind, part: PartialKind? = null): Boolean = typeOf(kind, part) in types

        /** The stitch types [p] actually has, in a fixed order. */
        fun presentIn(p: Pattern): List<StitchFilter> = buildList {
            if (p.cells.any { it >= 0 }) add(FULL)
            if (p.partials.any { HALF.allows(StitchKind.PARTIAL, it.kind) }) add(HALF)
            if (p.partials.any { QUARTER.allows(StitchKind.PARTIAL, it.kind) }) add(QUARTER)
            if (p.backstitches.isNotEmpty()) add(BACKSTITCH)
            if (p.knots.isNotEmpty()) add(KNOT)
        }

        fun shows(types: Set<StitchFilter>, p: Pattern, hit: StitchHit): Boolean =
            shows(types, hit.kind, if (hit.kind == StitchKind.PARTIAL) p.partials[hit.index].kind else null)
    }
}

private fun PartialKind.isHalf() = this == PartialKind.HALF_FORWARD || this == PartialKind.HALF_BACK

/** One stitch on the chart: a full cell, a part stitch, a backstitch line or a knot or bead, by its index. */
data class StitchHit(val kind: StitchKind, val index: Int, val color: Int)

/** Works out which stitch a tap meant, from where in the cell the finger landed. */
object StitchHits {
    /**
     * The stitch at chart position ([fx], [fy]), in cells (so 2.5 is the middle of the third column).
     *
     * A backstitch line wins when the tap is within [lineReach] cells of it, because lines are thin and
     * hard to hit; otherwise a full stitch in the cell, otherwise the part stitch nearest the tap.
     * When [color] is 0 or more, only stitches of that colour count.
     */
    fun at(pattern: Pattern, fx: Float, fy: Float, lineReach: Float = 0.2f, color: Int = -1, types: Set<StitchFilter> = StitchFilter.EVERY): StitchHit? {
        val x = floor(fx).toInt()
        val y = floor(fy).toInt()
        val full = StitchFilter.FULL in types
        // With full stitches hidden, the reach is generous: anywhere near a line is close enough.
        val reach = if (!full) max(lineReach, WIDE_LINE_REACH) else lineReach
        if (StitchFilter.KNOT in types && pattern.knots.isNotEmpty()) {
            // Knots and beads are small dots on the chart: one near the finger wins over everything else.
            val knotReach = if (!full) max(KNOT_REACH, WIDE_LINE_REACH) else KNOT_REACH
            var best = -1
            var bestDist = Float.MAX_VALUE
            pattern.knots.forEachIndexed { i, k ->
                if (color >= 0 && k.color != color) return@forEachIndexed
                val d = hypot(fx - k.x, fy - k.y)
                if (d < bestDist) { bestDist = d; best = i }
            }
            if (best >= 0 && bestDist <= knotReach) return StitchHit(StitchKind.KNOT, best, pattern.knots[best].color)
        }
        if (StitchFilter.BACKSTITCH in types) {
            var bestLine = -1
            var bestDist = Float.MAX_VALUE
            pattern.backstitches.forEachIndexed { i, b ->
                if (color >= 0 && b.color != color) return@forEachIndexed
                val d = distanceToSegment(fx, fy, b.x1, b.y1, b.x2, b.y2)
                if (d < bestDist) { bestDist = d; bestLine = i }
            }
            val hasParts = StitchFilter.HALF in types || StitchFilter.QUARTER in types
            // A part stitch in the tapped square wins over a line further than the normal reach.
            val lineWins = bestLine >= 0 && (bestDist <= lineReach || (bestDist <= reach && !(hasParts && partIn(pattern, x, y, color, types))))
            if (lineWins) return StitchHit(StitchKind.BACKSTITCH, bestLine, pattern.backstitches[bestLine].color)
        }
        if (!pattern.inBounds(x, y)) return null
        val cell = pattern.index(x, y)
        val c = pattern.cells[cell]
        if (full && c >= 0 && (color < 0 || c == color)) return StitchHit(StitchKind.FULL, cell, c)
        var bestPart = -1
        var partDist = Float.MAX_VALUE
        pattern.partials.forEachIndexed { i, p ->
            if (p.x != x || p.y != y || (color >= 0 && p.color != color) || !StitchFilter.shows(types, StitchKind.PARTIAL, p.kind)) return@forEachIndexed
            val (px, py) = centreOf(p.kind)
            val d = hypot(fx - x - px, fy - y - py)
            if (d < partDist) { partDist = d; bestPart = i }
        }
        if (bestPart >= 0) return StitchHit(StitchKind.PARTIAL, bestPart, pattern.partials[bestPart].color)
        return null
    }

    private fun partIn(pattern: Pattern, x: Int, y: Int, color: Int, types: Set<StitchFilter>): Boolean =
        pattern.partials.any { it.x == x && it.y == y && (color < 0 || it.color == color) && StitchFilter.shows(types, StitchKind.PARTIAL, it.kind) }

    /**
     * Every shown stitch in [cells] (for a swipe): part stitches in those squares,
     * and backstitch lines that run through or along them.
     */
    fun inCells(pattern: Pattern, cells: Collection<Int>, types: Set<StitchFilter>, color: Int = -1): List<StitchHit> {
        val set = cells.toHashSet()
        val out = ArrayList<StitchHit>()
        if (StitchFilter.FULL in types) {
            for (i in cells) { val c = pattern.cells.getOrElse(i) { -1 }; if (c >= 0 && (color < 0 || c == color)) out += StitchHit(StitchKind.FULL, i, c) }
        }
        if (StitchFilter.HALF in types || StitchFilter.QUARTER in types) {
            pattern.partials.forEachIndexed { i, p ->
                if (pattern.index(p.x, p.y) in set && (color < 0 || p.color == color) && StitchFilter.shows(types, StitchKind.PARTIAL, p.kind)) out += StitchHit(StitchKind.PARTIAL, i, p.color)
            }
        }
        if (StitchFilter.KNOT in types) {
            pattern.knots.forEachIndexed { i, k ->
                if (color >= 0 && k.color != color) return@forEachIndexed
                val kx = floor(k.x - 0.001f).toInt().coerceAtLeast(0)
                val ky = floor(k.y - 0.001f).toInt().coerceAtLeast(0)
                // A knot on a grid corner touches up to four squares; any of them counts.
                val near = listOf(kx to ky, kx + 1 to ky, kx to ky + 1, kx + 1 to ky + 1)
                if (near.any { (nx, ny) -> pattern.inBounds(nx, ny) && pattern.index(nx, ny) in set && (nx <= k.x && k.x <= nx + 1 && ny <= k.y && k.y <= ny + 1) }) {
                    out += StitchHit(StitchKind.KNOT, i, k.color)
                }
            }
        }
        if (StitchFilter.BACKSTITCH in types) {
            pattern.backstitches.forEachIndexed { i, b ->
                if (color >= 0 && b.color != color) return@forEachIndexed
                // The line's middle, nudged into a square it touches.
                val mx = floor((b.x1 + b.x2) / 2f - 0.001f).toInt().coerceAtLeast(0)
                val my = floor((b.y1 + b.y2) / 2f - 0.001f).toInt().coerceAtLeast(0)
                val near = listOf(mx to my, mx + 1 to my, mx to my + 1, mx + 1 to my + 1)
                if (near.any { (nx, ny) -> pattern.inBounds(nx, ny) && pattern.index(nx, ny) in set }) out += StitchHit(StitchKind.BACKSTITCH, i, b.color)
            }
        }
        return out
    }

    private const val WIDE_LINE_REACH = 0.7f
    /** How close, in squares, a tap must be to a knot or bead to tick it. */
    private const val KNOT_REACH = 0.3f

    /** Where in its cell a part stitch sits, as a fraction of the cell. Halves sit in the middle. */
    fun centreOf(kind: PartialKind): Pair<Float, Float> = when (kind) {
        PartialKind.HALF_FORWARD, PartialKind.HALF_BACK -> 0.5f to 0.5f
        PartialKind.QUARTER_TOP_LEFT -> 0.25f to 0.25f
        PartialKind.QUARTER_TOP_RIGHT -> 0.75f to 0.25f
        PartialKind.QUARTER_BOTTOM_LEFT -> 0.25f to 0.75f
        PartialKind.QUARTER_BOTTOM_RIGHT -> 0.75f to 0.75f
    }

    fun distanceToSegment(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val len2 = dx * dx + dy * dy
        if (len2 == 0f) return hypot(px - x1, py - y1)
        val t = max(0f, min(1f, ((px - x1) * dx + (py - y1) * dy) / len2))
        return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
    }

    /**
     * The cells a finger passed over while swiping from ([ax], [ay]) to ([bx], [by]), in order,
     * with no gaps even when the finger moved fast.
     */
    fun cellsAlong(ax: Int, ay: Int, bx: Int, by: Int): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var x = ax
        var y = ay
        val dx = kotlin.math.abs(bx - ax)
        val dy = -kotlin.math.abs(by - ay)
        val sx = if (ax < bx) 1 else -1
        val sy = if (ay < by) 1 else -1
        var err = dx + dy
        while (true) {
            out += x to y
            if (x == bx && y == by) break
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; x += sx }
            if (e2 <= dx) { err += dx; y += sy }
        }
        return out
    }
}
