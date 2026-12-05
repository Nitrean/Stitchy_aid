package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.PartialStitch
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.plan.Parking
import io.github.nitrean.stitchyaid.core.progress.CellSet
import io.github.nitrean.stitchyaid.core.progress.PartMerger
import io.github.nitrean.stitchyaid.core.progress.PartPlacement
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.progress.StitchHits
import io.github.nitrean.stitchyaid.core.progress.StitchKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StitchAlongTest {
    private val red = PaletteEntry(ThreadColor("DMC", "321", "Red", 0xC72B3B), "X")
    private val black = PaletteEntry(ThreadColor("DMC", "310", "Black", 0), "O")
    private val blue = PaletteEntry(ThreadColor("DMC", "820", "Blue", 0x0E2E86), "X")

    private fun project(p: Pattern, done: LongArray = LongArray(0)) = Project("p", p, doneCells = done, createdAt = 0, updatedAt = 0)

    @Test fun tapsPickTheRightKindOfStitch() {
        val cells = IntArray(9) { -1 }.also { it[0] = 0 }
        val p = Pattern(
            "t", 3, 3, listOf(red, black), cells,
            partials = listOf(PartialStitch(1, 1, PartialKind.QUARTER_TOP_LEFT, 1), PartialStitch(1, 1, PartialKind.QUARTER_BOTTOM_RIGHT, 0)),
            backstitches = listOf(Backstitch(0f, 3f, 3f, 3f, 1)),
        )
        assertEquals(StitchKind.FULL, StitchHits.at(p, 0.5f, 0.5f)!!.kind)
        val q1 = StitchHits.at(p, 1.2f, 1.2f)!!
        assertEquals(StitchKind.PARTIAL to 0, q1.kind to q1.index)
        val q2 = StitchHits.at(p, 1.8f, 1.7f)!!
        assertEquals(StitchKind.PARTIAL to 1, q2.kind to q2.index)
        assertEquals(StitchKind.BACKSTITCH, StitchHits.at(p, 1.5f, 2.9f)!!.kind)
        // Only the picked colour can be ticked.
        assertEquals(0, StitchHits.at(p, 1.8f, 1.7f, color = 1)!!.index)

        val t = ProgressTracker(p)
        assertTrue(t.toggle(q2))
        assertTrue(t.isPartialDone(1))
        assertTrue(t.toggle(StitchHits.at(p, 1.5f, 2.9f)!!))
        assertEquals(1, t.doneBackstitchCount)
        t.undo()
        assertEquals(0, t.doneBackstitchCount)
        t.undo()
        assertFalse(t.isPartialDone(1))
        t.redo()
        val saved = t.writeTo(project(p), 1)
        assertTrue(ProgressTracker(saved).isPartialDone(1))
    }

    @Test fun swipePathHasNoGaps() {
        val cells = StitchHits.cellsAlong(2, 5, 9, 5)
        assertEquals((2..9).map { it to 5 }, cells)
        assertEquals(6, StitchHits.cellsAlong(0, 0, 5, 2).size)
    }

    @Test fun parkingSpotsAreJustOutsideTheArea() {
        // 20 wide, 1 high: red everywhere except black at 3 and 15.
        val cells = IntArray(20) { 0 }.also { it[3] = 1; it[15] = 1 }
        val p = Pattern("t", 20, 1, listOf(red, black), cells)
        val area = listOf(0, 0, 9, 0)
        val spots = Parking.spots(p, area) { false }.associateBy { it.color }
        assertEquals(10, spots[0]!!.x)
        assertEquals(15, spots[1]!!.x)
        val colours = Parking.coloursIn(p, area) { it < 5 }
        assertEquals(listOf(0 to 5, 1 to 0), colours.map { it.color to it.left })
        assertEquals(listOf(10, 0, 19, 0), Parking.nextArea(p, area))
        assertEquals(listOf(10, 0, 19, 0), Parking.blockAt(p, 12))
        // Done stitches outside don't count.
        assertEquals(11, Parking.spots(p, area) { it == 10 }.first { it.color == 0 }.x)
    }

    @Test fun partBelowJoinsOnRepeatedRowsAndKeepsProgress() {
        // A striped chart 12 x 10; the new part repeats the last 2 rows, then 8 more.
        val rnd = java.util.Random(7)
        val grid = IntArray(12 * 18) { if (rnd.nextInt(3) == 0) 0 else 1 }
        fun colourAt(x: Int, y: Int) = grid[y * 12 + x]
        val base = Pattern("t", 12, 10, listOf(red, black), IntArray(120) { colourAt(it % 12, it / 12) })
        // The part lists threads the other way round, to check they are matched by number.
        val part = Pattern("t2", 12, 10, listOf(black, red), IntArray(120) { 1 - colourAt(it % 12, it / 12 + 8) })
        val done = CellSet().also { it.set(5, true); it.set(119, true) }.toWords()
        val r = PartMerger.add(project(base, done), part, PartPlacement.BELOW, 5)
        val p = r.project.pattern
        assertEquals(12, p.width)
        assertEquals(18, p.height)
        assertEquals(2, p.palette.size)
        for (y in 0 until 18) for (x in 0 until 12) assertEquals(colourAt(x, y), p.colorAt(x, y), "($x,$y)")
        val t = ProgressTracker(r.project)
        assertTrue(t.isDone(5) && t.isDone(119))
        assertEquals(2, t.doneStitches)
        assertTrue(r.how.contains("overlap"), r.how)
    }

    @Test fun samSizeChartGoesOnTopAndNewThreadsGetSymbols() {
        val base = Pattern("t", 4, 4, listOf(red), IntArray(16) { if (it < 8) 0 else -1 })
        val part = Pattern("t", 4, 4, listOf(red, blue), IntArray(16) { if (it < 8) 0 else 1 })
        val r = PartMerger.add(project(base, CellSet().also { it.set(2, true) }.toWords()), part, PartPlacement.AUTO, 1)
        val p = r.project.pattern
        assertEquals(4 to 4, p.width to p.height)
        assertEquals(2, p.palette.size)
        assertTrue(p.palette[1].symbol != p.palette[0].symbol)
        assertEquals(8, r.added)
        assertTrue(ProgressTracker(r.project).isDone(2))
    }

    @Test fun partToTheRightWithoutOverlapShiftsNothing() {
        val base = Pattern("t", 5, 5, listOf(red), IntArray(25) { 0 })
        val part = Pattern("t", 3, 5, listOf(black), IntArray(15) { 0 })
        val r = PartMerger.add(project(base, CellSet().also { it.set(24, true) }.toWords()), part, PartPlacement.RIGHT, 1)
        val p = r.project.pattern
        assertEquals(8, p.width)
        assertNotNull(p.palette.getOrNull(1))
        assertEquals(1, p.colorAt(6, 2))
        // Cell (4,4) was index 24; it is now 4*8+4.
        assertTrue(ProgressTracker(r.project).isDone(36))
    }

    @Test fun dailyGoalStreak() {
        var h = emptyList<io.github.nitrean.stitchyaid.core.model.DayProgress>()
        val H = io.github.nitrean.stitchyaid.core.progress.History
        h = H.record(h, 10, 50); h = H.record(h, 11, 100); h = H.record(h, 12, 160); h = H.record(h, 13, 170)
        assertEquals(10, H.doneOn(h, 13))
        assertEquals(3, H.goalStreak(h, 13, 50)) // Today (10) isn't there yet; days 10 to 12 count.
        assertEquals(1, H.goalStreak(h, 12, 60))
        assertEquals(0, H.goalStreak(h, 13, 0))
    }
}

