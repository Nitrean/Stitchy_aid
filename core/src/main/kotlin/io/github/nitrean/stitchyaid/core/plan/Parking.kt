package io.github.nitrean.stitchyaid.core.plan

import io.github.nitrean.stitchyaid.core.model.Pattern
import kotlin.math.max

/** Where to park one thread: the next stitch of its colour just outside the working area. */
data class ParkSpot(val color: Int, val cell: Int, val x: Int, val y: Int, val leftInArea: Int)

/** A thread used in the working area, with how much of it is left there. */
data class AreaColour(val color: Int, val total: Int, val left: Int)

/**
 * Parking: work one area at a time (a row, a column, a 10 × 10 block, any rectangle), and when a
 * colour is done in the area, bring the needle up at that colour's next stitch outside it and leave
 * the thread there. The next area then starts with every thread already in place.
 */
object Parking {
    /** Every colour in [area] (left, top, right, bottom, inclusive) with its stitches in total and still to do. */
    fun coloursIn(pattern: Pattern, area: List<Int>, isDone: (Int) -> Boolean): List<AreaColour> {
        val total = IntArray(pattern.palette.size)
        val left = IntArray(pattern.palette.size)
        val (l, t, r, b) = clamp(pattern, area) ?: return emptyList()
        for (y in t..b) for (x in l..r) {
            val i = pattern.index(x, y)
            val c = pattern.cells[i]
            if (c < 0) continue
            total[c]++
            if (!isDone(i)) left[c]++
        }
        return total.indices.filter { total[it] > 0 }.map { AreaColour(it, total[it], left[it]) }
            .sortedWith(compareByDescending<AreaColour> { it.left > 0 }.thenByDescending { it.total })
    }

    /**
     * For each colour used in [area], the stitch to park it at: the nearest stitch of that colour
     * outside the area that isn't done yet. Ties go to the stitch to the right or below, the way the
     * next area usually lies. Colours with nothing left outside the area get no spot: their thread
     * can be finished off.
     */
    fun spots(pattern: Pattern, area: List<Int>, isDone: (Int) -> Boolean): List<ParkSpot> {
        val colours = coloursIn(pattern, area, isDone)
        if (colours.isEmpty()) return emptyList()
        val (l, t, r, b) = clamp(pattern, area)!!
        val wanted = BooleanArray(pattern.palette.size)
        colours.forEach { wanted[it.color] = true }
        val best = IntArray(pattern.palette.size) { -1 }
        val bestDist = IntArray(pattern.palette.size) { Int.MAX_VALUE }
        val bestAhead = BooleanArray(pattern.palette.size)
        for (y in 0 until pattern.height) for (x in 0 until pattern.width) {
            if (x in l..r && y in t..b) continue
            val i = pattern.index(x, y)
            val c = pattern.cells[i]
            if (c < 0 || !wanted[c] || isDone(i)) continue
            val dx = if (x < l) l - x else if (x > r) x - r else 0
            val dy = if (y < t) t - y else if (y > b) y - b else 0
            val d = max(dx, dy)
            val ahead = x > r || y > b
            if (d < bestDist[c] || (d == bestDist[c] && ahead && !bestAhead[c])) {
                bestDist[c] = d; best[c] = i; bestAhead[c] = ahead
            }
        }
        return colours.mapNotNull { ac ->
            val i = best[ac.color]
            if (i < 0) null else ParkSpot(ac.color, i, i % pattern.width, i / pattern.width, ac.left)
        }
    }

    /** A row, a column or a [size] × [size] block that holds [cell], as a working area. */
    fun rowAt(pattern: Pattern, cell: Int): List<Int> = (cell / pattern.width).let { listOf(0, it, pattern.width - 1, it) }
    fun columnAt(pattern: Pattern, cell: Int): List<Int> = (cell % pattern.width).let { listOf(it, 0, it, pattern.height - 1) }
    fun blockAt(pattern: Pattern, cell: Int, size: Int = 10): List<Int> {
        val x = cell % pattern.width / size * size
        val y = cell / pattern.width / size * size
        return listOf(x, y, minOf(pattern.width - 1, x + size - 1), minOf(pattern.height - 1, y + size - 1))
    }

    /**
     * The area of the same size next along: to the right, or back to the left edge and down when the
     * row of areas is finished, like reading a page. Null after the last one.
     */
    fun nextArea(pattern: Pattern, area: List<Int>): List<Int>? {
        val (l, t, r, b) = clamp(pattern, area) ?: return null
        val w = r - l + 1
        val h = b - t + 1
        return when {
            r + 1 < pattern.width -> listOf(r + 1, t, minOf(pattern.width - 1, r + w), b)
            b + 1 < pattern.height -> listOf(0, b + 1, minOf(pattern.width - 1, w - 1), minOf(pattern.height - 1, b + h))
            else -> null
        }
    }

    private fun clamp(pattern: Pattern, area: List<Int>): List<Int>? {
        if (area.size != 4) return null
        val l = area[0].coerceIn(0, pattern.width - 1)
        val t = area[1].coerceIn(0, pattern.height - 1)
        val r = area[2].coerceIn(0, pattern.width - 1)
        val b = area[3].coerceIn(0, pattern.height - 1)
        return if (r < l || b < t) null else listOf(l, t, r, b)
    }
}
