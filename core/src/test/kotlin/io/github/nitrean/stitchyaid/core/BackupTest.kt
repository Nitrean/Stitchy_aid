package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.edit.PatternEditor
import io.github.nitrean.stitchyaid.core.image.ColourEdit
import io.github.nitrean.stitchyaid.core.image.EditKind
import io.github.nitrean.stitchyaid.core.image.LevelChannel
import io.github.nitrean.stitchyaid.core.image.LevelSet
import io.github.nitrean.stitchyaid.core.image.NormRect
import io.github.nitrean.stitchyaid.core.image.PictureSettings
import io.github.nitrean.stitchyaid.core.io.AutoBackup
import io.github.nitrean.stitchyaid.core.io.Backup
import io.github.nitrean.stitchyaid.core.io.BackupMerge
import io.github.nitrean.stitchyaid.core.io.DeviceState
import io.github.nitrean.stitchyaid.core.io.Draft
import io.github.nitrean.stitchyaid.core.io.PatternReadException
import io.github.nitrean.stitchyaid.core.io.PictureDraft
import io.github.nitrean.stitchyaid.core.io.ProjectCodec
import io.github.nitrean.stitchyaid.core.io.ScanDraft
import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.ChartNote
import io.github.nitrean.stitchyaid.core.model.DayProgress
import io.github.nitrean.stitchyaid.core.model.Knot
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.PartialStitch
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.ProgressPhoto
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.model.ViewState
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.scan.Quad
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Rule S3: backups, opened on any device in any order, never take work away. */
class BackupTest {
    private val red = PaletteEntry(ThreadColor("DMC", "321", "Red", 0xC72B3B), "A")
    private val blue = PaletteEntry(ThreadColor("DMC", "798", "Blue", 0x466A8E), "B")

    /** 10 × 10: the left four columns red, the rest blue, with a part stitch, a line and a knot. */
    private val project = Project(
        id = "p", createdAt = 1, updatedAt = 10,
        pattern = Pattern(
            "Test", 10, 10, listOf(red, blue), IntArray(100) { if (it % 10 < 4) 0 else 1 },
            partials = listOf(PartialStitch(0, 0, PartialKind.HALF_BACK, 0), PartialStitch(3, 3, PartialKind.HALF_BACK, 0)),
            backstitches = listOf(Backstitch(0f, 0f, 1f, 0f, 0)), knots = listOf(Knot(1f, 1f, 1)),
        ),
    )

    private fun Project.stitched(vararg cells: Int, at: Long) = ProgressTracker(this).also { it.mark(cells, true) }.writeTo(this, at)
    private fun doneIn(p: Project) = p.pattern.cells.indices.filter { ProgressTracker(p).isDone(it) }
    private fun merge(ours: Project, theirs: Project) = BackupMerge.merge(listOf(ours), listOf(theirs))
    private fun write(vararg p: Project, device: DeviceState? = null, photo: (String, String) -> ByteArray? = { _, _ -> null }) =
        ByteArrayOutputStream().also { Backup.write(it, p.toList(), 5, device, photo) }.toByteArray()

    @Test fun aCopyThatWasOnlyLookedAtTakesNothingAway() {
        val here = project.stitched(1, 2, 3, at = 20)
        val lookedAt = project.copy(updatedAt = 99, view = ViewState(5f, 5f, 40f))
        val m = merge(here, lookedAt)
        assertEquals(listOf(1, 2, 3), doneIn(m.projects.single()))
        assertEquals(1, m.updated)
        assertTrue(m.projects.single().updatedAt > 99)
        assertEquals(m.projects, m.changed)
    }

    @Test fun stitchesOfBothCopiesArePutTogether() {
        val a = project.stitched(1, 2, at = 20).copy(donePartials = longArrayOf(1), history = listOf(DayProgress(5, 1, 30), DayProgress(6, 2, 10)))
        val b = project.stitched(2, 50, 51, at = 30).copy(donePartials = longArrayOf(2), doneBackstitches = longArrayOf(1), doneKnots = longArrayOf(1), history = listOf(DayProgress(6, 3, 20)))
        for ((x, y) in listOf(a to b, b to a)) {
            val p = merge(x, y).projects.single()
            assertEquals(listOf(1, 2, 50, 51), doneIn(p))
            assertEquals(3L, p.donePartials.single())
            assertEquals(1L, p.doneBackstitches.single())
            assertEquals(1L, p.doneKnots.single())
            assertEquals(listOf(DayProgress(5, 1, 30), DayProgress(6, 4, 20)), p.history)
        }
    }

