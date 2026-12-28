package io.github.nitrean.stitchyaid.core.image

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.PartialStitch
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog

/** Adds part stitches along slanting edges, half stitches in the background, and backstitch outlines. */
internal object SpecialStitches {
    class Result(val palette: List<ThreadColor>, val cells: IntArray, val partials: List<PartialStitch>, val backstitches: List<Backstitch>)

    /** A corner of a square, with the stitches that leave it open (rule: three-quarter = half + the far quarter). */
    private enum class Corner(val dx: Int, val dy: Int, val half: PartialKind, val far: PartialKind, val own: PartialKind) {
        TOP_LEFT(-1, -1, PartialKind.HALF_FORWARD, PartialKind.QUARTER_BOTTOM_RIGHT, PartialKind.QUARTER_TOP_LEFT),
        TOP_RIGHT(1, -1, PartialKind.HALF_BACK, PartialKind.QUARTER_BOTTOM_LEFT, PartialKind.QUARTER_TOP_RIGHT),
        BOTTOM_LEFT(-1, 1, PartialKind.HALF_BACK, PartialKind.QUARTER_TOP_RIGHT, PartialKind.QUARTER_BOTTOM_LEFT),
        BOTTOM_RIGHT(1, 1, PartialKind.HALF_FORWARD, PartialKind.QUARTER_TOP_LEFT, PartialKind.QUARTER_BOTTOM_RIGHT),
    }

    fun add(grid: ColouredGrid, w: Int, h: Int, s: PictureSettings, subject: FloatArray?, catalog: ThreadCatalog): Result {
        val whole = grid.cells
        val cuts = if (s.roundEdges) slantedCorners(grid, w, h) else emptyMap()
        val (palette, lines) = if (s.outline) outline(grid, w, h, s, subject, cuts, catalog) else grid.palette to emptyList()

        val cells = whole.copyOf()
        val partials = ArrayList<PartialStitch>()
        for ((i, corner) in cuts) {
            val x = i % w; val y = i / w
            partials += PartialStitch(x, y, corner.half, whole[i])
            partials += PartialStitch(x, y, corner.far, whole[i])
            val beside = whole[i + corner.dx]
            if (beside >= 0) partials += PartialStitch(x, y, corner.own, beside)
            cells[i] = Pattern.EMPTY
        }
        if (s.halfBackground && subject != null) for (i in cells.indices) {
            if (cells[i] < 0 || subject[i] >= 0.5f) continue
            partials += PartialStitch(i % w, i / w, PartialKind.HALF_FORWARD, cells[i])
            cells[i] = Pattern.EMPTY
        }
        return Result(palette, cells, partials, lines)
    }

