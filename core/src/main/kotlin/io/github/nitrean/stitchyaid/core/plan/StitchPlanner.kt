package io.github.nitrean.stitchyaid.core.plan

import io.github.nitrean.stitchyaid.core.model.Pattern
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.hypot

/** How the stitcher likes to work through a pattern. */
@Serializable
enum class PlanStrategy(val label: String, val help: String) {
    BY_COLOUR("Colour by colour", "Finish one thread colour, then the next"),
    BY_AREA("Area by area", "One patch of colour at a time, moving to the nearest next patch"),
    BY_ROW("Row by row", "Work across one row, then the next"),
    BY_COLUMN("Column by column", "Work down one column, then the next"),
    BY_BLOCK("10 × 10 blocks", "Finish one block of 10 by 10 squares, then the next"),
}

/** Where on the chart to start. */
@Serializable
enum class StartPoint(val label: String) {
    CENTRE("Centre"),
    TOP_LEFT("Top left"),
    TOP_RIGHT("Top right"),
    BOTTOM_LEFT("Bottom left"),
    BOTTOM_RIGHT("Bottom right"),
    /** A square the stitcher tapped. */
    CHOSEN("Where I tap"),
}

/** The stitcher's choices for the plan. Saved with the project. */
@Serializable
data class PlanSettings(
    val strategy: PlanStrategy = PlanStrategy.BY_COLOUR,
    val start: StartPoint = StartPoint.CENTRE,
    /** The tapped start square, when [start] is [StartPoint.CHOSEN]. */
    val startX: Int = -1,
    val startY: Int = -1,
    /** Steps the stitcher asked to do later, by [PlanStep.key]. They go to the end of the plan. */
    val skipped: List<String> = emptyList(),
    /** The step the stitcher is working on now, by key: it stays first while it has stitches left. */
    val focus: String? = null,
    /**
     * The working area the stitcher marked on the chart, as left, top, right, bottom squares
     * (inclusive), or null for the whole pattern. The plan only covers stitches inside it.
     */
    val area: List<Int>? = null,
    /** Set once the stitcher has chosen how to work and where to start. */
    val confirmed: Boolean = false,
) {
    /** True when [area] holds a usable rectangle. */
    val hasArea: Boolean get() = area != null && area.size == 4 && area[2] >= area[0] && area[3] >= area[1]

    fun inArea(x: Int, y: Int): Boolean = !hasArea || (x in area!![0]..area[2] && y in area[1]..area[3])
}

/**
 * One step of the plan: a colour, a patch, a row, a column or a block.
 * [cells] are the stitches still to do in this step, in a sensible order.
 */
class PlanStep(
    val key: String,
    val title: String,
    /** Palette index when the step is one colour (colour and area steps), otherwise -1. */
    val color: Int,
    val cells: IntArray,
    /** Stitches in this step, done or not. */
    val total: Int,
    /** Outline of the step on the chart, in squares (inclusive). */
    val left: Int, val top: Int, val right: Int, val bottom: Int,
) {
    val remaining: Int get() = cells.size
    val done: Int get() = total - cells.size
}

/**
 * Works out the order to stitch in. The plan is made fresh from what is already done
 * every time, so it always adapts: finished steps drop out, a step the stitcher jumps to
 * becomes the current one, and changing the strategy or start re-plans what's left.
 */
object StitchPlanner {
    const val BLOCK = 10

