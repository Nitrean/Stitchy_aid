package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.edit.PatternEditor
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.ChartNote
import io.github.nitrean.stitchyaid.core.model.Knot
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.PartialStitch
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditorTest {
    private fun project(): io.github.nitrean.stitchyaid.core.model.Project {
        val pal = listOf(
            PaletteEntry(ThreadColor("DMC", "310", "Black", 0), "X"),
            PaletteEntry(ThreadColor("DMC", "321", "Red", 0xC72B3B), "O"),
            PaletteEntry(ThreadColor("DMC", "321", "Red", 0xC72B3B), "Ø"), // the same red, read twice
        )
        // 4 × 3: row 0 = 0 0 1 2, row 1 = 1 1 2 2, row 2 = 0 1 2 -1
        val cells = intArrayOf(0, 0, 1, 2, 1, 1, 2, 2, 0, 1, 2, -1)
        val p = Pattern("T", 4, 3, pal, cells,
            partials = listOf(PartialStitch(3, 2, PartialKind.HALF_BACK, 2)),
            backstitches = listOf(Backstitch(0f, 2f, 4f, 2f, 0), Backstitch(1f, 1f, 1f, 2f, 0)),
            knots = listOf(Knot(3f, 3f, 2)))
        val t = ProgressTracker(p)
        t.mark(intArrayOf(0, 5, 10), true)
        t.toggleBackstitch(0)
        t.toggleKnot(0)
        return t.writeTo(PatternImporter.newProject(p, 0L).copy(chartNotes = listOf(ChartNote(2, 2, "here"))), 1L)
    }

    @Test fun mergeKeepsStitchesAndProgress() {
        val m = PatternEditor.merge(project(), 2, 1, 5L)
        assertEquals(2, m.pattern.palette.size)
        assertEquals(listOf(0, 0, 1, 1, 1, 1, 1, 1, 0, 1, 1, -1), m.pattern.cells.toList())
        assertEquals(1, m.pattern.partials.single().color)
        assertEquals(1, m.pattern.knots.single().color)
        val t = ProgressTracker(m)
        assertTrue(t.isDone(0) && t.isDone(5) && t.isDone(10))
        assertEquals(5L, m.updatedAt)
        // Merging the other way round gives the same picture.
        val back = PatternEditor.merge(project(), 1, 2, 5L)
        assertEquals("Ø", back.pattern.palette[1].symbol)
        assertEquals(m.pattern.cells.toList(), back.pattern.cells.toList())
    }

    @Test fun recolourAndSymbolAndStrands() {
        val anchor = ThreadCatalog.DMC.find("817")!!
        var p = PatternEditor.recolour(project(), 1, anchor, 2L)
        p = PatternEditor.setSymbol(p, 1, "♥", 2L)
        p = PatternEditor.setStrands(p, 1, 3, 2L)
        assertEquals("817", p.pattern.palette[1].thread.code)
        assertEquals("♥", p.pattern.palette[1].symbol)
        assertEquals(3, p.pattern.palette[1].strands)
        p = PatternEditor.addColour(p, ThreadCatalog.DMC.find("3865")!!, 3L)
        assertEquals(4, p.pattern.palette.size)
        assertTrue(p.pattern.palette.last().symbol !in listOf("X", "O", "Ø", "♥"))
    }

    @Test fun paintAndClear() {
        var p = PatternEditor.paint(project(), listOf(1, 11), 1, 2L)
        assertEquals(1, p.pattern.cells[1])
        assertEquals(1, p.pattern.cells[11])
        p = PatternEditor.paint(p, listOf(0), Pattern.EMPTY, 3L)
        assertEquals(-1, p.pattern.cells[0])
        assertTrue(!ProgressTracker(p).isDone(0))
        assertTrue(ProgressTracker(p).isDone(5))
    }

    @Test fun removeARepeatedRowAndAColumn() {
        val r = PatternEditor.removeRows(project(), 1, 1, 2L)
        assertEquals(4, r.pattern.width)
        assertEquals(2, r.pattern.height)
        assertEquals(listOf(0, 0, 1, 2, 0, 1, 2, -1), r.pattern.cells.toList())
        val t = ProgressTracker(r)
        // Cell 0 stays done; cell 10 (x 2, y 2) is now cell 6.
        assertTrue(t.isDone(0) && t.isDone(6))
        assertEquals(2, t.doneStitches)
        // The line on row 2's top edge moves up to row 1; the line inside the removed row goes.
        assertEquals(1, r.pattern.backstitches.size)
        assertEquals(1f, r.pattern.backstitches[0].y1)
        assertTrue(t.isBackstitchDone(0))
        assertEquals(2f, r.pattern.knots.single().y)
        assertTrue(t.isKnotDone(0))
        assertEquals(1, r.pattern.partials.single().y)
        assertEquals(1, r.chartNotes.single().y)

        val c = PatternEditor.removeColumns(project(), 0, 0, 2L)
        assertEquals(3, c.pattern.width)
        assertEquals(listOf(0, 1, 2, 1, 2, 2, 1, 2, -1), c.pattern.cells.toList())
        assertEquals(1, c.chartNotes.single().x)
    }

    @Test fun insertAnEmptyRowAndColumn() {
        val r = PatternEditor.insertRow(project(), 1, 2L)
        assertEquals(4, r.pattern.height)
        assertEquals(listOf(-1, -1, -1, -1), r.pattern.cells.toList().subList(4, 8))
        assertTrue(ProgressTracker(r).isDone(9)) // old cell 5 (x 1, y 1) is now at y 2
        val c = PatternEditor.insertColumn(project(), 4, 2L)
        assertEquals(5, c.pattern.width)
        assertEquals(-1, c.pattern.cells[4])
    }
}

