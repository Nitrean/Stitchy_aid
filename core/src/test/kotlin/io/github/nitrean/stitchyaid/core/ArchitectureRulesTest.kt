package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.demo.DemoPatterns
import io.github.nitrean.stitchyaid.core.edit.PatternEditor
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.DayProgress
import io.github.nitrean.stitchyaid.core.model.Knot
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.PartialStitch
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.progress.CellSet
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.Milestones
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.progress.ProjectSummary
import io.github.nitrean.stitchyaid.core.threads.SkeinCalculator
import io.github.nitrean.stitchyaid.core.threads.FabricCalculator
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import io.github.nitrean.stitchyaid.core.progress.StitchFilter
import io.github.nitrean.stitchyaid.core.threads.ThreadUsage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Checks the rules in docs/ARCHITECTURE.md that the logic must keep. */
class ArchitectureRulesTest {
    private val black = PaletteEntry(ThreadColor("DMC", "310", "Black", 0), "X")
    private val red = PaletteEntry(ThreadColor("DMC", "321", "Red", 0xC72B3B), "O")

    // ---- Rule D2: what "finished" means ------------------------------------------------

    @Test fun backstitchOnlyPatternCanBeFinished() {
        val p = Pattern("Lines", 3, 3, listOf(black), IntArray(9) { Pattern.EMPTY },
            backstitches = listOf(Backstitch(0f, 0f, 3f, 0f, 0), Backstitch(0f, 0f, 0f, 3f, 0)))
        val t = ProgressTracker(p)
        assertFalse(t.everythingDone)
        t.toggleBackstitch(0)
        assertFalse(t.everythingDone)
        t.toggleBackstitch(1)
        assertTrue(t.everythingDone, "a pattern of backstitch only is finished once every line is ticked")
    }

    @Test fun emptyPatternIsNeverFinished() {
        val t = ProgressTracker(Pattern("Empty", 2, 2, listOf(black), IntArray(4) { Pattern.EMPTY }))
        assertFalse(t.everythingDone)
    }

    @Test fun wellDoneWaitsForTheBackstitch() {
        val p = Pattern("Mixed", 2, 1, listOf(black, red), intArrayOf(0, 1), backstitches = listOf(Backstitch(0f, 0f, 2f, 0f, 0)))
        val t = ProgressTracker(p)
        var state = Milestones.state(t)

        t.toggle(0)
        val first = Milestones.state(t)
        assertEquals(Milestones.Event.ColourFinished(0), Milestones.after(state, first))
        state = first

        t.toggle(1) // every full stitch done, the backstitch isn't: a colour cheer, not "Well done"
        val second = Milestones.state(t)
        assertEquals(Milestones.Event.ColourFinished(1), Milestones.after(state, second))
        state = second

        t.toggleBackstitch(0)
        val third = Milestones.state(t)
        assertEquals(Milestones.Event.PatternFinished, Milestones.after(state, third))
        assertNull(Milestones.after(third, third), "nothing new, nothing to cheer")
    }

    @Test fun undoingAfterFinishingDoesNotCheerAgainUntilFinishedAgain() {
        val p = Pattern("One", 1, 1, listOf(black), intArrayOf(0))
        val t = ProgressTracker(p)
        val before = Milestones.state(t)
        t.toggle(0)
        val done = Milestones.state(t)
        assertEquals(Milestones.Event.PatternFinished, Milestones.after(before, done))
        t.undo()
        val undone = Milestones.state(t)
        assertNull(Milestones.after(done, undone))
        t.redo()
        assertEquals(Milestones.Event.PatternFinished, Milestones.after(undone, Milestones.state(t)))
    }

    // ---- Threads follow the same progress -----------------------------------------------

