package io.github.nitrean.stitchyaid.core.image

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.Knot
import io.github.nitrean.stitchyaid.core.model.KnotKind

/** Takes out what is hard to stitch and barely seen: stray stitches and threads used for next to nothing. */
internal object StitchTidy {
    private val AROUND = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1, -1 to -1, 1 to -1, -1 to 1, 1 to 1)

    /** Patches of one colour smaller than [minSize] stitches take the colour round them instead. */
    fun removeSpecks(cells: IntArray, w: Int, h: Int, minSize: Int) {
        if (minSize < 2) return
        val stack = IntArray(cells.size)
        val seen = BooleanArray(cells.size)
        val members = IntArray(cells.size)
        repeat(2) {
            seen.fill(false)
            for (start in cells.indices) {
                if (seen[start] || cells[start] < 0) continue
                val color = cells[start]
                var sp = 0; var count = 0
                stack[sp++] = start; seen[start] = true
                while (sp > 0) {
                    val i = stack[--sp]; members[count++] = i
                    val x = i % w; val y = i / w
                    fun push(j: Int) { if (!seen[j] && cells[j] == color) { seen[j] = true; stack[sp++] = j } }
                    if (x > 0) push(i - 1)
                    if (x < w - 1) push(i + 1)
                    if (y > 0) push(i - w)
                    if (y < h - 1) push(i + w)
                }
                if (count >= minSize) continue
                val winner = around(cells, w, h, members, count, color) ?: continue
                for (m in 0 until count) cells[members[m]] = winner
            }
        }
    }

    /** The most common other colour round these squares. */
    private fun around(cells: IntArray, w: Int, h: Int, members: IntArray, count: Int, color: Int): Int? {
        val votes = HashMap<Int, Int>()
        for (m in 0 until count) {
            val x = members[m] % w; val y = members[m] / w
            for ((dx, dy) in AROUND) {
                val xx = x + dx; val yy = y + dy
                if (xx !in 0 until w || yy !in 0 until h) continue
                val c = cells[yy * w + xx]
                if (c >= 0 && c != color) votes[c] = (votes[c] ?: 0) + 1
            }
        }
        return votes.maxByOrNull { it.value }?.key
    }

    /** A thread for fewer than [fewest] stitches isn't worth buying: the closest other thread takes over. */
    fun dropRareThreads(grid: ColouredGrid, fewest: Int, keep: Set<Int>) {
        if (fewest < 2) return
        val counts = grid.counts()
        val labs = grid.palette.map { ColorMath.toLab(it.rgb) }
        val rare = counts.indices.filter { counts[it] in 1 until fewest && it !in keep }.sortedBy { counts[it] }
        val into = IntArray(counts.size) { it }
        for (r in rare) {
            val other = counts.indices.filter { it != r && counts[it] > 0 }.minByOrNull { ColorMath.deltaE2000(labs[r], labs[it]) } ?: return
            if (counts[r] >= fewest) continue
            counts[other] += counts[r]; counts[r] = 0
            for (i in into.indices) if (into[i] == r) into[i] = other
        }
        for (i in grid.cells.indices) if (grid.cells[i] >= 0) grid.cells[i] = into[grid.cells[i]]
    }

    /**
     * Single stitches that stand out from everything round them (an eye, a star, a highlight) become
     * French knots or beads on top of the colour round them. The strongest come first, and only a few.
     */
    fun dotsToKnots(grid: ColouredGrid, w: Int, h: Int, kind: DotStitch): List<Knot> {
        if (kind == DotStitch.NONE || w < 3 || h < 3) return emptyList()
        val cells = grid.cells
        val labs = grid.palette.map { ColorMath.toLab(it.rgb) }
        val found = ArrayList<Pair<Int, Double>>()
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val c = cells[i]
            if (c < 0) continue
            val near = AROUND.map { (dx, dy) -> cells[(y + dy) * w + x + dx] }
            if (near.any { it < 0 || it == c }) continue
            val contrast = near.minOf { ColorMath.deltaE2000(labs[c], labs[it]) }
            if (contrast > 18) found += i to contrast
        }
        val knots = ArrayList<Knot>()
        val one = IntArray(1)
        for ((i, _) in found.sortedByDescending { it.second }.take(maxOf(4, cells.size / 100))) {
            one[0] = i
            val under = around(cells, w, h, one, 1, cells[i]) ?: continue
            knots += Knot(i % w + 0.5f, i / w + 0.5f, cells[i], if (kind == DotStitch.BEADS) KnotKind.BEAD else KnotKind.FRENCH_KNOT)
            cells[i] = under
        }
        return knots
    }
}
