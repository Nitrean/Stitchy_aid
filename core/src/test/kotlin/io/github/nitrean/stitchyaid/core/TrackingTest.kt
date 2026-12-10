package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.io.Backup
import io.github.nitrean.stitchyaid.core.io.FileKind
import io.github.nitrean.stitchyaid.core.io.FormatDetector
import io.github.nitrean.stitchyaid.core.io.ImportResult
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.io.ProjectCodec
import io.github.nitrean.stitchyaid.core.model.ChartNote
import io.github.nitrean.stitchyaid.core.model.DayProgress
import io.github.nitrean.stitchyaid.core.model.Knot
import io.github.nitrean.stitchyaid.core.model.KnotKind
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.ProgressPhoto
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.progress.StitchFilter
import io.github.nitrean.stitchyaid.core.progress.StitchHits
import io.github.nitrean.stitchyaid.core.progress.StitchKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackingTest {
    private fun knotted(): Pattern {
        val pal = listOf(PaletteEntry(ThreadColor("DMC", "310", "Black", 0), "X"), PaletteEntry(ThreadColor("DMC", "321", "Red", 0xC72B3B), "O"))
        return Pattern("K", 4, 4, pal, IntArray(16) { if (it % 2 == 0) 0 else -1 },
            knots = listOf(Knot(1f, 1f, 1), Knot(2.5f, 2.5f, 1, KnotKind.BEAD)))
    }

    @Test fun knotsCanBeTickedOffAndUndone() {
        val p = knotted()
        val hit = StitchHits.at(p, 1.1f, 0.95f)
        assertNotNull(hit)
        assertEquals(StitchKind.KNOT, hit.kind)
        assertEquals(0, hit.index)
        // Far from a knot, the full stitch underneath is picked.
        assertEquals(StitchKind.FULL, StitchHits.at(p, 0.3f, 0.3f)!!.kind)
        // With knots hidden, the knot can't be hit.
        assertTrue(StitchHits.at(p, 1.1f, 0.95f, types = StitchFilter.EVERY - StitchFilter.KNOT)?.kind != StitchKind.KNOT)
        val t = ProgressTracker(p)
        assertTrue(t.toggle(hit))
        assertTrue(t.isKnotDone(0))
        assertEquals(1, t.doneKnotCount)
        assertTrue(t.undo())
        assertEquals(0, t.doneKnotCount)
        // A swipe over the bead's square ticks it.
        val hits = StitchHits.inCells(p, listOf(p.index(2, 2)), setOf(StitchFilter.KNOT))
        assertEquals(listOf(1), hits.map { it.index })
        assertTrue(t.markHits(hits, true))
        val saved = t.writeTo(PatternImporter.newProject(p, 0L), 1L)
        assertTrue(ProgressTracker(ProjectCodec.decode(ProjectCodec.encode(saved))).isKnotDone(1))
    }

    @Test fun historyKeepsTimeAndEstimatesTheFinish() {
        var h = emptyList<DayProgress>()
        h = History.record(h, 100, 0, addMinutes = 30) // timed, nothing marked yet
        h = History.record(h, 100, 100, addMinutes = 30)
        h = History.record(h, 101, 200, addMinutes = 60)
        assertEquals(120, History.totalMinutes(h))
        assertEquals(60, History.minutesOn(h, 101))
        assertEquals(100, History.stitchesPerHour(h))
        // 200 stitches over 2 days = 100 a day; 1,000 left is 10 more days.
        assertEquals(111L, History.estimatedFinish(h, 101, 1000))
        assertNull(History.estimatedFinish(h, 101, 0))
        // Old days are never dropped.
        var long = emptyList<DayProgress>()
        for (d in 0 until 1000) long = History.record(long, d.toLong(), d + 1)
        assertEquals(1000, long.size)
        val month = History.month(h, 100)
        assertEquals(100, month[(100 - java.time.LocalDate.ofEpochDay(100).withDayOfMonth(1).toEpochDay()).toInt()])
    }

    @Test fun backupRoundTripAndMerge() {
        val p = knotted()
        val a = PatternImporter.newProject(p, 10L).copy(
            chartNotes = listOf(ChartNote(1, 2, "Change to 1 strand")),
            photos = listOf(ProgressPhoto("one.jpg", 5L)),
        )
        val b = PatternImporter.newProject(p, 20L)
        val bytes = Backup.write(listOf(a, b), mapOf("${a.id}/one.jpg" to byteArrayOf(1, 2, 3)), 99L)
        assertEquals(FileKind.BACKUP, FormatDetector.detect(bytes, "x.zip"))
        val r = PatternImporter.import(bytes, "Needlework.needlework")
        assertIs<ImportResult.Restore>(r)
        assertEquals(2, r.backup.projects.size)
        assertEquals(listOf(1, 2, 3), r.backup.photos["${a.id}/one.jpg"]!!.map { it.toInt() })
        assertEquals("Change to 1 strand", r.backup.projects.first { it.id == a.id }.chartNotes.single().text)

        // Newer progress wins; older never overwrites.
        val newerA = a.copy(updatedAt = 50L, doneCells = longArrayOf(1L))
        val m = Backup.merge(listOf(newerA), r.backup.projects)
        assertEquals(1, m.added)
        assertEquals(0, m.updated)
        assertEquals(50L, m.projects.first { it.id == a.id }.updatedAt)
        val m2 = Backup.merge(listOf(a.copy(updatedAt = 1L)), listOf(newerA))
        assertEquals(1, m2.updated)
        assertEquals(1, m2.projects.single().photos.size)
    }

    @Test fun savedProjectKeepsItsIdSoItUpdates() {
        val proj = PatternImporter.newProject(knotted(), 10L)
        val r = PatternImporter.import(ProjectCodec.encode(proj).toByteArray(), "k.stitchy")
        assertIs<ImportResult.Restore>(r)
        assertEquals(proj.id, r.backup.projects.single().id)
    }
}