    @Test fun notesAndPhotosOfAnOlderCopyAreKept() {
        val here = project.copy(updatedAt = 50, chartNotes = listOf(ChartNote(1, 1, "here")), photos = listOf(ProgressPhoto("b.jpg", 9)))
        val older = project.copy(updatedAt = 20, chartNotes = listOf(ChartNote(2, 2, "there")), photos = listOf(ProgressPhoto("a.jpg", 3)))
        val p = merge(here, older).projects.single()
        assertEquals(listOf("here", "there"), p.chartNotes.map { it.text })
        assertEquals(listOf("a.jpg", "b.jpg"), p.photos.map { it.file })
    }

    @Test fun openingTheSameBackupAgainChangesNothing() {
        val backup = project.stitched(4, 5, at = 90).copy(photos = listOf(ProgressPhoto("a.jpg", 3)))
        val once = merge(project.stitched(1, at = 20), backup).projects
        val twice = BackupMerge.merge(once, listOf(backup))
        assertEquals(1, twice.unchanged)
        assertTrue(twice.changed.isEmpty())
        // Read back from a file, so nothing is the same object.
        val own = ProjectCodec.decode(ProjectCodec.encode(once.single()))
        assertEquals(1, BackupMerge.merge(once, listOf(own)).unchanged)
    }

    @Test fun aFixedPatternIsKeptWithTheStitchesOfTheOtherCopy() {
        val recoloured = PatternEditor.recolour(project, 0, ThreadColor("DMC", "666", "Bright red", 0xE31D42), 30)
        val stitched = project.stitched(1, 2, at = 80)
        for (m in listOf(merge(recoloured, stitched), merge(stitched, recoloured))) {
            val p = m.projects.single()
            assertEquals("666", p.pattern.palette[0].thread.code)
            assertEquals(listOf(1, 2), doneIn(p))
        }
        // A square that was cleared can't be done.
        val cleared = PatternEditor.paint(project, listOf(1), Pattern.EMPTY, 90)
        assertEquals(listOf(2), doneIn(merge(stitched, cleared).projects.single()))
    }

    @Test fun whenSquaresHaveMovedBothCopiesStay() {
        val stitched = project.stitched(1, 2, at = 80)
        val changes = listOf(PatternEditor.removeRows(stitched, 0, 0, 90).stitched(33, at = 91), PatternEditor.mirror(stitched, true, 90))
        for (moved in changes) {
            val m = merge(moved, stitched)
            assertEquals(2, m.projects.size)
            assertEquals(doneIn(moved), doneIn(m.projects[0]))
            assertEquals(listOf(1, 2), doneIn(m.projects[1]))
            assertEquals(m.projects[1].id, m.copies["p"])
            // Not one more copy each time.
            assertEquals(2, BackupMerge.merge(m.projects, listOf(stitched)).projects.size)
        }
        // Mirrored by a version that didn't write that down.
        assertEquals(2, merge(PatternEditor.mirror(stitched, true, 90).copy(layoutAt = 0), stitched).projects.size)
        // Nothing stitched in the copy: nothing to keep.
        assertEquals(1, merge(PatternEditor.mirror(stitched, true, 90), project).projects.size)
    }

    @Test fun finishedOnlyWhenEverythingIs() {
        val a = project.stitched(*(0 until 50).toList().toIntArray(), at = 20).copy(donePartials = longArrayOf(3), doneBackstitches = longArrayOf(1), doneKnots = longArrayOf(1))
        assertNull(merge(a, project.stitched(60, at = 30)).projects.single().finishedAt)
        assertEquals(30, merge(a, project.stitched(*(50 until 100).toList().toIntArray(), at = 30)).projects.single().finishedAt)
    }

