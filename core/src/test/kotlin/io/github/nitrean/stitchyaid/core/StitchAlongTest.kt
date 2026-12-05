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
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.progress.StitchHits
import io.github.nitrean.stitchyaid.core.progress.StitchKind
import io.github.nitrean.stitchyaid.core.progress.StitchFilter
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




    @Test fun dailyGoalStreak() {
        var h = emptyList<io.github.nitrean.stitchyaid.core.model.DayProgress>()
        val H = io.github.nitrean.stitchyaid.core.progress.History
        h = H.record(h, 10, 50); h = H.record(h, 11, 100); h = H.record(h, 12, 160); h = H.record(h, 13, 170)
        assertEquals(10, H.doneOn(h, 13))
        assertEquals(3, H.goalStreak(h, 13, 50)) // Today (10) isn't there yet; days 10 to 12 count.
        assertEquals(1, H.goalStreak(h, 12, 60))
        assertEquals(0, H.goalStreak(h, 13, 0))
        // Day 4 (5 Jan 1970) was a Monday; day 31 is 1 February.
        assertEquals(4, H.periodStart(10, io.github.nitrean.stitchyaid.core.model.GoalPeriod.WEEK))
        assertEquals(31, H.periodStart(40, io.github.nitrean.stitchyaid.core.model.GoalPeriod.MONTH))
        assertEquals(120, H.doneInPeriod(h, 13, io.github.nitrean.stitchyaid.core.model.GoalPeriod.WEEK)) // Week starts Monday, day 11.
        var w = emptyList<io.github.nitrean.stitchyaid.core.model.DayProgress>()
        w = H.record(w, 5, 300); w = H.record(w, 12, 600); w = H.record(w, 19, 650)
        assertEquals(2, H.goalStreak(w, 19, 300, io.github.nitrean.stitchyaid.core.model.GoalPeriod.WEEK)) // This week (50) not yet; the two before count.
        assertEquals(650, H.doneInPeriod(w, 19, io.github.nitrean.stitchyaid.core.model.GoalPeriod.MONTH))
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

class StitchFilterTest {
    @kotlin.test.Test fun pickedTypeIsEasyToHit() {
        val red = io.github.nitrean.stitchyaid.core.model.PaletteEntry(io.github.nitrean.stitchyaid.core.model.ThreadColor("DMC", "321", "Red", 0xC72B3B), "X")
        val cells = IntArray(16) { 0 }.also { it[5] = -1; it[6] = -1 }
        val p = io.github.nitrean.stitchyaid.core.model.Pattern(
            "t", 4, 4, listOf(red), cells,
            partials = listOf(
                io.github.nitrean.stitchyaid.core.model.PartialStitch(1, 1, io.github.nitrean.stitchyaid.core.model.PartialKind.QUARTER_TOP_LEFT, 0),
                io.github.nitrean.stitchyaid.core.model.PartialStitch(2, 1, io.github.nitrean.stitchyaid.core.model.PartialKind.HALF_FORWARD, 0),
            ),
            backstitches = listOf(io.github.nitrean.stitchyaid.core.model.Backstitch(0f, 4f, 4f, 4f, 0)),
        )
        // Backstitch picked: a tap in the middle of a full square near the bottom still finds the line.
        kotlin.test.assertEquals(StitchKind.BACKSTITCH, StitchHits.at(p, 1.5f, 3.4f, types = setOf(StitchFilter.BACKSTITCH))!!.kind)
        kotlin.test.assertEquals(StitchKind.FULL, StitchHits.at(p, 1.5f, 3.4f)!!.kind)
        // Quarter picked: anywhere in its square.
        kotlin.test.assertEquals(0, StitchHits.at(p, 1.9f, 1.9f, types = setOf(StitchFilter.QUARTER))!!.index)
        kotlin.test.assertEquals(null, StitchHits.at(p, 2.5f, 1.5f, types = setOf(StitchFilter.QUARTER)))
        kotlin.test.assertEquals(1, StitchHits.at(p, 2.5f, 1.5f, types = setOf(StitchFilter.HALF))!!.index)
        kotlin.test.assertEquals(null, StitchHits.at(p, 0.5f, 0.5f, types = setOf(StitchFilter.HALF)))
        // Swiping along the bottom row with Backstitch picked marks the line; all in one undo.
        val hits = StitchHits.inCells(p, listOf(12, 13, 14, 15), setOf(StitchFilter.BACKSTITCH))
        kotlin.test.assertEquals(1, hits.size)
        val t = io.github.nitrean.stitchyaid.core.progress.ProgressTracker(p)
        kotlin.test.assertTrue(t.markHits(StitchHits.inCells(p, listOf(5, 6), StitchFilter.EVERY) + hits, true))
        kotlin.test.assertTrue(t.isPartialDone(0) && t.isPartialDone(1) && t.isBackstitchDone(0))
        t.undo()
        kotlin.test.assertTrue(!t.isPartialDone(0) && !t.isBackstitchDone(0))
    }

    @kotlin.test.Test fun severalTypesCanBeShown() {
        val red = io.github.nitrean.stitchyaid.core.model.PaletteEntry(io.github.nitrean.stitchyaid.core.model.ThreadColor("DMC", "321", "Red", 0xC72B3B), "X")
        val cells = IntArray(16) { 0 }.also { it[13] = -1 }
        val p = io.github.nitrean.stitchyaid.core.model.Pattern(
            "t", 4, 4, listOf(red), cells,
            partials = listOf(io.github.nitrean.stitchyaid.core.model.PartialStitch(1, 3, io.github.nitrean.stitchyaid.core.model.PartialKind.QUARTER_TOP_LEFT, 0)),
            backstitches = listOf(io.github.nitrean.stitchyaid.core.model.Backstitch(0f, 4f, 4f, 4f, 0)),
        )
        val parts = setOf(StitchFilter.QUARTER, StitchFilter.BACKSTITCH)
        // A tap in the part stitch's square finds it, even though the line is close.
        kotlin.test.assertEquals(StitchKind.PARTIAL, StitchHits.at(p, 1.3f, 3.4f, types = parts)!!.kind)
        // Right on the line still finds the line.
        kotlin.test.assertEquals(StitchKind.BACKSTITCH, StitchHits.at(p, 1.5f, 3.95f, types = parts)!!.kind)
        // Next to it, where there is only a hidden full stitch, the wide reach finds the line.
        kotlin.test.assertEquals(StitchKind.BACKSTITCH, StitchHits.at(p, 2.5f, 3.5f, types = parts)!!.kind)
        // Full stitches hidden: nothing there to hit away from the line.
        kotlin.test.assertEquals(null, StitchHits.at(p, 2.5f, 1.5f, types = parts))
        kotlin.test.assertEquals(2, StitchHits.inCells(p, listOf(12, 13, 14, 15), parts).size)
        kotlin.test.assertTrue(StitchFilter.shows(parts, StitchKind.PARTIAL, io.github.nitrean.stitchyaid.core.model.PartialKind.QUARTER_TOP_LEFT))
        kotlin.test.assertTrue(!StitchFilter.shows(parts, StitchKind.FULL))
    }
}
