package io.github.nitrean.stitchyaid.core.edit

import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.PartialKind as K
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.progress.CellSet

/**
 * Small, safe changes to a pattern that was read wrongly or needs other threads: recolour,
 * change a symbol or strands, merge two colours that are really one, paint or clear squares,
 * and remove or add rows and columns (for example rows repeated where pages overlap).
 *
 * Needlework is not a design program, so there is no drawing from scratch; every change keeps
 * the stitcher's progress on the squares that stay.
 */
object PatternEditor {
    private fun Pattern.with(
        width: Int = this.width,
        height: Int = this.height,
        palette: List<PaletteEntry> = this.palette,
        cells: IntArray = this.cells,
        partials: List<io.github.nitrean.stitchyaid.core.model.PartialStitch> = this.partials,
        backstitches: List<io.github.nitrean.stitchyaid.core.model.Backstitch> = this.backstitches,
        knots: List<io.github.nitrean.stitchyaid.core.model.Knot> = this.knots,
        title: String = this.title,
        fabricCount: Int = this.fabricCount,
    ) = Pattern(title, width, height, palette, cells, partials, backstitches, knots, designer, fabricCount, fabricColor, notes)

    private fun Project.withPattern(p: Pattern, now: Long) = copy(pattern = p, updatedAt = now, editedAt = now)

    fun rename(project: Project, title: String, now: Long): Project =
        project.withPattern(project.pattern.with(title = title.trim().ifBlank { project.pattern.title }), now)

    fun setFabricCount(project: Project, count: Int, now: Long): Project =
        project.withPattern(project.pattern.with(fabricCount = count.coerceIn(6, 56)), now)

    /** Gives colour [index] another thread, keeping its symbol and every stitch. */
    fun recolour(project: Project, index: Int, thread: ThreadColor, now: Long): Project {
        val p = project.pattern
        if (index !in p.palette.indices) return project
        val pal = p.palette.toMutableList().also { it[index] = it[index].copy(thread = thread) }
        return project.withPattern(p.with(palette = pal), now)
    }

    /** Uses [symbol] for colour [index] (the copied picture of the printed symbol is dropped). */
    fun setSymbol(project: Project, index: Int, symbol: String, now: Long): Project {
        val p = project.pattern
        if (index !in p.palette.indices || symbol.isBlank()) return project
        val pal = p.palette.toMutableList().also { it[index] = it[index].copy(symbol = symbol.trim().take(2), symbolMask = "") }
        return project.withPattern(p.with(palette = pal), now)
    }

    fun setStrands(project: Project, index: Int, strands: Int, now: Long): Project {
        val p = project.pattern
        if (index !in p.palette.indices) return project
        val pal = p.palette.toMutableList().also { it[index] = it[index].copy(strands = strands.coerceIn(1, 6)) }
        return project.withPattern(p.with(palette = pal), now)
    }

    /** Adds a new colour to the key (to paint squares with), with a symbol not used yet. */
    fun addColour(project: Project, thread: ThreadColor, now: Long): Project {
        val p = project.pattern
        val used = p.palette.map { it.symbol }.toSet()
        val symbol = SYMBOLS.firstOrNull { it !in used } ?: "${p.palette.size + 1}"
        return project.withPattern(p.with(palette = p.palette + PaletteEntry(thread, symbol)), now)
    }

    /**
     * Two colours in the key that are really the same thread (a symbol read twice): every stitch of
     * [from] becomes [into], and [from] leaves the key. Progress stays on every square.
     */
    fun merge(project: Project, from: Int, into: Int, now: Long): Project {
        val p = project.pattern
        if (from == into || from !in p.palette.indices || into !in p.palette.indices) return project
        fun map(c: Int): Int = when {
            c == from -> if (into > from) into - 1 else into
            c > from -> c - 1
            else -> c
        }
        val cells = IntArray(p.cells.size) { val c = p.cells[it]; if (c < 0) c else map(c) }
        val pal = p.palette.filterIndexed { i, _ -> i != from }
        val pattern = p.with(
            palette = pal,
            cells = cells,
            partials = p.partials.map { it.copy(color = map(it.color)) },
            backstitches = p.backstitches.map { it.copy(color = map(it.color)) },
            knots = p.knots.map { it.copy(color = map(it.color)) },
        )
        val last = if (project.lastColor >= 0) map(project.lastColor) else project.lastColor
        // The colours after [from] have moved up in the key, so a colour shown on its own would be another one.
        return project.withPattern(pattern, now).copy(lastColor = last, view = project.view.copy(highlight = -1), plan = project.plan.copy(focus = null, skipped = emptyList()))
    }