    @Test fun skeinsLeftTakeAwayDonePartStitches() {
        // Many part stitches, so they need several skeins on their own.
        val n = 4000
        val w = 100
        val partials = (0 until n).map { PartialStitch(it % w, it / w, PartialKind.HALF_FORWARD, 0) }
        val p = Pattern("Halves", w, n / w, listOf(black), IntArray(n) { Pattern.EMPTY }, partials = partials)
        val project = PatternImporter.newProject(p, 0L)
        val before = ThreadUsage.forProject(project).single()
        assertEquals(before.stitches, before.stitchesLeft)

        val t = ProgressTracker(project)
        for (i in partials.indices) t.togglePartial(i)
        val after = ThreadUsage.forProject(t.writeTo(project, 1L)).single()
        assertEquals(0, after.stitchesLeft, "every part stitch is done")
        assertEquals(0, after.skeinsLeft)
        assertTrue(after.skeins > 0)
    }

    @Test fun backstitchThreadCountsItsStrands() {
        fun need(strands: Int) = ThreadUsage.forProject(
            PatternImporter.newProject(
                Pattern("L", 50, 50, listOf(black), IntArray(2500) { Pattern.EMPTY },
                    backstitches = (0 until 50).map { Backstitch(0f, it.toFloat(), 50f, it.toFloat(), 0, strands) }),
                0L,
            ),
        ).single().backstitchCells
        assertEquals(need(1) * 2, need(2), 0.001)
    }

    // ---- History ---------------------------------------------------------------------------

    @Test fun daysInARowDontDropToZeroInTheMorning() {
        val h = listOf(DayProgress(10, 5), DayProgress(11, 9), DayProgress(12, 20))
        assertEquals(3, History.streak(h, 12))
        assertEquals(3, History.streak(h, 13), "nothing yet today: the run up to yesterday still counts")
        assertEquals(0, History.streak(h, 14), "a whole day missed ends the run")
    }

    // ---- Single sources of truth (pass 1) ----------------------------------------------

    @Test fun summaryFinishedFollowsRuleD2() {
        val p = Pattern("Lines", 3, 3, listOf(black), IntArray(9) { Pattern.EMPTY },
            backstitches = listOf(Backstitch(0f, 0f, 3f, 0f, 0)))
        val project = PatternImporter.newProject(p, 0L)
        assertTrue(ProjectSummary(project, 0).notStarted)
        assertFalse(ProjectSummary(project, 0).finished)
        assertEquals(ProjectSummary.Stage.NOT_STARTED, ProjectSummary(project, 0).stage)
        val t = ProgressTracker(project)
        t.toggleBackstitch(0)
        val after = ProjectSummary(t.writeTo(project, 1L), 0)
        assertTrue(after.finished, "Home, the project page and the Stitcher all call this finished")
        assertFalse(after.notStarted)
        assertEquals(ProjectSummary.Stage.FINISHED, after.stage)
        assertEquals(1, after.linesDone)
    }

    @Test fun summaryFollowsAnOpenTracker() {
        val project = PatternImporter.newProject(DemoPatterns.ALL.first().pattern, 0L)
        val t = ProgressTracker(project)
        val first = project.pattern.cells.indexOfFirst { it >= 0 }
        t.toggle(first)
        val s = ProjectSummary(project, 5, t, doneAtStart = 0)
        assertEquals(1, s.done)
        assertEquals(ProjectSummary.Stage.STITCHING, s.stage)
        assertEquals(s.total - 1, s.left)
        assertEquals(1, s.doneToday, "no history yet: today counts from when the Stitcher was opened")
    }

    @Test fun oneSkeinFormulaEverywhere() {
        val project = halfDone(DemoPatterns.ALL.first().id)
        val count = project.pattern.fabricCount
        for (need in ThreadUsage.forProject(project)) {
            val strands = project.pattern.palette[need.color].strands
            assertEquals(SkeinCalculator.skeins(need.stitches, need.backstitchCells, count, strands), need.skeins, "colour ${need.color}")
        }
    }

    @Test fun fabricCountsAreOneList() {
        assertTrue(14 in FabricCalculator.COUNTS && 18 in FabricCalculator.COUNTS)
        assertEquals(FabricCalculator.COUNTS.sorted(), FabricCalculator.COUNTS)
    }

