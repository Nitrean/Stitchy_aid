package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.io.FileKind
import io.github.nitrean.stitchyaid.core.io.FormatDetector
import io.github.nitrean.stitchyaid.core.io.ImportResult
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.threads.ThreadUsage
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NewFeaturesTest {
    @Test fun labRoundTrip() {
        for (rgb in listOf(0x000000, 0xFFFFFF, 0x336699, 0xC72B3B, 0x10E080)) {
            val l = ColorMath.toLab(rgb)
            val back = ColorMath.labToRgb(l.l, l.a, l.b)
            assertTrue(abs(ColorMath.red(back) - ColorMath.red(rgb)) <= 1 && abs(ColorMath.blue(back) - ColorMath.blue(rgb)) <= 1, "%06X".format(rgb))
        }
    }

    @Test fun csvGrid() {
        val csv = "310,310,-\n321,,310\nB5200,blanc,ecru\n".toByteArray()
        assertEquals(FileKind.CSV_GRID, FormatDetector.detect(csv, "chart.csv"))
        assertEquals(FileKind.CSV_GRID, FormatDetector.detect(csv, null))
        val r = PatternImporter.import(csv, "chart.csv")
        assertIs<ImportResult.Success>(r)
        val p = r.project.pattern
        assertEquals(3, p.width); assertEquals(3, p.height)
        assertEquals(7, p.totalStitches)
        assertEquals(Pattern.EMPTY, p.colorAt(2, 0))
    }

    @Test fun threadLibraryAddsUpProjects() {
        val csv = "310,310,321\n321,321,321\n".toByteArray()
        val a = (PatternImporter.import(csv, "a.csv") as ImportResult.Success).project
        val b = (PatternImporter.import("310\n310\n".toByteArray(), "b.csv") as ImportResult.Success).project
        val needsA = ThreadUsage.forProject(a)
        assertEquals(listOf("310", "321"), needsA.map { it.thread.code })
        assertEquals(1, needsA.first().skeins)

        // Finish all of 310 in project A: nothing left of it there.
        val t = ProgressTracker(a)
        t.mark(intArrayOf(0, 1), true)
        val aDone = t.writeTo(a, 1)
        assertEquals(0, ThreadUsage.forProject(aDone).first { it.thread.code == "310" }.skeinsLeft)

        val lib = ThreadUsage.library(listOf(aDone, b), mapOf("DMC|321" to 3, "DMC|3865" to 1))
        val black = lib.first { it.thread.code == "310" }
        assertEquals(2, black.projects.size)
        assertEquals(1, black.missing) // only project B still needs it
        assertEquals(0, lib.first { it.thread.code == "321" }.missing) // owns 3
        assertTrue(lib.any { it.thread.code == "3865" }, "owned threads show even when unused")
    }

    @Test fun markWholeArea() {
        val csv = "310,310,321\n310,321,321\n".toByteArray()
        val p = (PatternImporter.import(csv, "a.csv") as ImportResult.Success).project
        val t = ProgressTracker(p)
        assertEquals(setOf(0, 1, 3), t.sameColorArea(0).toSet())
        assertEquals(setOf(2, 4, 5), t.sameColorArea(5).toSet())
    }
}

class DemoPatternsTest {
    @Test fun allDemosBuild() {
        for (d in io.github.nitrean.stitchyaid.core.demo.DemoPatterns.ALL) {
            val p = d.pattern
            assertTrue(p.totalStitches > 20, d.id)
            assertTrue(p.palette.all { it.thread.brand == "DMC" }, d.id)
            assertTrue(p.stitchCounts().all { it > 0 }, "${d.id}: every colour is used")
        }
    }
}
