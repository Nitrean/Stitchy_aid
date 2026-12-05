package io.github.nitrean.stitchyaid.core.pdf

import kotlin.math.max
import kotlin.math.min

/** Where one page's squares go in the whole chart, and how that was decided. */
class Placement(val piece: PagePiece, val x: Int, val y: Int, val how: String)

class JoinResult(
    val placements: List<Placement>,
    val width: Int,
    val height: Int,
    /** Squares two pages both drew but with different threads. */
    val conflicts: Int,
    /** Squares two pages both drew (overlaps), and how many of them matched. */
    val overlapCells: Int,
    val overlapMatches: Int,
    val notes: List<String>,
)

/**
 * Joins a chart printed over several pages into one. Three separate ways are used and checked
 * against each other:
 * 1. **Printed numbers:** the row and column numbers along each page's edges say exactly where it goes.
 * 2. **Overlaps:** many patterns repeat a few rows or columns on the next page; matching them finds the join.
 * 3. **Seams:** pages laid out in reading order, choosing the layout where neighbouring edges carry on best.
 */
object PageJoiner {
    fun join(pieces: List<PagePiece>): JoinResult {
        require(pieces.isNotEmpty())
        if (pieces.size == 1) return merge(listOf(Placement(pieces[0], 0, 0, "single page")), emptyList())
        val notes = ArrayList<String>()

        val byNumbers: List<Placement>? = if (pieces.all { it.colOffset != null && it.rowOffset != null }) {
            pieces.map { Placement(it, it.colOffset!!, it.rowOffset!!, "printed numbers") }
        } else null
        val byPicture = layoutByContent(pieces)

        val chosen: List<Placement> = when {
            byNumbers == null -> {
                notes += "The pages have no row and column numbers, so they were joined by matching their edges."
                byPicture
            }
            sameLayout(byNumbers, byPicture) -> {
                notes += "The printed numbers and the page edges agree on how the pages join."
                byNumbers
            }
            else -> {
                val numbers = check(byNumbers); val picture = check(byPicture)
                // Numbers win, unless the drawing shows a clear, one-of-a-kind overlap they miss,
                // or they make overlapping squares disagree while the matched join doesn't.
                val clearOverlap = byPicture.any { it.how == "matching overlap" } && picture.first >= 0.97f
                if (clearOverlap || (numbers.second >= 10 && numbers.first < 0.8f && picture.first >= 0.95f)) {
                    notes += "The printed numbers didn't line up with the drawing, so the pages were joined by matching their edges. Please check the joins."
                    byPicture
                } else if (byPicture.none { it.how == "matching overlap" }) {
                    // The edge-matching layout was only a guess from how edges carry on, so it is no evidence against the numbers.
                    notes += if (numbers.second > 0 && numbers.first >= 0.95f) "The printed numbers and the repeated squares agree on how the pages join."
                    else "The pages were joined by their printed numbers."
                    byNumbers
                } else {
                    notes += "The pages were joined by their printed numbers. Matching the edges suggested a different join, so please check the joins."
                    byNumbers
                }
            }
        }
        return merge(chosen, notes)
    }

    /** How well overlapping squares agree in a layout: (share that match, how many overlap). */
    private fun check(ps: List<Placement>): Pair<Float, Int> {
        var same = 0; var both = 0
        for (i in ps.indices) for (j in i + 1 until ps.size) {
            val (s, n) = overlapScore(ps[i].piece, ps[j].piece, ps[j].x - ps[i].x, ps[j].y - ps[i].y)
            same += s; both += n
        }
        return (if (both == 0) 1f else same.toFloat() / both) to both
    }

    private fun sameLayout(a: List<Placement>, b: List<Placement>): Boolean {
        val ax = a.minOf { it.x }; val ay = a.minOf { it.y }; val bx = b.minOf { it.x }; val by = b.minOf { it.y }
        return a.indices.all { a[it].x - ax == b[it].x - bx && a[it].y - ay == b[it].y - by }
    }