    @Test fun aBackupLargerThanTheOldLimitOpensAgain() {
        val photos = (1..70).map { ProgressPhoto("$it.jpg", it.toLong()) }
        val noise = ByteArray(1024 * 1024).also { java.util.Random(1).nextBytes(it) }
        val bytes = write(project.copy(photos = photos)) { _, _ -> noise }
        assertTrue(bytes.size > 60 * 1024 * 1024)
        Backup.check(1) { ByteArrayInputStream(bytes) }
        var n = 0
        Backup.read(bytes).forEachPhoto { _, _, b -> n++; assertEquals(noise.size, b.size) }
        assertEquals(70, n)
    }

    @Test fun aCutOffBackupIsNoticed() {
        val bytes = write(project.copy(photos = listOf(ProgressPhoto("a.jpg", 1)))) { _, _ -> ByteArray(5000) { (it * 31 % 251).toByte() } }
        for (size in listOf(bytes.size / 2, 60)) assertFailsWith<PatternReadException> { Backup.check(1) { ByteArrayInputStream(bytes.copyOf(size)) } }
        assertFailsWith<PatternReadException> { Backup.check(2) { ByteArrayInputStream(bytes) } }
    }

    @Test fun theSewingBoxAndSettingsAreInIt() {
        val device = DeviceState(setOf("DMC 1"), mapOf("DMC 321" to 2, "DMC 798" to 1), mapOf("theme" to "s:DARK"))
        val back = assertNotNull(Backup.read(write(project, device = device)).device)
        assertEquals(device, back)
        // What is in the box here is newer than what a backup says.
        assertEquals(mapOf("DMC 321" to 5, "DMC 798" to 1), DeviceState(owned = mapOf("DMC 321" to 5)).withBoxOf(back).owned)
        assertNull(Backup.read(write(project)).device)
    }

    // ---- Automatic backup ----------------------------------------------------

    private val hour = 3_600_000L
    private val dayOf = { t: Long -> t / (24 * hour) }

    @Test fun oneBackupADayMadeAgainAfterFourHours() {
        assertTrue(AutoBackup.due(0, 5 * hour, dayOf))
        assertFalse(AutoBackup.due(5 * hour, 6 * hour, dayOf))
        assertTrue(AutoBackup.due(5 * hour, 9 * hour, dayOf))
        assertTrue(AutoBackup.due(23 * hour, 25 * hour, dayOf))
    }

    @Test fun oldAutomaticBackupsGoAndOthersStay() {
        fun saved(day: Int, mb: Long = 1, name: String = AutoBackup.fileName(LocalDate.ofEpochDay(day.toLong())), at: Long = day * 24 * hour) = AutoBackup.Saved(day, name, at, mb * 1024 * 1024)
        assertEquals(listOf(3, 2, 1), AutoBackup.outdated((1..10).map { saved(it) }, dayOf).map { it.ref })
        // Large ones: fewer, but always two.
        assertEquals(listOf(2, 1), AutoBackup.outdated((1..4).map { saved(it, mb = 400) }, dayOf).map { it.ref })
        // The earlier one of the same day.
        val early = saved(5); val late = saved(5, at = 5 * 24 * hour + 9 * hour)
        assertEquals(listOf(early), AutoBackup.outdated(listOf(early, late), dayOf))
        // Never a file the person saved.
        assertTrue(AutoBackup.outdated((1..20).map { saved(it, name = "Needlework 2026-01-01.needlework") }, dayOf).isEmpty())
    }

    // ---- Unfinished work ------------------------------------------------------

    @Test fun unfinishedWorkComesBackAsItWas() {
        val picture = Draft("a", 5, picture = PictureDraft("Rose", "photo", PictureSettings(crop = NormRect(0.1f, 0f, 1f, 1f), levels = mapOf(LevelChannel.RED to LevelSet(0.1f)), edits = listOf(ColourEdit(EditKind.SWAP, "321", "666"))), setOf("666"), 2))
        assertEquals(picture, Draft.decode(Draft.encode(picture)))
        val scan = Draft("b", 6, scan = ScanDraft("Page", listOf(ScanDraft.Shot("one", Quad.inset(0.1f))), page = 3))
        assertEquals(scan, Draft.decode(Draft.encode(scan)))
        assertNull(Draft.decode("{\"id\":\"a\""))
        assertNull(Draft.decode("{\"id\":\"a\",\"savedAt\":1}"))
    }
}
