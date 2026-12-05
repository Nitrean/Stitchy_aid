package io.github.nitrean.stitchyaid.core.progress

import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.Knot
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.PartialStitch
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.model.Symbols

/** Where a new stitch-along part goes. */
enum class PartPlacement(val label: String, val help: String) {
    AUTO("Let Needlework place it", "Finds where the new part joins the chart; the same chart again is laid on top"),
    BELOW("Below the chart", "The new part continues under what you have"),
    RIGHT("To the right", "The new part continues beside what you have"),
    ON_TOP("On top (same chart)", "The designer sends the whole chart again with more filled in"),
}

/** The project with the new part added; all finished stitches stay finished. */
data class MergeResult(val project: Project, val offsetX: Int, val offsetY: Int, val how: String, val added: Int)

/**
 * Stitch-alongs: a pattern released in parts. Each new part is added to the same project, so the
 * chart grows and progress is kept. Threads that are already in the chart are reused (matched by
 * brand and number), new threads get their own symbols.
 */
object PartMerger {
    fun add(project: Project, part: Pattern, placement: PartPlacement, now: Long): MergeResult {
        val base = project.pattern
        // Threads: reuse the ones already in the chart, add the rest.
        val palette = base.palette.toMutableList()
        val used = palette.map { it.symbol }.toMutableSet()
        val fresh = Symbols.pick(part.palette.size, used).iterator()
        val map = IntArray(part.palette.size) { i ->
            val t = part.palette[i].thread
            val same = palette.indexOfFirst { key(it) == key(part.palette[i]) }
            if (same >= 0) same else {
                val symbol = part.palette[i].symbol.takeIf { it.isNotBlank() && it !in used } ?: fresh.next()
                used += symbol
                palette += part.palette[i].copy(thread = t, symbol = symbol)
                palette.size - 1
            }
        }
        val (dx, dy, how) = place(base, part, map, placement)

        val minX = minOf(0, dx)
        val minY = minOf(0, dy)
        val width = maxOf(base.width, dx + part.width) - minX
        val height = maxOf(base.height, dy + part.height) - minY
        val sx = -minX
        val sy = -minY
        val px = dx - minX
        val py = dy - minY
        val cells = IntArray(width * height) { Pattern.EMPTY }
        for (y in 0 until base.height) for (x in 0 until base.width) cells[(y + sy) * width + x + sx] = base.cells[base.index(x, y)]
        var added = 0
        for (y in 0 until part.height) for (x in 0 until part.width) {
            val c = part.cells[part.index(x, y)]
            if (c < 0) continue
            val i = (y + py) * width + x + px
            if (cells[i] < 0) { cells[i] = map[c]; added++ }
        }
        val partials = base.partials.map { it.copy(x = it.x + sx, y = it.y + sy) }.toMutableList()
        val seenParts = partials.map { Triple(it.x, it.y, it.kind) }.toMutableSet()
        for (p in part.partials) {
            val moved = PartialStitch(p.x + px, p.y + py, p.kind, map[p.color])
            if (seenParts.add(Triple(moved.x, moved.y, moved.kind)) && cells[moved.y * width + moved.x] < 0) partials += moved
        }
        val back = base.backstitches.map { it.copy(x1 = it.x1 + sx, y1 = it.y1 + sy, x2 = it.x2 + sx, y2 = it.y2 + sy) }.toMutableList()
        val seenBack = back.map { lineKey(it) }.toMutableSet()
        for (b in part.backstitches) {
            val moved = Backstitch(b.x1 + px, b.y1 + py, b.x2 + px, b.y2 + py, map[b.color], b.strands)
            if (seenBack.add(lineKey(moved))) back += moved
        }
        val knots = base.knots.map { it.copy(x = it.x + sx, y = it.y + sy) }.toMutableList()
        for (k in part.knots) {
            val moved = Knot(k.x + px, k.y + py, map[k.color], k.kind)
            if (knots.none { it.x == moved.x && it.y == moved.y }) knots += moved
        }
        val pattern = Pattern(
            base.title, width, height, palette, cells, partials, back, knots,
            base.designer, base.fabricCount, base.fabricColor, base.notes,
        )
        // Finished stitches move with the chart.
        val oldDone = CellSet(project.doneCells)
        val newDone = CellSet()
        oldDone.forEach { i -> newDone.set((i / base.width + sy) * width + i % base.width + sx, true) }
        val recent = project.recentCells.map { (it / base.width + sy) * width + it % base.width + sx }
        val plan = project.plan.let { s ->
            s.copy(
                startX = if (s.startX >= 0) s.startX + sx else s.startX,
                startY = if (s.startY >= 0) s.startY + sy else s.startY,
                area = s.area?.let { a -> if (a.size == 4) listOf(a[0] + sx, a[1] + sy, a[2] + sx, a[3] + sy) else a },
                focus = null,
                skipped = emptyList(),
            )
        }
        val view = project.view.let { v ->
            if (v.centerX < 0) v else v.copy(centerX = v.centerX + sx, centerY = v.centerY + sy)
        }
        val updated = project.copy(
            pattern = pattern,
            doneCells = newDone.toWords(),
            recentCells = recent,
            plan = plan,
            view = view,
            updatedAt = now,
        )
        return MergeResult(updated, px, py, how, added)
    }