    /** Squares both pages draw at this offset of [b] from [a]: (how many match, how many both draw). */
    fun overlapScore(a: PagePiece, b: PagePiece, dx: Int, dy: Int): Pair<Int, Int> {
        val x0 = max(0, dx); val x1 = min(a.cols, dx + b.cols)
        val y0 = max(0, dy); val y1 = min(a.rows, dy + b.rows)
        var same = 0; var both = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val ia = a.ids[y * a.cols + x]; val ib = b.ids[(y - dy) * b.cols + (x - dx)]
            if (ia == null && ib == null) continue
            both++
            if (ia == ib) same++
        }
        return same to both
    }

    /** How well the squares either side of a seam carry on: share of neighbouring pairs with the same thread. */
    private fun seam(a: PagePiece, b: PagePiece, horizontal: Boolean): Float {
        var same = 0; var both = 0
        if (horizontal) {
            for (y in 0 until min(a.rows, b.rows)) {
                val ia = a.ids[y * a.cols + a.cols - 1]; val ib = b.ids[y * b.cols]
                if (ia != null && ib != null) { both++; if (ia == ib) same++ }
            }
        } else {
            for (x in 0 until min(a.cols, b.cols)) {
                val ia = a.ids[(a.rows - 1) * a.cols + x]; val ib = b.ids[x]
                if (ia != null && ib != null) { both++; if (ia == ib) same++ }
            }
        }
        return if (both == 0) 0.5f else same.toFloat() / both
    }

    /** The best overlap of [b] after [a] (to its right, or below it): (overlap, sideways shift) or null. */
    private fun bestOverlap(a: PagePiece, b: PagePiece, horizontal: Boolean): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null; var bestScore = 0f; var strong = 0
        val maxOverlap = min(12, (if (horizontal) min(a.cols, b.cols) else min(a.rows, b.rows)) - 1)
        for (ov in 1..maxOverlap) for (shift in -2..2) {
            val dx = if (horizontal) a.cols - ov else shift
            val dy = if (horizontal) shift else a.rows - ov
            val (s, n) = overlapScore(a, b, dx, dy)
            val need = max(8, ov * (if (horizontal) min(a.rows, b.rows) else min(a.cols, b.cols)) / 3)
            if (n < need) continue
            val score = s.toFloat() / n
            if (score >= 0.95f) {
                strong++
                if (score > bestScore + 0.001f) { bestScore = score; best = ov to shift }
            }
        }
        // A repeating design can match at several places; only a one-of-a-kind match is trusted.
        return if (strong == 1) best else null
    }

    /** Joins pages without numbers: reading order, the layout whose seams carry on best, overlaps where found. */
    private fun layoutByContent(pieces: List<PagePiece>): List<Placement> {
        val n = pieces.size
        var bestK = n; var bestScore = -1f
        for (k in 1..n) {
            var sum = 0f; var count = 0
            for (i in 0 until n) {
                val c = i % k
                if (c > 0) { sum += seamOrOverlap(pieces[i - 1], pieces[i], true); count++ }
                if (i >= k) { sum += seamOrOverlap(pieces[i - k], pieces[i], false); count++ }
            }
            val score = if (count == 0) 0f else sum / count
            if (score > bestScore + 0.02f) { bestScore = score; bestK = k }
        }
        val out = ArrayList<Placement>()
        var rowY = 0; var rowH = 0; var x = 0
        val rowStart = HashMap<Int, Int>()
        for (i in 0 until n) {
            val p = pieces[i]
            val c = i % bestK
            if (c == 0 && i > 0) { rowY += rowH; rowH = 0; x = 0 }
            var px = x; var py = rowY; var how = "page order"
            if (c > 0) {
                bestOverlap(pieces[i - 1], p, true)?.let { (ov, shift) -> px = out[i - 1].x + pieces[i - 1].cols - ov; py = out[i - 1].y + shift; how = "matching overlap" }
            }
            if (i >= bestK) {
                val above = out[i - bestK]
                bestOverlap(pieces[i - bestK], p, false)?.let { (ov, shift) ->
                    py = above.y + pieces[i - bestK].rows - ov
                    if (c == 0) px = above.x + shift
                    how = "matching overlap"
                } ?: run { if (c == 0) py = rowY }
            }
            if (c == 0) rowStart[i / bestK] = py
            out += Placement(p, px, py, how)
            x = px + p.cols
            rowH = max(rowH, py + p.rows - rowY)
        }
        return out
    }

    private fun seamOrOverlap(a: PagePiece, b: PagePiece, horizontal: Boolean): Float =
        if (bestOverlap(a, b, horizontal) != null) 1f else seam(a, b, horizontal)

    private fun merge(ps: List<Placement>, notes: List<String>): JoinResult {
        val minX = ps.minOf { it.x }; val minY = ps.minOf { it.y }
        val placed = ps.map { Placement(it.piece, it.x - minX, it.y - minY, it.how) }
        val w = placed.maxOf { it.x + it.piece.cols }; val h = placed.maxOf { it.y + it.piece.rows }
        val seen = arrayOfNulls<String>(w * h)
        var conflicts = 0; var overlap = 0; var matches = 0
        for (p in placed) for (y in 0 until p.piece.rows) for (x in 0 until p.piece.cols) {
            val id = p.piece.ids[y * p.piece.cols + x] ?: continue
            val i = (p.y + y) * w + p.x + x
            val prev = seen[i]
            if (prev == null) seen[i] = id else { overlap++; if (prev == id) matches++ else conflicts++ }
        }
        return JoinResult(placed, w, h, conflicts, overlap, matches, notes)
    }
}