    /** Squares on a staircase between two colours, with the corner that belongs to the other colour. */
    private fun slantedCorners(grid: ColouredGrid, w: Int, h: Int): Map<Int, Corner> {
        val cells = grid.cells
        val counts = grid.counts()
        val labs = grid.palette.map { ColorMath.toLab(it.rgb) }
        val out = LinkedHashMap<Int, Corner>()
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val c = cells[i]
            if (c < 0) continue
            for (k in Corner.entries) {
                val other = cells[i + k.dx]
                if (other == c || cells[i + k.dy * w] != other || cells[i + k.dy * w + k.dx] != other) continue
                if (cells[i - k.dx] != c || cells[i - k.dy * w] != c) continue
                // The edge has to carry on slanting, or the corner of a square shape would be cut off.
                if (cells[i - k.dx + k.dy * w] != c && cells[i + k.dx - k.dy * w] != c) continue
                // Both sides of a staircase qualify: only the smaller colour is rounded.
                if (other >= 0 && (counts[other] < counts[c] || (counts[other] == counts[c] && other < c))) continue
                if (other >= 0 && ColorMath.deltaE2000(labs[c], labs[other]) < 10) continue
                out[i] = k
                break
            }
        }
        return out
    }

    /** Backstitch along strong changes of colour, slanting where the edge was rounded. */
    private fun outline(
        grid: ColouredGrid, w: Int, h: Int, s: PictureSettings, subject: FloatArray?, cuts: Map<Int, Corner>, catalog: ThreadCatalog,
    ): Pair<List<ThreadColor>, List<Backstitch>> {
        val cells = grid.cells
        if (grid.palette.isEmpty()) return grid.palette to emptyList()
        val labs = grid.palette.map { ColorMath.toLab(it.rgb) }
        val threshold = 45.0 - s.outlineAmount * 33.0
        val apart = Array(labs.size) { a -> DoubleArray(labs.size) { b -> ColorMath.deltaE2000(labs[a], labs[b]) } }
        fun strong(i: Int, j: Int): Boolean {
            val a = cells[i]; val b = cells[j]
            if (a == b) return false
            if (a < 0 || b < 0) return true
            if (subject != null && (subject[i] >= 0.5f) != (subject[j] >= 0.5f)) return true
            return apart[a][b] > threshold
        }

        // Edges one square long, as (x1, y1, x2, y2).
        val edges = LinkedHashSet<List<Int>>()
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (x > 0 && strong(i - 1, i)) edges += listOf(x, y, x, y + 1)
            if (y > 0 && strong(i - w, i)) edges += listOf(x, y, x + 1, y)
        }
        for ((i, k) in cuts) {
            val x = i % w; val y = i / w
            val side = if (k.dx < 0) x else x + 1
            val level = if (k.dy < 0) y else y + 1
            val a = edges.remove(listOf(side, y, side, y + 1))
            val b = edges.remove(listOf(x, level, x + 1, level))
            if (a || b) edges += if (k.dx == k.dy) listOf(x, y + 1, x + 1, y) else listOf(x, y, x + 1, y + 1)
        }

        val lines = join(withoutScraps(edges.toList()))
        if (lines.isEmpty()) return grid.palette to emptyList()
        val wanted = s.outlineThread?.let { catalog.find(it) }
        val darkest = grid.palette.indices.minBy { labs[it].l }
        val (palette, colour) = when {
            wanted != null && wanted in grid.palette -> grid.palette to grid.palette.indexOf(wanted)
            wanted == null && labs[darkest].l < 25 -> grid.palette to darkest
            else -> (grid.palette + (wanted ?: catalog.find("310") ?: catalog.nearest(0x000000))) to grid.palette.size
        }
        return palette to lines.map { (a, b, c, d) -> Backstitch(a.toFloat(), b.toFloat(), c.toFloat(), d.toFloat(), colour) }
    }

    /** Leaves out bits of line shorter than four squares that aren't joined to anything. */
    private fun withoutScraps(edges: List<List<Int>>): List<List<Int>> {
        val parent = HashMap<Long, Long>()
        fun key(x: Int, y: Int) = x.toLong() shl 32 or y.toLong()
        fun root(k: Long): Long {
            var r = k
            while (true) { val p = parent[r] ?: r; if (p == r) return r; parent[r] = parent[p] ?: p; r = p }
        }
        for ((a, b, c, d) in edges) {
            val p = root(key(a, b)); val q = root(key(c, d))
            if (p != q) parent[p] = q
        }
        val sizes = edges.groupingBy { root(key(it[0], it[1])) }.eachCount()
        return edges.filter { sizes.getValue(root(key(it[0], it[1]))) >= 4 }
    }

    /** Edges that carry straight on become one long line. */
    private fun join(edges: List<List<Int>>): List<List<Int>> {
        val left = edges.toHashSet()
        val out = ArrayList<List<Int>>()
        for (e in edges) {
            if (e !in left) continue
            left -= e
            val dx = e[2] - e[0]; val dy = e[3] - e[1]
            var (x1, y1, x2, y2) = e
            while (left.remove(listOf(x2, y2, x2 + dx, y2 + dy))) { x2 += dx; y2 += dy }
            while (left.remove(listOf(x1 - dx, y1 - dy, x1, y1))) { x1 -= dx; y1 -= dy }
            out += listOf(x1, y1, x2, y2)
        }
        return out
    }
}