    /**
     * Paints [cells] with colour [color], or clears them when [color] is [Pattern.EMPTY]. A square that
     * keeps a stitch keeps its progress; a cleared square loses it.
     */
    fun paint(project: Project, cells: Collection<Int>, color: Int, now: Long): Project {
        val p = project.pattern
        if (color != Pattern.EMPTY && color !in p.palette.indices) return project
        val out = p.cells.copyOf()
        val done = CellSet(project.doneCells)
        var changed = false
        for (i in cells) {
            if (i !in out.indices || out[i] == color) continue
            out[i] = color
            if (color == Pattern.EMPTY) done.set(i, false)
            changed = true
        }
        if (!changed) return project
        return project.withPattern(p.with(cells = out), now).copy(
            doneCells = done.toWords(),
            recentCells = project.recentCells.filter { out.getOrElse(it) { Pattern.EMPTY } >= 0 },
        )
    }

    /** Removes rows [from]..[to] (inclusive), for example rows repeated where two pages overlap. */
    fun removeRows(project: Project, from: Int, to: Int, now: Long): Project = reshape(project, now, rows = from..to, columns = IntRange.EMPTY, insertRowAt = -1, insertColumnAt = -1)

    /** Removes columns [from]..[to] (inclusive). */
    fun removeColumns(project: Project, from: Int, to: Int, now: Long): Project = reshape(project, now, rows = IntRange.EMPTY, columns = from..to, insertRowAt = -1, insertColumnAt = -1)

    /** Adds an empty row before row [at] (or at the bottom when [at] is the height). */
    fun insertRow(project: Project, at: Int, now: Long): Project = reshape(project, now, IntRange.EMPTY, IntRange.EMPTY, insertRowAt = at, insertColumnAt = -1)

    /** Adds an empty column before column [at]. */
    fun insertColumn(project: Project, at: Int, now: Long): Project = reshape(project, now, IntRange.EMPTY, IntRange.EMPTY, insertRowAt = -1, insertColumnAt = at)