    /**
     * @param lastCell the stitch marked most recently, or -1. Colour and area plans carry on
     *   from there, so after a pause or a jump elsewhere the next step is the nearest one.
     * @param colour the colour the stitcher picked to work with, or -1. Its step comes first,
     *   and within rows, columns and blocks its stitches come first.
     */
    fun plan(fullPattern: Pattern, isDone: (Int) -> Boolean, settings: PlanSettings, lastCell: Int = -1, colour: Int = -1): List<PlanStep> {
        val pattern = masked(fullPattern, settings)
        val start = startOf(pattern, settings)
        val (sx, sy) = if (lastCell in pattern.cells.indices && pattern.cells[lastCell] >= 0) lastCell % pattern.width to lastCell / pattern.width else start
        val raw = when (settings.strategy) {
            PlanStrategy.BY_COLOUR -> byColour(pattern, isDone, sx, sy)
            PlanStrategy.BY_AREA -> byArea(pattern, isDone, sx, sy, colour)
            PlanStrategy.BY_ROW -> byLine(pattern, isDone, start.second, rows = true, settings)
            PlanStrategy.BY_COLUMN -> byLine(pattern, isDone, start.first, rows = false, settings)
            PlanStrategy.BY_BLOCK -> byBlock(pattern, isDone, start.first, start.second, settings)
        }.filter { it.remaining > 0 }.map { st ->
            if (colour < 0 || st.color >= 0) st
            else PlanStep(st.key, st.title, st.color, st.cells.sortedBy { if (pattern.cells[it] == colour) 0 else 1 }.toIntArray(), st.total, st.left, st.top, st.right, st.bottom)
        }
        // The step being worked on comes first (or the picked colour's), skipped steps go last.
        val focus = raw.firstOrNull { colour >= 0 && settings.strategy == PlanStrategy.BY_COLOUR && it.key == "c:$colour" }
            ?: raw.firstOrNull { it.key == settings.focus }
        val skipped = settings.skipped.toSet()
        val rest = raw.filter { it !== focus }
        return listOfNotNull(focus) + rest.filter { it.key !in skipped } + rest.filter { it.key in skipped }
    }

    /** The key of the step that holds [cell] under these settings (for following the stitcher). */
    fun keyFor(fullPattern: Pattern, cell: Int, settings: PlanSettings, isDone: (Int) -> Boolean): String? {
        val pattern = masked(fullPattern, settings)
        val x = cell % pattern.width; val y = cell / pattern.width
        val c = pattern.cells.getOrElse(cell) { -1 }
        if (c < 0) return null
        return when (settings.strategy) {
            PlanStrategy.BY_COLOUR -> "c:$c"
            PlanStrategy.BY_ROW -> "r:$y"
            PlanStrategy.BY_COLUMN -> "k:$x"
            PlanStrategy.BY_BLOCK -> "b:${x / BLOCK},${y / BLOCK}"
            PlanStrategy.BY_AREA -> "a:${areaAnchor(pattern, cell, isDone)}"
        }
    }

    /** The pattern with everything outside the working area left out. */
    fun masked(p: Pattern, s: PlanSettings): Pattern {
        if (!s.hasArea) return p
        val cells = IntArray(p.cells.size) { i -> if (s.inArea(i % p.width, i / p.width)) p.cells[i] else Pattern.EMPTY }
        return p.copy(cells = cells)
    }

    /** Where the plan starts: a corner or the centre of the working area (or the whole pattern), or the tapped square. */
    fun startOf(p: Pattern, s: PlanSettings): Pair<Int, Int> {
        val a = s.area
        val l = if (s.hasArea) a!![0].coerceIn(0, p.width - 1) else 0
        val t = if (s.hasArea) a!![1].coerceIn(0, p.height - 1) else 0
        val r = if (s.hasArea) a!![2].coerceIn(0, p.width - 1) else p.width - 1
        val b = if (s.hasArea) a!![3].coerceIn(0, p.height - 1) else p.height - 1
        return when (s.start) {
            StartPoint.CENTRE -> (l + r + 1) / 2 to (t + b + 1) / 2
            StartPoint.TOP_LEFT -> l to t
            StartPoint.TOP_RIGHT -> r to t
            StartPoint.BOTTOM_LEFT -> l to b
            StartPoint.BOTTOM_RIGHT -> r to b
            StartPoint.CHOSEN -> if (p.inBounds(s.startX, s.startY)) s.startX to s.startY else (l + r + 1) / 2 to (t + b + 1) / 2
        }
    }

    private fun dist(x: Int, y: Int, sx: Int, sy: Int) = hypot((x - sx).toDouble(), (y - sy).toDouble())

    private fun step(p: Pattern, key: String, title: String, color: Int, all: List<Int>, remaining: List<Int>): PlanStep {
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = -1; var b = -1
        for (i in all) { val x = i % p.width; val y = i / p.width; if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y }
        return PlanStep(key, title, color, remaining.toIntArray(), all.size, l, t, r, b)
    }

    private fun colourName(p: Pattern, c: Int): String { val t = p.palette[c].thread; return "${t.label} ${t.name}".trim() }

