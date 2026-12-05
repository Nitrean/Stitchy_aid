package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.image.BackgroundMode
import io.github.nitrean.stitchyaid.core.image.NormRect
import io.github.nitrean.stitchyaid.core.image.PatternGenerator
import io.github.nitrean.stitchyaid.core.image.PictureSettings
import io.github.nitrean.stitchyaid.core.image.PictureStyle
import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.image.SubjectMask
import io.github.nitrean.stitchyaid.core.io.FileKind
import io.github.nitrean.stitchyaid.core.io.FormatDetector
import io.github.nitrean.stitchyaid.core.io.ImportResult
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.threads.ThreadUsage
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NewFeaturesTest {
    /** A red disc on a noisy sky-blue background with a green stripe. */
    private fun photo(w: Int = 240, h: Int = 180): RgbImage {
        val rnd = java.util.Random(1)
        val px = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            val noise = rnd.nextInt(30) - 15
            val inDisc = hypot((x - w / 2).toDouble(), (y - h / 2).toDouble()) < h / 4.0
            val rgb = when {
                inDisc -> ColorMath.rgb(200 + noise, 30 + noise, 40 + noise)
                y > h * 0.85 -> ColorMath.rgb(40 + noise, 150 + noise, 60 + noise)
                else -> ColorMath.rgb(120 + noise, 180 + noise, 230 + noise)
            }
            (0xFF shl 24) or rgb
        }
        return RgbImage(w, h, px)
    }

    @Test fun pictureBecomesAPattern() {
        val g = PatternGenerator.generate(photo(), PictureSettings(widthStitches = 60, maxColors = 8), "Disc")
        val p = g.pattern
        assertEquals(60, p.width)
        assertEquals(45, p.height)
        assertTrue(p.palette.size in 2..8, "palette ${p.palette.size}")
        assertTrue(p.palette.all { it.thread.brand == "DMC" })
        assertEquals(p.width * p.height, p.totalStitches)
        // The centre is red-ish, the corner blue-ish.
        val centre = p.palette[p.colorAt(30, 22)].thread.rgb
        val corner = p.palette[p.colorAt(2, 2)].thread.rgb
        assertTrue(ColorMath.red(centre) > ColorMath.blue(centre))
        assertTrue(ColorMath.blue(corner) > ColorMath.red(corner))
    }

    @Test fun fewerColoursWhenAsked() {
        val few = PatternGenerator.generate(photo(), PictureSettings(widthStitches = 50, maxColors = 3)).pattern
        assertTrue(few.palette.size <= 3)
        val precise = PatternGenerator.generate(photo(), PictureSettings(widthStitches = 50, maxColors = 30, colorPrecision = 1f)).pattern
        val loose = PatternGenerator.generate(photo(), PictureSettings(widthStitches = 50, maxColors = 30, colorPrecision = 0f)).pattern
        assertTrue(loose.palette.size <= precise.palette.size)
    }

    @Test fun everyStyleRuns() {
        for (style in PictureStyle.entries) {
            val p = PatternGenerator.generate(photo(120, 90), PictureSettings(widthStitches = 30, style = style, outline = true)).pattern
            assertTrue(p.palette.isNotEmpty(), style.name)
        }
    }

    @Test fun subjectMaskFindsTheDisc() {
        val img = photo().toFloat()
        val mask = SubjectMask.compute(img, NormRect(0.25f, 0.15f, 0.75f, 0.85f))
        val w = img.width
        assertTrue(mask[90 * w + 120] > 0.9f, "centre is subject")
        assertTrue(mask[5 * w + 5] < 0.1f, "corner is background")
        assertTrue(mask[90 * w + 70] < 0.5f, "inside the box but outside the disc is background")
    }

    @Test fun removedBackgroundIsLeftUnstitched() {
        val p = PatternGenerator.generate(
            photo(), PictureSettings(widthStitches = 40, subject = NormRect(0.25f, 0.15f, 0.75f, 0.85f), background = BackgroundMode.REMOVE),
        ).pattern
        assertEquals(Pattern.EMPTY, p.colorAt(1, 1))
        assertTrue(p.colorAt(20, 15) >= 0)
        assertTrue(p.totalStitches < p.width * p.height / 2)
    }

    @Test fun specksAreCleanedUp() {
        val cells = IntArray(25) { 0 }
        cells[12] = 1 // one lonely stitch in the middle
        PatternGenerator.removeSpecks(cells, 5, 5, 2)
        assertTrue(cells.all { it == 0 })
    }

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