    /**
     * The one place where the grid changes size. Old squares map to new ones; removed squares and
     * the stitches, lines, knots and notes on them go; everything after them moves up or left.
     */
    private fun reshape(project: Project, now: Long, rows: IntRange, columns: IntRange, insertRowAt: Int, insertColumnAt: Int): Project {
        val p = project.pattern
        val rowsGone = rows.filter { it in 0 until p.height }.toSet()
        val colsGone = columns.filter { it in 0 until p.width }.toSet()
        val addRow = insertRowAt in 0..p.height
        val addCol = insertColumnAt in 0..p.width
        val newW = p.width - colsGone.size + if (addCol) 1 else 0
        val newH = p.height - rowsGone.size + if (addRow) 1 else 0
        if (newW <= 0 || newH <= 0) return project
        if (rowsGone.isEmpty() && colsGone.isEmpty() && !addRow && !addCol) return project

        // Where each old column and row goes, or -1 when it is removed.
        val colMap = IntArray(p.width)
        run {
            var n = 0
            for (x in 0 until p.width) {
                if (addCol && x == insertColumnAt) n++
                colMap[x] = if (x in colsGone) -1 else n++
            }
        }
        val rowMap = IntArray(p.height)
        run {
            var n = 0
            for (y in 0 until p.height) {
                if (addRow && y == insertRowAt) n++
                rowMap[y] = if (y in rowsGone) -1 else n++
            }
        }
        // A position on the grid's lines (backstitch ends, knots): lines between kept squares move along.
        fun mapLine(v: Float, map: IntArray, size: Int, gone: Set<Int>, insertAt: Int, added: Boolean): Float? {
            val whole = kotlin.math.floor(v).toInt()
            val frac = v - whole
            if (whole >= size) {
                // On the far edge: it follows the last line.
                val removed = gone.size
                return v - removed + if (added) 1 else 0
            }
            if (whole < 0) return null
            if (whole in gone) return if (frac == 0f) {
                // On the line at the start of a removed square: it moves to the next kept line.
                var next = whole
                while (next < size && next in gone) next++
                if (next >= size) (size - gone.size + if (added) 1 else 0).toFloat() else map[next].toFloat()
            } else null
            return map[whole] + frac
        }

        val cells = IntArray(newW * newH) { Pattern.EMPTY }
        val oldDone = CellSet(project.doneCells)
        val done = CellSet()
        val cellMap = IntArray(p.cells.size) { -1 }
        for (y in 0 until p.height) {
            val ny = rowMap[y]
            if (ny < 0) continue
            for (x in 0 until p.width) {
                val nx = colMap[x]
                if (nx < 0) continue
                val oi = y * p.width + x
                val ni = ny * newW + nx
                cellMap[oi] = ni
                cells[ni] = p.cells[oi]
                if (oi in oldDone) done.set(ni, true)
            }
        }

        val oldDonePart = CellSet(project.donePartials)
        val donePart = CellSet()
        val partials = ArrayList<io.github.nitrean.stitchyaid.core.model.PartialStitch>()
        p.partials.forEachIndexed { i, s ->
            if (s.x !in 0 until p.width || s.y !in 0 until p.height) return@forEachIndexed
            val nx = colMap[s.x]; val ny = rowMap[s.y]
            if (nx < 0 || ny < 0) return@forEachIndexed
            if (i in oldDonePart) donePart.set(partials.size, true)
            partials += s.copy(x = nx, y = ny)
        }

        val oldDoneBack = CellSet(project.doneBackstitches)
        val doneBack = CellSet()
        val backs = ArrayList<io.github.nitrean.stitchyaid.core.model.Backstitch>()
        p.backstitches.forEachIndexed { i, b ->
            val x1 = mapLine(b.x1, colMap, p.width, colsGone, insertColumnAt, addCol)
            val x2 = mapLine(b.x2, colMap, p.width, colsGone, insertColumnAt, addCol)
            val y1 = mapLine(b.y1, rowMap, p.height, rowsGone, insertRowAt, addRow)
            val y2 = mapLine(b.y2, rowMap, p.height, rowsGone, insertRowAt, addRow)
            if (x1 == null || x2 == null || y1 == null || y2 == null || (x1 == x2 && y1 == y2)) return@forEachIndexed
            if (i in oldDoneBack) doneBack.set(backs.size, true)
            backs += b.copy(x1 = x1, y1 = y1, x2 = x2, y2 = y2)
        }

        val oldDoneKnot = CellSet(project.doneKnots)
        val doneKnot = CellSet()
        val knots = ArrayList<io.github.nitrean.stitchyaid.core.model.Knot>()
        p.knots.forEachIndexed { i, k ->
            val nx = mapLine(k.x, colMap, p.width, colsGone, insertColumnAt, addCol) ?: return@forEachIndexed
            val ny = mapLine(k.y, rowMap, p.height, rowsGone, insertRowAt, addRow) ?: return@forEachIndexed
            if (i in oldDoneKnot) doneKnot.set(knots.size, true)
            knots += k.copy(x = nx, y = ny)
        }

        val notes = project.chartNotes.mapNotNull { n ->
            if (n.x !in 0 until p.width || n.y !in 0 until p.height) return@mapNotNull null
            val nx = colMap[n.x]; val ny = rowMap[n.y]
            if (nx < 0 || ny < 0) null else n.copy(x = nx, y = ny)
        }
        val plan = project.plan.let { s ->
            val sx = if (s.startX in 0 until p.width) colMap[s.startX] else -1
            val sy = if (s.startY in 0 until p.height) rowMap[s.startY] else -1
            s.copy(
                startX = sx, startY = sy,
                start = if (s.start == io.github.nitrean.stitchyaid.core.plan.StartPoint.CHOSEN && (sx < 0 || sy < 0)) io.github.nitrean.stitchyaid.core.plan.StartPoint.CENTRE else s.start,
                area = null, focus = null, skipped = emptyList(),
            )
        }
        val pattern = p.with(width = newW, height = newH, cells = cells, partials = partials, backstitches = backs, knots = knots)
        return project.withPattern(pattern, now).copy(
            doneCells = done.toWords(),
            donePartials = donePart.toWords(),
            doneBackstitches = doneBack.toWords(),
            doneKnots = doneKnot.toWords(),
            recentCells = project.recentCells.mapNotNull { cellMap.getOrNull(it)?.takeIf { n -> n >= 0 } },
            chartNotes = notes,
            plan = plan,
            layoutAt = now,
            view = io.github.nitrean.stitchyaid.core.model.ViewState(rotation = project.view.rotation),
        )
    }