    @Test fun todayIsTheLocalDay() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val ahead = java.util.TimeZone.getTimeZone("GMT+10")
        val lateEvening = 86_400_000L * 100 + 20 * 3_600_000L
        assertEquals(100, History.today(lateEvening, utc))
        assertEquals(101, History.today(lateEvening, ahead), "past midnight where the stitcher lives")
    }

    // ---- Pass 2: rules moved out of the screens ------------------------------------------

    @Test fun shortOnlyWhenTheSewingBoxIsKept() {
        val project = PatternImporter.newProject(DemoPatterns.ALL.first().pattern, 0L)
        val none = ThreadUsage.library(listOf(project), emptyMap())
        assertTrue(none.none { it.short }, "nothing entered in the box: nothing is called short")
        assertTrue(ThreadUsage.toBuy(none, emptySet()).isEmpty())
        val some = ThreadUsage.library(listOf(project), mapOf("DMC|BLANC" to 1))
        assertTrue(some.any { it.short })
        assertEquals(some.filter { it.short }.map { it.key }, ThreadUsage.toBuy(some, emptySet()).map { it.key })
        val ticked = some.first().key
        assertTrue(ThreadUsage.toBuy(some, setOf(ticked)).any { it.key == ticked })
    }

    @Test fun threadSearchPutsTheExactNumberFirst() {
        val found = ThreadCatalog.DMC.search("DMC 310")
        assertEquals("310", found.first().code)
        assertTrue(ThreadCatalog.DMC.search("black").any { it.code == "310" })
        assertEquals(40, ThreadCatalog.DMC.search("").size)
    }

    @Test fun stitchesLeftByTypeAddUp() {
        val project = halfDone(DemoPatterns.ALL.first().id)
        val t = ProgressTracker(project)
        val p = project.pattern
        val types = StitchFilter.presentIn(p)
        assertTrue(StitchFilter.FULL in types)
        assertEquals(t.totalStitches - t.doneStitches, t.left(StitchFilter.FULL))
        assertEquals(p.backstitches.size - t.doneBackstitchCount, t.left(StitchFilter.BACKSTITCH))
        assertEquals(p.partials.size - t.donePartialCount, t.left(StitchFilter.HALF) + t.left(StitchFilter.QUARTER))
    }

    // ---- Rule D1: edits keep the data consistent ------------------------------------------

    /** Done bits only on stitches that exist; every colour index in range. */
    private fun assertConsistent(project: Project, what: String) {
        val p = project.pattern
        assertEquals(p.width * p.height, p.cells.size, what)
        val colours = p.palette.indices
        assertTrue(p.cells.all { it == Pattern.EMPTY || it in colours }, "$what: cell colours")
        assertTrue(p.partials.all { it.color in colours && p.inBounds(it.x, it.y) }, "$what: part stitches")
        assertTrue(p.backstitches.all { it.color in colours }, "$what: backstitch colours")
        assertTrue(p.knots.all { it.color in colours }, "$what: knot colours")
        CellSet(project.doneCells).forEach { assertTrue(p.cells.getOrElse(it) { Pattern.EMPTY } >= 0, "$what: done bit on empty square $it") }
        CellSet(project.donePartials).forEach { assertTrue(it in p.partials.indices, "$what: done part stitch $it") }
        CellSet(project.doneBackstitches).forEach { assertTrue(it in p.backstitches.indices, "$what: done backstitch $it") }
        CellSet(project.doneKnots).forEach { assertTrue(it in p.knots.indices, "$what: done knot $it") }
        assertTrue(project.chartNotes.all { p.inBounds(it.x, it.y) }, "$what: notes on the chart")
        assertTrue(project.recentCells.all { p.cells.getOrElse(it) { Pattern.EMPTY } >= 0 }, "$what: recent stitches")
    }

    private fun halfDone(demo: String): Project {
        val base = PatternImporter.newProject(DemoPatterns.find(demo)!!.pattern, 0L)
        val p = base.pattern
        val t = ProgressTracker(base)
        t.mark(p.cells.indices.filter { p.cells[it] >= 0 && it % 2 == 0 }.toIntArray(), true)
        p.backstitches.indices.filter { it % 2 == 0 }.forEach { t.toggleBackstitch(it) }
        p.partials.indices.forEach { t.togglePartial(it) }
        p.knots.indices.forEach { t.toggleKnot(it) }
        return t.writeTo(base.copy(chartNotes = listOf(io.github.nitrean.stitchyaid.core.model.ChartNote(1, 1, "note"))), 1L)
    }

    @Test fun everyEditKeepsTheProjectConsistent() {
        for (demo in DemoPatterns.ALL.map { it.id }) {
            val start = halfDone(demo)
            assertConsistent(start, "$demo as made")
            val h = start.pattern.height
            val w = start.pattern.width
            val edits: List<Pair<String, (Project) -> Project>> = listOf(
                "remove first row" to { p -> PatternEditor.removeRows(p, 0, 0, 2L) },
                "remove last row" to { p -> PatternEditor.removeRows(p, h - 1, h - 1, 2L) },
                "remove middle columns" to { p -> PatternEditor.removeColumns(p, w / 2 - 1, w / 2, 2L) },
                "add row" to { p -> PatternEditor.insertRow(p, h / 2, 2L) },
                "add column at the end" to { p -> PatternEditor.insertColumn(p, w, 2L) },
                "mirror" to { p -> PatternEditor.mirror(p, true, 2L) },
                "flip" to { p -> PatternEditor.mirror(p, false, 2L) },
                "merge" to { p -> PatternEditor.merge(p, 0, p.pattern.palette.lastIndex, 2L) },
                "clear a row" to { p -> PatternEditor.paint(p, (0 until w).map { it }, Pattern.EMPTY, 2L) },
                "paint" to { p -> PatternEditor.paint(p, (0 until w).map { w + it }, 0, 2L) },
            )
            for ((name, edit) in edits) {
                val after = edit(start)
                assertConsistent(after, "$demo, $name")
                assertTrue(after.updatedAt != start.updatedAt || after === start, "$demo, $name: a change gets a new updatedAt")
            }
        }
    }

    @Test fun editsKeepProgressOnTheSquaresThatStay() {
        val start = halfDone("cottage")
        val done = ProgressTracker(start).doneStitches
        val mirrored = PatternEditor.mirror(start, leftRight = true, now = 2L)
        assertEquals(done, ProgressTracker(mirrored).doneStitches)
        val twice = PatternEditor.mirror(mirrored, leftRight = true, now = 3L)
        assertTrue(start.pattern.cells.contentEquals(twice.pattern.cells))
        assertTrue(start.doneCells.contentEquals(twice.doneCells))
        val grown = PatternEditor.insertRow(start, 0, 2L)
        assertEquals(done, ProgressTracker(grown).doneStitches)
        assertEquals(start.pattern.height + 1, grown.pattern.height)
        val shrunk = PatternEditor.removeRows(grown, 0, 0, 3L)
        assertTrue(start.pattern.cells.contentEquals(shrunk.pattern.cells))
        assertTrue(start.doneCells.contentEquals(shrunk.doneCells))
        assertEquals(start.doneBackstitches.toList(), shrunk.doneBackstitches.toList())
        assertEquals(start.pattern.backstitches, shrunk.pattern.backstitches)
    }

    @Test fun knotsMarkedDoneStayMarkedAfterMirror() {
        val p = Pattern("K", 4, 4, listOf(black), IntArray(16) { Pattern.EMPTY }, knots = listOf(Knot(1f, 1f, 0), Knot(3f, 2f, 0)))
        val t = ProgressTracker(p)
        t.toggleKnot(1)
        val m = PatternEditor.mirror(t.writeTo(PatternImporter.newProject(p, 0L), 1L), true, 2L)
        assertEquals(Knot(1f, 2f, 0), m.pattern.knots[1])
        assertTrue(ProgressTracker(m).isKnotDone(1))
    }
}
