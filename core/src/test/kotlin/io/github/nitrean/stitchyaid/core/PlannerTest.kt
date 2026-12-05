package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.io.ImportResult
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.plan.PlanSettings
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy
import io.github.nitrean.stitchyaid.core.plan.StartPoint
import io.github.nitrean.stitchyaid.core.plan.StitchPlanner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlannerTest {
    // 310 on the left, 321 on the right, a lone 321 patch top-left, one empty square.
    private val p: Pattern = (PatternImporter.import(
        ("321,310,310,321,321\n" +
            "310,310,310,321,321\n" +
            "310,310,-,321,321\n").toByteArray(), "t.csv",
    ) as ImportResult.Success).project.pattern

    private fun none(@Suppress("UNUSED_PARAMETER") i: Int) = false

    @Test fun byColourStartsNearTheStart() {
        val right = StitchPlanner.plan(p, ::none, PlanSettings(PlanStrategy.BY_COLOUR, StartPoint.TOP_RIGHT))
        assertEquals("321", p.palette[right.first().color].thread.code)
        val left = StitchPlanner.plan(p, ::none, PlanSettings(PlanStrategy.BY_COLOUR, StartPoint.BOTTOM_LEFT))
        assertEquals("310", p.palette[left.first().color].thread.code)
        assertEquals(14, left.sumOf { it.remaining })
    }

    @Test fun rowsColumnsAndDirection() {
        val rows = StitchPlanner.plan(p, ::none, PlanSettings(PlanStrategy.BY_ROW, StartPoint.BOTTOM_LEFT))
        assertEquals(listOf("Row 3", "Row 2", "Row 1"), rows.map { it.title })
        val cols = StitchPlanner.plan(p, ::none, PlanSettings(PlanStrategy.BY_COLUMN, StartPoint.TOP_RIGHT))
        assertEquals("Column 5", cols.first().title)
        val centre = StitchPlanner.plan(p, ::none, PlanSettings(PlanStrategy.BY_COLUMN, StartPoint.CENTRE))
        assertEquals("Column 3", centre.first().title)
        assertEquals(2, centre.first().remaining) // the empty square is skipped
    }

    @Test fun areasAreSeparatePatches() {
        val areas = StitchPlanner.plan(p, ::none, PlanSettings(PlanStrategy.BY_AREA, StartPoint.TOP_LEFT))
        assertEquals(3, areas.size)
        assertEquals(1, areas.first().remaining) // the lone square in the corner
    }

    @Test fun adaptsToWhatIsDoneAndWhereTheStitcherWent() {
        val s = PlanSettings(PlanStrategy.BY_ROW, StartPoint.TOP_LEFT)
        val done = setOf(0, 1, 2, 3, 4)
        val plan = StitchPlanner.plan(p, { it in done }, s)
        assertEquals("Row 2", plan.first().title) // row 1 finished, so it drops out

        // The stitcher marks a square in row 3: that row becomes the current step.
        val key = StitchPlanner.keyFor(p, 11, s, { it in done })
        val followed = StitchPlanner.plan(p, { it in done }, s.copy(focus = key))
        assertEquals("Row 3", followed.first().title)

        // Skipping sends it to the end.
        val skipped = StitchPlanner.plan(p, { it in done }, s.copy(skipped = listOf("r:1")))
        assertEquals("Row 3", skipped.first().title)
        assertEquals("Row 2", skipped.last().title)
    }

    @Test fun pickedColourComesFirst() {
        val c321 = p.palette.indexOfFirst { it.thread.code == "321" }
        val plan = StitchPlanner.plan(p, ::none, PlanSettings(PlanStrategy.BY_COLOUR, StartPoint.BOTTOM_LEFT), colour = c321)
        assertEquals(c321, plan.first().color)
        val rows = StitchPlanner.plan(p, ::none, PlanSettings(PlanStrategy.BY_ROW, StartPoint.TOP_LEFT), colour = c321)
        assertTrue(p.cells[rows.first().cells.first()] == c321)
    }

    @Test fun blocksSnakeFromACorner() {
        val big = Pattern("b", 25, 12, p.palette, IntArray(25 * 12) { 0 })
        val blocks = StitchPlanner.plan(big, ::none, PlanSettings(PlanStrategy.BY_BLOCK, StartPoint.TOP_LEFT))
        assertEquals(listOf("b:0,0", "b:1,0", "b:2,0", "b:2,1", "b:1,1", "b:0,1"), blocks.map { it.key })
    }
}