    /** Where the part's top left square goes, in the old chart's squares, and a sentence saying so. */
    private fun place(base: Pattern, part: Pattern, map: IntArray, placement: PartPlacement): Triple<Int, Int, String> {
        val sameSize = base.width == part.width && base.height == part.height
        return when (placement) {
            PartPlacement.ON_TOP -> Triple(0, 0, "Laid on top of the chart")
            PartPlacement.BELOW -> findJoin(base, part, map, below = true) ?: Triple(0, base.height, "Added below the chart")
            PartPlacement.RIGHT -> findJoin(base, part, map, below = false) ?: Triple(base.width, 0, "Added to the right of the chart")
            PartPlacement.AUTO -> when {
                sameSize -> Triple(0, 0, "Same size as the chart, so it was laid on top")
                else -> {
                    val down = findJoin(base, part, map, below = true)
                    val side = findJoin(base, part, map, below = false)
                    when {
                        down != null && side == null -> down
                        side != null && down == null -> side
                        down != null && side != null -> down // Both fit: going down is more usual.
                        part.width == base.width -> Triple(0, base.height, "Added below the chart: same width, no overlap found")
                        part.height == base.height -> Triple(base.width, 0, "Added to the right of the chart: same height, no overlap found")
                        else -> Triple(0, base.height, "Added below the chart: no overlap found, so please check it")
                    }
                }
            }
        }
    }

    /**
     * Designers often repeat a few rows or columns of the last part at the edge of the next one.
     * Looks for the one place where the new part's edge matches the old chart's edge, stitch for stitch.
     */
    private fun findJoin(base: Pattern, part: Pattern, map: IntArray, below: Boolean): Triple<Int, Int, String>? {
        data class Hit(val dx: Int, val dy: Int, val overlap: Int, val score: Double, val cells: Int)
        val hits = ArrayList<Hit>()
        val alongBase = if (below) base.width else base.height
        val alongPart = if (below) part.width else part.height
        for (overlap in 1..MAX_OVERLAP) {
            if (overlap > (if (below) minOf(base.height, part.height) else minOf(base.width, part.width))) break
            for (shift in -(alongPart - 1) until alongBase) {
                val dx = if (below) shift else base.width - overlap
                val dy = if (below) base.height - overlap else shift
                var both = 0
                var same = 0
                for (y in maxOf(0, dy) until minOf(base.height, dy + part.height)) {
                    for (x in maxOf(0, dx) until minOf(base.width, dx + part.width)) {
                        val a = base.cells[base.index(x, y)]
                        val pc = part.cells[part.index(x - dx, y - dy)]
                        if (a < 0 && pc < 0) continue
                        both++
                        if (a >= 0 && pc >= 0 && a == map[pc]) same++
                    }
                }
                if (both >= MIN_MATCH_CELLS) hits += Hit(dx, dy, overlap, same.toDouble() / both, both)
            }
        }
        val strong = hits.filter { it.score >= 0.95 }
        if (strong.isEmpty()) return null
        val best = strong.maxWith(compareBy<Hit> { it.score }.thenBy { it.cells })
        // Must be the only good fit; a plain background matches in many places.
        if (strong.count { it.cells >= best.cells / 2 && !(it.dx == best.dx && it.dy == best.dy) } > 0) return null
        val word = if (below) "rows" else "columns"
        return Triple(best.dx, best.dy, "Joined ${if (below) "below" else "to the right"}: ${best.overlap} $word overlap and match the chart")
    }

    private fun key(e: PaletteEntry) = (e.thread.brand.trim().lowercase() + "|" + e.thread.code.trim().lowercase()).let {
        if (e.thread.code.isBlank()) "rgb|${e.thread.rgb}" else it
    }

    private fun lineKey(b: Backstitch): String {
        val (a, c) = listOf(b.x1 to b.y1, b.x2 to b.y2).sortedWith(compareBy({ it.first }, { it.second }))
        return "${a.first},${a.second},${c.first},${c.second},${b.color}"
    }

    private const val MAX_OVERLAP = 12
    private const val MIN_MATCH_CELLS = 20
}