    /**
     * Mirrors the whole pattern left to right ([leftRight]) or upside down, for example to stitch the
     * other half of a symmetrical piece. Progress, notes and part stitches turn with it.
     */
    fun mirror(project: Project, leftRight: Boolean, now: Long): Project {
        val p = project.pattern
        val w = p.width
        val h = p.height
        fun cellMap(i: Int): Int { val x = i % w; val y = i / w; return if (leftRight) y * w + (w - 1 - x) else (h - 1 - y) * w + x }
        val cells = IntArray(p.cells.size)
        for (i in p.cells.indices) cells[cellMap(i)] = p.cells[i]
        val oldDone = CellSet(project.doneCells)
        val done = CellSet()
        oldDone.forEach { if (it in p.cells.indices) done.set(cellMap(it), true) }
        fun flipKind(k: io.github.nitrean.stitchyaid.core.model.PartialKind): io.github.nitrean.stitchyaid.core.model.PartialKind {
            return when (k) {
                K.HALF_FORWARD -> K.HALF_BACK
                K.HALF_BACK -> K.HALF_FORWARD
                K.QUARTER_TOP_LEFT -> if (leftRight) K.QUARTER_TOP_RIGHT else K.QUARTER_BOTTOM_LEFT
                K.QUARTER_TOP_RIGHT -> if (leftRight) K.QUARTER_TOP_LEFT else K.QUARTER_BOTTOM_RIGHT
                K.QUARTER_BOTTOM_LEFT -> if (leftRight) K.QUARTER_BOTTOM_RIGHT else K.QUARTER_TOP_LEFT
                K.QUARTER_BOTTOM_RIGHT -> if (leftRight) K.QUARTER_BOTTOM_LEFT else K.QUARTER_TOP_RIGHT
            }
        }
        val partials = p.partials.map { if (leftRight) it.copy(x = w - 1 - it.x, kind = flipKind(it.kind)) else it.copy(y = h - 1 - it.y, kind = flipKind(it.kind)) }
        val backs = p.backstitches.map { if (leftRight) it.copy(x1 = w - it.x1, x2 = w - it.x2) else it.copy(y1 = h - it.y1, y2 = h - it.y2) }
        val knots = p.knots.map { if (leftRight) it.copy(x = w - it.x) else it.copy(y = h - it.y) }
        val notes = project.chartNotes.map { if (leftRight) it.copy(x = w - 1 - it.x) else it.copy(y = h - 1 - it.y) }
        val plan = project.plan.let { s ->
            s.copy(
                startX = if (leftRight && s.startX >= 0) w - 1 - s.startX else s.startX,
                startY = if (!leftRight && s.startY >= 0) h - 1 - s.startY else s.startY,
                area = null, focus = null, skipped = emptyList(),
            )
        }
        return project.withPattern(p.with(cells = cells, partials = partials, backstitches = backs, knots = knots), now).copy(
            doneCells = done.toWords(),
            recentCells = project.recentCells.filter { it in p.cells.indices }.map { cellMap(it) },
            chartNotes = notes,
            plan = plan,
            layoutAt = now,
        )
    }

    /** Symbols for new colours, plain enough to read on any screen. */
    private val SYMBOLS = listOf(
        "●", "■", "▲", "◆", "★", "♥", "✚", "✖", "○", "□", "△", "◇", "☆", "♡",
        "A", "B", "C", "D", "E", "F", "G", "H", "K", "M", "N", "P", "R", "S", "T", "U", "V", "W", "Y", "Z",
        "2", "3", "4", "5", "6", "7", "8", "9",
    )
}