    private fun byColour(p: Pattern, isDone: (Int) -> Boolean, sx: Int, sy: Int): List<PlanStep> {
        val all = Array(p.palette.size) { ArrayList<Int>() }
        for (i in p.cells.indices) { val c = p.cells[i]; if (c >= 0) all[c] += i }
        // Each colour's stitches, nearest the start first; colours in order of how close they come to the start.
        val steps = all.indices.map { c ->
            val rem = all[c].filter { !isDone(it) }.sortedBy { dist(it % p.width, it / p.width, sx, sy) }
            step(p, "c:$c", colourName(p, c), c, all[c], rem)
        }
        return steps.sortedBy { s -> s.cells.firstOrNull()?.let { dist(it % p.width, it / p.width, sx, sy) } ?: Double.MAX_VALUE }
    }

    /** Patches of one colour, joined side by side; each patch is named by its first square (its anchor). */
    private fun patches(p: Pattern): Pair<IntArray, List<IntArray>> {
        val label = IntArray(p.cells.size) { -1 }
        val list = ArrayList<IntArray>()
        val stack = IntArray(p.cells.size)
        for (start in p.cells.indices) {
            val c = p.cells[start]
            if (c < 0 || label[start] >= 0) continue
            val id = list.size
            val members = ArrayList<Int>()
            var sp = 0
            label[start] = id; stack[sp++] = start
            while (sp > 0) {
                val i = stack[--sp]; members += i
                val x = i % p.width; val y = i / p.width
                fun visit(nx: Int, ny: Int) {
                    if (nx < 0 || ny < 0 || nx >= p.width || ny >= p.height) return
                    val j = ny * p.width + nx
                    if (label[j] < 0 && p.cells[j] == c) { label[j] = id; stack[sp++] = j }
                }
                visit(x - 1, y); visit(x + 1, y); visit(x, y - 1); visit(x, y + 1)
            }
            list += members.sorted().toIntArray()
        }
        return label to list
    }

    private fun areaAnchor(p: Pattern, cell: Int, @Suppress("UNUSED_PARAMETER") isDone: (Int) -> Boolean): Int {
        val (label, list) = patches(p)
        return list[label[cell]].first()
    }

    private fun byArea(p: Pattern, isDone: (Int) -> Boolean, sx: Int, sy: Int, colour: Int): List<PlanStep> {
        val (_, list) = patches(p)
        val open = list.map { all -> all to all.filter { !isDone(it) } }.filter { it.second.isNotEmpty() }.toMutableList()
        val ordered = ArrayList<PlanStep>()
        // Walk from the start to the nearest unfinished patch, then on to the patch nearest that one.
        var cx = sx; var cy = sy
        val names = HashMap<Int, Int>()
        // A few sample squares per patch keep this quick on big charts.
        val samples = open.map { (_, rem) -> if (rem.size <= 12) rem else (0 until 12).map { rem[it * rem.size / 12] } }.toMutableList()
        while (open.isNotEmpty()) {
            var best = 0; var bestD = Double.MAX_VALUE; var bestCell = 0
            val wantColour = colour >= 0 && ordered.isEmpty() && open.any { p.cells[it.first.first()] == colour }
            for ((k, smp) in samples.withIndex()) for (i in smp) {
                if (wantColour && p.cells[i] != colour) continue
                val d = dist(i % p.width, i / p.width, cx, cy)
                if (d < bestD) { bestD = d; best = k; bestCell = i }
            }
            samples.removeAt(best)
            val (all, rem) = open.removeAt(best)
            val c = p.cells[all.first()]
            val n = (names[c] ?: 0) + 1; names[c] = n
            val sorted = rem.sortedBy { dist(it % p.width, it / p.width, bestCell % p.width, bestCell / p.width) }
            ordered += step(p, "a:${all.first()}", "${colourName(p, c)}, patch $n", c, all.toList(), sorted)
            val last = sorted.last(); cx = last % p.width; cy = last / p.width
        }
        return ordered
    }

