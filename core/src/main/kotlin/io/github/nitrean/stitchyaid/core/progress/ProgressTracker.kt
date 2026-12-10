package io.github.nitrean.stitchyaid.core.progress

import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Project

/** Counts for one colour: how many stitches in total and how many are done. */
data class ColorProgress(val color: Int, val total: Int, val done: Int) {
    val remaining: Int get() = total - done
    val isFinished: Boolean get() = total > 0 && done >= total
}

/**
 * Keeps track of which stitches are finished, with unlimited undo.
 * Every change is one step that Undo reverses as a whole.
 */
class ProgressTracker(
    val pattern: Pattern,
    doneCells: LongArray = LongArray(0),
    doneBackstitches: LongArray = LongArray(0),
    donePartials: LongArray = LongArray(0),
    doneKnots: LongArray = LongArray(0),
) {
    private val done = CellSet(doneCells)
    private val doneKnot = CellSet(doneKnots)
    private val doneBack = CellSet(doneBackstitches)
    private val donePart = CellSet(donePartials)
    private val totals = pattern.stitchCounts()
    private val doneCounts = IntArray(pattern.palette.size)
    private val undoStack = ArrayDeque<Step>()
    private val redoStack = ArrayDeque<Step>()
    private val recent = ArrayDeque<Int>()

    /** One user action: the cells it changed and the value each had before. */
    private class Step(val cells: IntArray, val before: BooleanArray, val kinds: Array<StitchKind>) {
        constructor(cells: IntArray, before: BooleanArray, kind: StitchKind) : this(cells, before, Array(cells.size) { kind })
    }

    init {
        done.forEach { i ->
            val c = pattern.cells.getOrElse(i) { Pattern.EMPTY }
            if (c >= 0) doneCounts[c]++
        }
    }

    constructor(project: Project) : this(project.pattern, project.doneCells, project.doneBackstitches, project.donePartials, project.doneKnots) {
        recent.addAll(project.recentCells)
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun isDone(cell: Int): Boolean = cell in done
    fun isDone(x: Int, y: Int): Boolean = pattern.index(x, y) in done
    fun isBackstitchDone(i: Int): Boolean = i in doneBack
    fun isPartialDone(i: Int): Boolean = i in donePart
    fun isKnotDone(i: Int): Boolean = i in doneKnot

    /** Marks or unmarks [cells] as one undoable step. Empty cells are ignored. Returns true if anything changed. */
    fun mark(cells: IntArray, value: Boolean): Boolean {
        val changed = cells.filter { pattern.cells.getOrElse(it) { Pattern.EMPTY } >= 0 && isDone(it) != value }.distinct()
        if (changed.isEmpty()) return false
        val step = Step(changed.toIntArray(), BooleanArray(changed.size) { !value }, StitchKind.FULL)
        apply(step, forward = true)
        undoStack.addLast(step)
        redoStack.clear()
        return true
    }

    /** Flips one cell: done becomes not done and the other way round. */
    fun toggle(cell: Int): Boolean = mark(intArrayOf(cell), !isDone(cell))

    fun toggleBackstitch(i: Int): Boolean {
        if (i !in pattern.backstitches.indices) return false
        push(Step(intArrayOf(i), booleanArrayOf(isBackstitchDone(i)), StitchKind.BACKSTITCH))
        return true
    }

    /** Ticks off or un-ticks one half, quarter or three-quarter stitch, by index into [Pattern.partials]. */
    fun togglePartial(i: Int): Boolean {
        if (i !in pattern.partials.indices) return false
        push(Step(intArrayOf(i), booleanArrayOf(isPartialDone(i)), StitchKind.PARTIAL))
        return true
    }

    /** Ticks off or un-ticks one French knot or bead, by index into [Pattern.knots]. */
    fun toggleKnot(i: Int): Boolean {
        if (i !in pattern.knots.indices) return false
        push(Step(intArrayOf(i), booleanArrayOf(isKnotDone(i)), StitchKind.KNOT))
        return true
    }

    /**
     * Marks or unmarks stitches of any kind (full, part or backstitch) as one undoable step, for a
     * swipe while one stitch type is picked. Returns true if anything changed.
     */
    fun markHits(hits: List<StitchHit>, value: Boolean): Boolean {
        val changed = hits.distinctBy { it.kind to it.index }.filter { h ->
            when (h.kind) {
                StitchKind.FULL -> pattern.cells.getOrElse(h.index) { Pattern.EMPTY } >= 0
                StitchKind.PARTIAL -> h.index in pattern.partials.indices
                StitchKind.BACKSTITCH -> h.index in pattern.backstitches.indices
                StitchKind.KNOT -> h.index in pattern.knots.indices
            } && isDone(h) != value
        }
        if (changed.isEmpty()) return false
        push(Step(IntArray(changed.size) { changed[it].index }, BooleanArray(changed.size) { !value }, Array(changed.size) { changed[it].kind }))
        return true
    }

    private fun push(step: Step) {
        apply(step, forward = true)
        undoStack.addLast(step)
        redoStack.clear()
    }

    /** Is the stitch [hit] points at finished? */
    fun isDone(hit: StitchHit): Boolean = when (hit.kind) {
        StitchKind.FULL -> isDone(hit.index)
        StitchKind.PARTIAL -> isPartialDone(hit.index)
        StitchKind.BACKSTITCH -> isBackstitchDone(hit.index)
        StitchKind.KNOT -> isKnotDone(hit.index)
    }

    /** Flips the stitch [hit] points at. */
    fun toggle(hit: StitchHit): Boolean = when (hit.kind) {
        StitchKind.FULL -> toggle(hit.index)
        StitchKind.PARTIAL -> togglePartial(hit.index)
        StitchKind.BACKSTITCH -> toggleBackstitch(hit.index)
        StitchKind.KNOT -> toggleKnot(hit.index)
    }

    /**
     * All cells joined to [cell] (side by side) that have the same colour and the
     * same done/not done state, for marking a whole patch at once.
     */
    fun sameColorArea(cell: Int, limit: Int = 5000): IntArray {
        val color = pattern.cells.getOrElse(cell) { Pattern.EMPTY }
        if (color < 0) return IntArray(0)
        val state = isDone(cell)
        val w = pattern.width
        val h = pattern.height
        val seen = HashSet<Int>()
        val stack = ArrayDeque<Int>()
        stack.addLast(cell); seen += cell
        while (stack.isNotEmpty() && seen.size < limit) {
            val i = stack.removeLast()
            val x = i % w; val y = i / w
            for (j in intArrayOf(if (x > 0) i - 1 else -1, if (x < w - 1) i + 1 else -1, if (y > 0) i - w else -1, if (y < h - 1) i + w else -1)) {
                if (j < 0 || j in seen) continue
                if (pattern.cells[j] == color && isDone(j) == state) { seen += j; stack.addLast(j) }
            }
        }
        return seen.toIntArray()
    }

    fun undo(): Boolean {
        val step = undoStack.removeLastOrNull() ?: return false
        apply(step, forward = false)
        redoStack.addLast(step)
        return true
    }

    fun redo(): Boolean {
        val step = redoStack.removeLastOrNull() ?: return false
        apply(step, forward = true)
        undoStack.addLast(step)
        return true
    }

    private fun apply(step: Step, forward: Boolean) {
        for (k in step.cells.indices) {
            val i = step.cells[k]
            val value = if (forward) !step.before[k] else step.before[k]
            val kind = step.kinds[k]
            if (kind == StitchKind.BACKSTITCH) {
                doneBack.set(i, value)
                continue
            }
            if (kind == StitchKind.PARTIAL) {
                donePart.set(i, value)
                continue
            }
            if (kind == StitchKind.KNOT) {
                doneKnot.set(i, value)
                continue
            }
            if (done.set(i, value)) {
                val c = pattern.cells[i]
                doneCounts[c] += if (value) 1 else -1
            }
            if (value && forward) {
                recent.remove(i)
                recent.addLast(i)
                while (recent.size > MAX_RECENT) recent.removeFirst()
            } else if (!value) {
                recent.remove(i)
            }
        }
    }

    val totalStitches: Int get() = totals.sum()
    val doneStitches: Int get() = doneCounts.sum()
    val fractionDone: Float get() = if (totalStitches == 0) 0f else doneStitches.toFloat() / totalStitches

    fun colorProgress(): List<ColorProgress> = totals.indices.map { ColorProgress(it, totals[it], doneCounts[it]) }

    fun colorProgress(color: Int): ColorProgress = ColorProgress(color, totals[color], doneCounts[color])

    /** Cells finished most recently, newest last. */
    val recentCells: List<Int> get() = recent.toList()

    /** The colour of the most recently finished stitch, or -1. */
    val lastColor: Int get() = recent.lastOrNull()?.let { pattern.cells[it] } ?: -1

    fun doneWords(): LongArray = done.toWords()
    fun doneBackstitchWords(): LongArray = doneBack.toWords()
    fun donePartialWords(): LongArray = donePart.toWords()
    fun doneKnotWords(): LongArray = doneKnot.toWords()

    /** Part stitches finished, out of [Pattern.partials]. */
    val donePartialCount: Int get() = pattern.partials.indices.count { it in donePart }
    val doneBackstitchCount: Int get() = pattern.backstitches.indices.count { it in doneBack }
    val doneKnotCount: Int get() = pattern.knots.indices.count { it in doneKnot }

    /**
     * True when every full, part and backstitch, knot and bead is ticked off ("finished" in the
     * architecture's rule D2). A pattern with no full stitches, only backstitch say, is finished
     * when all it has is ticked; an empty pattern never is.
     */
    val everythingDone: Boolean get() {
        val all = totalStitches + pattern.partials.size + pattern.backstitches.size + pattern.knots.size
        return all > 0 && doneStitches >= totalStitches &&
            donePartialCount >= pattern.partials.size && doneBackstitchCount >= pattern.backstitches.size && doneKnotCount >= pattern.knots.size
    }

    /** Stitches of type [type] still to do. */
    fun left(type: StitchFilter): Int = when (type) {
        StitchFilter.FULL -> totalStitches - doneStitches
        StitchFilter.BACKSTITCH -> pattern.backstitches.size - doneBackstitchCount
        StitchFilter.KNOT -> pattern.knots.size - doneKnotCount
        StitchFilter.HALF, StitchFilter.QUARTER -> pattern.partials.indices.count { type.allows(StitchKind.PARTIAL, pattern.partials[it].kind) && it !in donePart }
    }

    /** Colours whose full stitches are all done, by palette index. */
    fun finishedColours(): Set<Int> = totals.indices.filter { totals[it] > 0 && doneCounts[it] >= totals[it] }.toSet()

    fun forEachDone(action: (Int) -> Unit) = done.forEach(action)

    /** Copies the current progress into [project]. */
    fun writeTo(project: Project, now: Long): Project = project.copy(
        doneCells = doneWords(),
        doneBackstitches = doneBackstitchWords(),
        donePartials = donePartialWords(),
        doneKnots = doneKnotWords(),
        recentCells = recentCells,
        lastColor = if (lastColor >= 0) lastColor else project.lastColor,
        updatedAt = now,
    )

    companion object {
        const val MAX_RECENT = 50
    }
}
