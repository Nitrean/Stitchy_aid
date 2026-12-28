package io.github.nitrean.stitchyaid.core.image

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.color.Lab
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Replaces threads in a pattern made from a picture, alone or together with their lighter and darker shades. */
object ColourEdits {
    /** Up to this difference a thread is still "the same one" after the picture was worked out again. */
    private const val SAME = 9.0

    /** Below this strength a colour counts as a grey. */
    private const val GREY = 11.0

    fun apply(grid: ColouredGrid, edits: List<ColourEdit>, catalog: ThreadCatalog = ThreadCatalog.DMC): ColouredGrid {
        var palette = grid.palette
        val cells = grid.cells.copyOf()
        for (e in edits) {
            val at = find(palette, e.from, catalog)
            if (at < 0) continue
            when (e.kind) {
                EditKind.SWAP -> {
                    val to = catalog.find(e.to) ?: continue
                    val changes = if (e.shades) shadeSwap(palette, at, to, catalog) else mapOf(at to to)
                    palette = palette.mapIndexed { i, t -> changes[i] ?: t }
                }
                EditKind.LEAVE_OUT -> {
                    val counts = ColouredGrid(palette, cells).counts()
                    val own = ColorMath.toLab(palette[at].rgb)
                    val other = palette.indices.filter { it != at && counts[it] > 0 }.minByOrNull { ColorMath.deltaE2000(own, ColorMath.toLab(palette[it].rgb)) } ?: continue
                    for (i in cells.indices) if (cells[i] == at) cells[i] = other
                }
                EditKind.UNSTITCHED -> for (i in cells.indices) if (cells[i] == at) cells[i] = Pattern.EMPTY
            }
            // Two colours that now use the same thread are one colour; one with no stitches is gone.
            val used = ColouredGrid(palette, cells).counts()
            val left = palette.filterIndexed { i, _ -> used[i] > 0 }.distinct()
            val map = IntArray(palette.size) { left.indexOf(palette[it]) }
            for (i in cells.indices) if (cells[i] >= 0) cells[i] = map[cells[i]]
            palette = left
        }
        return ColouredGrid(palette, cells)
    }

    private fun find(palette: List<ThreadColor>, code: String, catalog: ThreadCatalog): Int {
        val exact = palette.indexOfFirst { it.code == code }
        if (exact >= 0) return exact
        val lab = ColorMath.toLab(catalog.find(code)?.rgb ?: return -1)
        val near = palette.indices.minByOrNull { ColorMath.deltaE2000(lab, ColorMath.toLab(palette[it].rgb)) } ?: return -1
        return if (ColorMath.deltaE2000(lab, ColorMath.toLab(palette[near].rgb)) <= SAME) near else -1
    }

    /** The lighter and darker threads of the same colour as [at] (itself included). */
    fun shadesOf(palette: List<ThreadColor>, at: Int): List<Int> {
        val own = ColorMath.toLab(palette[at].rgb)
        return palette.indices.filter { i -> i == at || sameColour(own, ColorMath.toLab(palette[i].rgb)) }
    }

    private fun sameColour(a: Lab, b: Lab): Boolean {
        val ca = hypot(a.a, a.b); val cb = hypot(b.a, b.b)
        if (ca < GREY || cb < GREY) return ca < GREY && cb < GREY
        var turn = abs(Math.toDegrees(atan2(a.b, a.a) - atan2(b.b, b.a)))
        if (turn > 180) turn = 360 - turn
        return turn <= 28
    }

    /**
     * [to] in place of the thread [at], and for each of its shades a thread that is just as much
     * lighter or darker than [to]. Shades stay different threads, so the shading isn't lost.
     */
    fun shadeSwap(palette: List<ThreadColor>, at: Int, to: ThreadColor, catalog: ThreadCatalog = ThreadCatalog.DMC): Map<Int, ThreadColor> {
        val own = ColorMath.toLab(palette[at].rgb)
        val goal = ColorMath.toLab(to.rgb)
        val shades = shadesOf(palette, at)
        val result = linkedMapOf(at to to)
        // Darker shades share the room below the new colour, lighter ones the room above it.
        val lowest = shades.minOf { ColorMath.toLab(palette[it].rgb).l }
        val highest = shades.maxOf { ColorMath.toLab(palette[it].rgb).l }
        val down = if (own.l - lowest > 0) minOf(1.0, (goal.l - 8).coerceAtLeast(2.0) / (own.l - lowest)) else 1.0
        val up = if (highest - own.l > 0) minOf(1.0, (97 - goal.l).coerceAtLeast(2.0) / (highest - own.l)) else 1.0
        val ownStrength = hypot(own.a, own.b)
        for (i in shades.sortedBy { abs(ColorMath.toLab(palette[it].rgb).l - own.l) }) {
            if (i == at) continue
            val lab = ColorMath.toLab(palette[i].rgb)
            val step = lab.l - own.l
            val strength = if (ownStrength < GREY) 1.0 else (hypot(lab.a, lab.b) / ownStrength).coerceIn(0.5, 1.4)
            val want = ColorMath.labToRgb(goal.l + step * (if (step < 0) down else up), goal.a * strength, goal.b * strength)
            val free = catalog.threads.indices.filter { catalog.threads[it] !in result.values }
            result[i] = catalog.threads[catalog.nearestIndex(want, free)]
        }
        return result
    }
}