class SymbolMaskTest {
    /** A 48 px square: grey grid line round the edge, coloured fill, and a black "X" (or a stray dot). */
    private fun square(fill: Int, stray: Boolean = false): IntArray {
        val n = 48
        return IntArray(n * n) { i ->
            val x = i % n; val y = i / n
            when {
                x == 0 || y == 0 || x == n - 1 || y == n - 1 -> 0x808080
                x in 10..37 && (kotlin.math.abs(x - y) <= 2 || kotlin.math.abs(x - (n - 1 - y)) <= 2) -> 0x000000
                stray && x in 30..36 && y in 6..10 -> 0x000000
                else -> fill
            }
        }
    }

    @kotlin.test.Test fun copiesTheSymbolAndIgnoresStrays() {
        val io = io.github.nitrean.stitchyaid.core.model.SymbolMask
        val clean = io.fromSquare(square(0xF4C430), 48)!!
        // Centre is ink, a corner is empty: an X.
        kotlin.test.assertTrue((clean[20 * 40 + 20].toInt() and 0xFF) > 200)
        kotlin.test.assertTrue((clean[2 * 40 + 20].toInt() and 0xFF) < 50)
        // Same symbol on another colour, plus one sample with a stray mark: the result matches the clean one.
        val merged = io.fromSquares(listOf(square(0x3366CC), square(0xF4C430, stray = true), square(0xFFFFFF)), 48)!!
        kotlin.test.assertTrue(io.similarity(clean, merged) > 0.95)
        kotlin.test.assertEquals(null, io.fromSquare(IntArray(48 * 48) { 0xFFFFFF }, 48))
        kotlin.test.assertTrue(io.decode(io.encode(clean))!!.contentEquals(clean))
    }
}