    private fun byLine(p: Pattern, isDone: (Int) -> Boolean, from: Int, rows: Boolean, s: PlanSettings): List<PlanStep> {
        val count = if (rows) p.height else p.width
        // From an edge, go straight across; from the middle or a tapped square, work outwards both ways.
        // From a corner (of the pattern or of the working area), go straight across from that edge.
        val edge = s.start != StartPoint.CENTRE && s.start != StartPoint.CHOSEN
        val towardsEnd = if (rows) s.start == StartPoint.TOP_LEFT || s.start == StartPoint.TOP_RIGHT else s.start == StartPoint.TOP_LEFT || s.start == StartPoint.BOTTOM_LEFT
        val order = if (from == 0 || from == count - 1 || edge) {
            if (edge) (if (towardsEnd) (from until count) + (from - 1 downTo 0) else (from downTo 0) + (from + 1 until count)).toList()
            else if (from == 0) (0 until count).toList() else (count - 1 downTo 0).toList()
        } else {
            val o = ArrayList<Int>(); o += from
            var d = 1
            while (o.size < count) { if (from + d < count) o += from + d; if (from - d >= 0) o += from - d; d++ }
            o
        }
        val (sx, sy) = startOf(p, s)
        // Within a line, start at the end nearer the start point.
        val reverse = if (rows) sx > p.width / 2 else sy > p.height / 2
        return order.map { n ->
            val all = if (rows) (0 until p.width).map { n * p.width + it } else (0 until p.height).map { it * p.width + n }
            val stitched = all.filter { p.cells[it] >= 0 }
            val rem = stitched.filter { !isDone(it) }.let { if (reverse) it.reversed() else it }
            val title = if (rows) "Row ${n + 1}" else "Column ${n + 1}"
            step(p, if (rows) "r:$n" else "k:$n", title, -1, stitched.ifEmpty { all.take(1) }, rem)
        }
    }

    private fun byBlock(p: Pattern, isDone: (Int) -> Boolean, sx: Int, sy: Int, s: PlanSettings): List<PlanStep> {
        val bw = (p.width + BLOCK - 1) / BLOCK; val bh = (p.height + BLOCK - 1) / BLOCK
        val blocks = ArrayList<Pair<Int, Int>>()
        for (by in 0 until bh) for (bx in 0 until bw) blocks += bx to by
        val corner = s.start in setOf(StartPoint.TOP_LEFT, StartPoint.TOP_RIGHT, StartPoint.BOTTOM_LEFT, StartPoint.BOTTOM_RIGHT)
        val ordered = if (corner) {
            // From a corner, snake along the block rows so the next block is always next door.
            val fromTop = s.start == StartPoint.TOP_LEFT || s.start == StartPoint.TOP_RIGHT
            val fromLeft = s.start == StartPoint.TOP_LEFT || s.start == StartPoint.BOTTOM_LEFT
            val rowsOrder = if (fromTop) (0 until bh) else (bh - 1 downTo 0)
            rowsOrder.flatMapIndexed { idx, by ->
                val leftToRight = fromLeft == (idx % 2 == 0)
                (if (leftToRight) (0 until bw) else (bw - 1 downTo 0)).map { it to by }
            }
        } else {
            blocks.sortedWith(compareBy({ (bx, by) -> maxOf(abs(bx - sx / BLOCK), abs(by - sy / BLOCK)) }, { (bx, by) -> dist(bx, by, sx / BLOCK, sy / BLOCK) }))
        }
        return ordered.map { (bx, by) ->
            val all = ArrayList<Int>()
            for (y in by * BLOCK until minOf(p.height, by * BLOCK + BLOCK)) for (x in bx * BLOCK until minOf(p.width, bx * BLOCK + BLOCK)) {
                val i = y * p.width + x
                if (p.cells[i] >= 0) all += i
            }
            // Within a block, one colour at a time.
            val rem = all.filter { !isDone(it) }.sortedWith(compareBy({ p.cells[it] }, { it }))
            val title = "Block ${by + 1}-${bx + 1} (rows ${by * BLOCK + 1}–${minOf(p.height, by * BLOCK + BLOCK)}, columns ${bx * BLOCK + 1}–${minOf(p.width, bx * BLOCK + BLOCK)})"
            if (all.isEmpty()) PlanStep("b:$bx,$by", title, -1, IntArray(0), 0, bx * BLOCK, by * BLOCK, bx * BLOCK, by * BLOCK)
            else step(p, "b:$bx,$by", title, -1, all, rem)
        }
    }
}