class MirrorAndFabricTest {
    @Test fun mirrorKeepsProgressAndTurnsPartStitches() {
        val pal = listOf(PaletteEntry(ThreadColor("DMC", "310", "Black", 0), "X"))
        val p = Pattern("M", 3, 2, pal, intArrayOf(0, -1, -1, 0, 0, -1),
            partials = listOf(PartialStitch(2, 0, PartialKind.QUARTER_TOP_LEFT, 0), PartialStitch(1, 1, PartialKind.HALF_FORWARD, 0)),
            backstitches = listOf(Backstitch(0f, 0f, 1f, 1f, 0)), knots = listOf(Knot(0.5f, 2f, 0)))
        val t = ProgressTracker(p)
        t.mark(intArrayOf(0), true)
        val proj = t.writeTo(PatternImporter.newProject(p, 0L), 1L)
        val m = PatternEditor.mirror(proj, leftRight = true, now = 2L)
        assertEquals(listOf(-1, -1, 0, -1, 0, 0), m.pattern.cells.toList())
        assertTrue(ProgressTracker(m).isDone(2))
        assertEquals(PartialKind.QUARTER_TOP_RIGHT, m.pattern.partials[0].kind)
        assertEquals(0, m.pattern.partials[0].x)
        assertEquals(PartialKind.HALF_BACK, m.pattern.partials[1].kind)
        assertEquals(3f, m.pattern.backstitches[0].x1)
        assertEquals(2.5f, m.pattern.knots[0].x)
        // Twice gives the pattern back.
        val back = PatternEditor.mirror(m, leftRight = true, now = 3L)
        assertEquals(p.cells.toList(), back.pattern.cells.toList())
        val up = PatternEditor.mirror(proj, leftRight = false, now = 2L)
        assertEquals(listOf(0, 0, -1, 0, -1, -1), up.pattern.cells.toList())
        assertEquals(PartialKind.QUARTER_BOTTOM_LEFT, up.pattern.partials[0].kind)
    }

    @Test fun fabricSize() {
        val s = io.github.nitrean.stitchyaid.core.threads.FabricCalculator.size(140, 70, 14, false, 5.0)
        assertEquals(25.5, s.designCmW) // 10 inches = 25.4 cm, rounded up
        assertEquals(13.0, s.designCmH)
        assertEquals(35.5, s.fabricCmW)
        val e = io.github.nitrean.stitchyaid.core.threads.FabricCalculator.size(140, 70, 28, true, 5.0)
        assertEquals(s, e)
    }
}
