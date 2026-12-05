package io.github.nitrean.stitchyaid.core.progress

import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.Pattern
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The three kinds of stitch a tap can tick off. */
enum class StitchKind { FULL, PARTIAL, BACKSTITCH }

/** One stitch on the chart: a full cell, a part stitch or a backstitch line, by its index. */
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
    fun at(pattern: Pattern, fx: Float, fy: Float, lineReach: Float = 0.2f, color: Int = -1): StitchHit? {
        val x = floor(fx).toInt()
        val y = floor(fy).toInt()
        var bestLine = -1
        var bestDist = Float.MAX_VALUE
        pattern.backstitches.forEachIndexed { i, b ->
            if (color >= 0 && b.color != color) return@forEachIndexed
            val d = distanceToSegment(fx, fy, b.x1, b.y1, b.x2, b.y2)
            if (d < bestDist) { bestDist = d; bestLine = i }
        }
        if (bestLine >= 0 && bestDist <= lineReach) return StitchHit(StitchKind.BACKSTITCH, bestLine, pattern.backstitches[bestLine].color)
        if (!pattern.inBounds(x, y)) return null
        val cell = pattern.index(x, y)
        val c = pattern.cells[cell]
        if (c >= 0 && (color < 0 || c == color)) return StitchHit(StitchKind.FULL, cell, c)
        var bestPart = -1
        var partDist = Float.MAX_VALUE
        pattern.partials.forEachIndexed { i, p ->
            if (p.x != x || p.y != y || (color >= 0 && p.color != color)) return@forEachIndexed
            val (px, py) = centreOf(p.kind)
            val d = hypot(fx - x - px, fy - y - py)
            if (d < partDist) { partDist = d; bestPart = i }
        }
        if (bestPart >= 0) return StitchHit(StitchKind.PARTIAL, bestPart, pattern.partials[bestPart].color)
        return null
    }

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
