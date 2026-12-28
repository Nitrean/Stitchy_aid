package io.github.nitrean.stitchyaid.core.threads

import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.progress.CellSet
import kotlin.math.hypot

/** How much of one thread a project uses. */
data class ThreadNeed(
    /** The colour's index in the pattern's palette. */
    val color: Int,
    val thread: ThreadColor,
    /** Full stitches in this colour, plus partial stitches counted as half. */
    val stitches: Int,
    val stitchesLeft: Int,
    /** Backstitch length in cells, times the strands it is stitched with. */
    val backstitchCells: Double,
    /** Skeins for the whole pattern. */
    val skeins: Int,
    /** Skeins still to be used for what's left to stitch. */
    val skeinsLeft: Int,
) {
    val key: String get() = ThreadUsage.key(thread)
}

/** One line of the thread library across all projects, with what's owned and what's still needed. */
data class LibraryLine(
    val thread: ThreadColor,
    /** Which projects use it, by title. */
    val projects: List<String>,
    val skeinsNeeded: Int,
    val skeinsLeft: Int,
    val owned: Int,
    /** The person keeps their sewing box in the app (something is entered). Without it, "short" would say nothing. */
    val boxKept: Boolean = true,
) {
    /** Skeins still missing to finish everything left to stitch. */
    val missing: Int get() = (skeinsLeft - owned).coerceAtLeast(0)
    val key: String get() = ThreadUsage.key(thread)
    /** Used by at least one pattern (not just a thread in the sewing box). */
    val used: Boolean get() = projects.isNotEmpty()
    /** Used, and there aren't enough skeins in the sewing box to finish (only when the box is kept). */
    val short: Boolean get() = boxKept && used && missing > 0
}

/**
 * Works out how many skeins of each colour a project (or all projects together)
 * needs, so it's easy to see which colours are needed. Colour codes only.
 */
object ThreadUsage {
    /** The shopping list: threads ticked as needed, and threads that are short. */
    fun toBuy(lines: List<LibraryLine>, needed: Set<String>): List<LibraryLine> = lines.filter { it.key in needed || it.short }

    /** The DMC numbers of the threads that are in the sewing box ([owned] is skeins by [key]). */
    fun ownedCodes(owned: Map<String, Int>): Set<String> =
        ThreadCatalog.DMC.threads.filter { (owned[key(it)] ?: 0) > 0 }.map { it.code }.toSet()

    fun key(t: ThreadColor) = "${t.brand.uppercase()}|${t.code.uppercase()}"

    fun forProject(project: Project): List<ThreadNeed> {
        val pattern = project.pattern
        val done = CellSet(project.doneCells)
        val total = IntArray(pattern.palette.size)
        val left = IntArray(pattern.palette.size)
        for (i in pattern.cells.indices) {
            val c = pattern.cells[i]
            if (c < 0) continue
            total[c]++
            if (i !in done) left[c]++
        }
        val partial = IntArray(pattern.palette.size)
        val partialLeft = IntArray(pattern.palette.size)
        val donePart = CellSet(project.donePartials)
        pattern.partials.forEachIndexed { i, p ->
            partial[p.color]++
            if (i !in donePart) partialLeft[p.color]++
        }
        val back = DoubleArray(pattern.palette.size)
        val backLeft = DoubleArray(pattern.palette.size)
        val doneBack = CellSet(project.doneBackstitches)
        pattern.backstitches.forEachIndexed { i, b ->
            // Backstitch is often one strand, but not always: count the strands the pattern asks for.
            val len = hypot((b.x2 - b.x1).toDouble(), (b.y2 - b.y1).toDouble()) * b.strands.coerceIn(1, 6)
            back[b.color] += len
            if (i !in doneBack) backLeft[b.color] += len
        }
        return pattern.palette.mapIndexedNotNull { i, entry ->
            val stitches = total[i] + (partial[i] + 1) / 2
            if (stitches == 0 && back[i] == 0.0) return@mapIndexedNotNull null
            // Part stitches count as half a stitch each, for the whole pattern and for what's left.
            val stitchesLeft = left[i] + (partialLeft[i] + 1) / 2
            ThreadNeed(
                color = i,
                thread = entry.thread,
                stitches = stitches,
                stitchesLeft = stitchesLeft,
                backstitchCells = back[i],
                skeins = skeins(stitches, back[i], pattern.fabricCount, entry.strands),
                skeinsLeft = if (stitchesLeft == 0 && backLeft[i] == 0.0) 0 else skeins(stitchesLeft, backLeft[i], pattern.fabricCount, entry.strands),
            )
        }.sortedWith(codeOrder { it.thread })
    }

    /** All projects together. [owned] maps [key] to skeins already in the sewing box. */
    fun library(projects: List<Project>, owned: Map<String, Int>): List<LibraryLine> {
        data class Acc(val thread: ThreadColor, val projects: MutableList<String> = mutableListOf(), var needed: Int = 0, var left: Int = 0)
        val acc = LinkedHashMap<String, Acc>()
        for (p in projects) for (need in forProject(p)) {
            val a = acc.getOrPut(need.key) { Acc(need.thread) }
            a.projects += p.pattern.title
            a.needed += need.skeins
            a.left += need.skeinsLeft
        }
        // Threads someone owns but no project uses still show, so the sewing box list is complete.
        for ((key, count) in owned) {
            if (count > 0 && key !in acc) {
                val (brand, code) = key.split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                val t = if (brand == "DMC") ThreadCatalog.DMC.find(code) else null
                acc[key] = Acc(t ?: ThreadColor(brand, code, code, 0x888888))
            }
        }
        return acc.map { (key, a) -> LibraryLine(a.thread, a.projects.distinct(), a.needed, a.left, owned[key] ?: 0, boxKept = owned.isNotEmpty()) }
            .sortedWith(codeOrder { it.thread })
    }

    private fun skeins(stitches: Int, backCells: Double, fabricCount: Int, strands: Int): Int =
        SkeinCalculator.skeins(stitches, backCells, fabricCount, strands)

    /** DMC numbers in number order (B5200, 150, 310, 3865, Blanc, Ecru...). */
    private fun <T> codeOrder(thread: (T) -> ThreadColor): Comparator<T> = Comparator { a, b ->
        val ta = thread(a); val tb = thread(b)
        val brand = ta.brand.compareTo(tb.brand, ignoreCase = true)
        if (brand != 0) return@Comparator brand
        val na = ta.code.filter { it.isDigit() }.toIntOrNull()
        val nb = tb.code.filter { it.isDigit() }.toIntOrNull()
        when {
            na != null && nb != null && na != nb -> na.compareTo(nb)
            na != null && nb == null -> -1
            na == null && nb != null -> 1
            else -> ta.code.compareTo(tb.code, ignoreCase = true)
        }
    }
}
