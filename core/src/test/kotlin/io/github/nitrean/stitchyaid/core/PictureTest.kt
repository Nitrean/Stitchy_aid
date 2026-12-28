package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.image.BackgroundMode
import io.github.nitrean.stitchyaid.core.image.BrushKind
import io.github.nitrean.stitchyaid.core.image.BrushStroke
import io.github.nitrean.stitchyaid.core.image.ColourEdit
import io.github.nitrean.stitchyaid.core.image.ColourEdits
import io.github.nitrean.stitchyaid.core.image.ColourRange
import io.github.nitrean.stitchyaid.core.image.CropShape
import io.github.nitrean.stitchyaid.core.image.DotStitch
import io.github.nitrean.stitchyaid.core.image.EditKind
import io.github.nitrean.stitchyaid.core.image.HueShift
import io.github.nitrean.stitchyaid.core.image.LevelChannel
import io.github.nitrean.stitchyaid.core.image.LevelSet
import io.github.nitrean.stitchyaid.core.image.NormRect
import io.github.nitrean.stitchyaid.core.image.PatternGenerator
import io.github.nitrean.stitchyaid.core.image.PictureSettings
import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.model.KnotKind
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import io.github.nitrean.stitchyaid.core.threads.ThreadFamily
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Turning a picture into a pattern. */
class PictureTest {
    /** Every filter off, so a test sees only what it turns on. */
    private val plain = PictureSettings(
        widthStitches = 40, speckles = 0f, smoothAreas = 0f, edgeStrength = 0f, tidy = 0f, fewestStitches = 1, mergeSimilar = 0f,
    )

    private fun image(w: Int, h: Int, colour: (Int, Int) -> Int) = RgbImage(w, h, IntArray(w * h) { 0xFF000000.toInt() or colour(it % w, it / w) })

    /** A ball shaded from light to dark on a pale blue ground. */
    private val ball = image(160, 160) { x, y ->
        if (hypot(x - 80f, y - 80f) < 50) { val k = (x + y - 80) / 160f; ColorMath.rgb((250 - 170 * k).toInt(), (90 - 70 * k).toInt(), (80 - 60 * k).toInt()) } else 0xBFD8EA
    }

    private val rainbow = image(200, 100) { x, y -> java.awt.Color.HSBtoRGB(x / 200f, 0.9f, 1f - y / 130f) and 0xFFFFFF }

    @Test fun neverMoreColoursThanAsked() {
        for (n in listOf(2, 5, 12, 30, 60)) {
            val p = PatternGenerator.generate(rainbow, plain.copy(maxColors = n))
            assertTrue(p.palette.size <= n, "asked for $n, got ${p.palette.size}")
            assertTrue(p.palette.size >= n * 3 / 4, "asked for $n, got only ${p.palette.size}")
            assertTrue(p.palette.all { ThreadCatalog.DMC.find(it.thread.code) == it.thread }, "every colour is a real DMC thread")
            assertEquals(p.palette.size, p.palette.map { it.symbol }.distinct().size)
        }
    }

    @Test fun coloursMatchThePicture() {
        val red = ThreadCatalog.DMC.find("321")!!; val green = ThreadCatalog.DMC.find("699")!!
        val p = PatternGenerator.generate(image(80, 80) { x, _ -> if (x < 40) red.rgb else green.rgb }, plain)
        assertEquals(setOf("321", "699"), p.palette.map { it.thread.code }.toSet())
        assertEquals("321", p.palette[p.colorAt(0, 0)].thread.code)
        assertEquals("699", p.palette[p.colorAt(39, 39)].thread.code)
    }

    @Test fun onlyThreadsFromTheBox() {
        val box = setOf("310", "321", "white", "798").mapNotNull { ThreadCatalog.DMC.find(it)?.code }.toSet()
        val p = PatternGenerator.generate(rainbow, plain.copy(maxColors = 20), onlyThreads = box)
        assertTrue(p.palette.isNotEmpty() && p.palette.all { it.thread.code in box })
    }

    @Test fun turningAndMirroring() {
        val corner = image(40, 20) { x, y -> if (x < 10 && y < 10) 0xC72B3B else 0xFFFFFF }
        fun redCorner(s: PictureSettings): String {
            val p = PatternGenerator.oriented(corner, s)
            fun red(x: Int, y: Int) = p.pixels[y * p.width + x] and 0xFFFFFF == 0xC72B3B
            return "${p.width}x${p.height} " + when {
                red(0, 0) -> "top left"; red(p.width - 1, 0) -> "top right"; red(0, p.height - 1) -> "bottom left"; else -> "bottom right"
            }
        }
        val s = PictureSettings()
        assertEquals("20x40 top right", redCorner(s.turned()))
        assertEquals("40x20 bottom right", redCorner(s.turned().turned()))
        assertEquals("20x40 bottom left", redCorner(s.turned().turned().turned()))
        assertEquals("40x20 top left", redCorner(s.turned().turned().turned().turned()))
        assertEquals("40x20 top right", redCorner(s.flipped()))
        assertEquals("20x40 bottom right", redCorner(s.flipped().turned()), "a turn is to the right on a mirrored picture too")
        assertEquals("20x40 top left", redCorner(s.turned().flipped()))
        // The crop box stays on the same part of the picture.
        val box = s.copy(crop = NormRect(0f, 0f, 0.25f, 0.5f)).turned()
        assertEquals(NormRect(0.5f, 0f, 1f, 0.25f), box.crop)
        assertEquals(40 * 2, box.copy(crop = null, widthStitches = 40).heightFor(40, 20))
    }

    @Test fun cropAndOval() {
        val p = PatternGenerator.generate(ball, plain.copy(crop = NormRect(0f, 0f, 1f, 0.5f)))
        assertEquals(40 to 20, p.width to p.height)
        val oval = PatternGenerator.generate(ball, plain.copy(shape = CropShape.OVAL))
        assertEquals(Pattern.EMPTY, oval.colorAt(0, 0))
        assertTrue(oval.colorAt(20, 0) >= 0 && oval.colorAt(20, 20) >= 0)
    }

    @Test fun levels() {
        assertTrue(LevelSet().isPlain)
        assertEquals(0f, LevelSet(dark = 0.2f).apply(0.2f))
        assertEquals(1f, LevelSet(light = 0.8f).apply(0.8f))
        assertTrue(LevelSet(middle = 0.5f).apply(0.5f) > 0.5f && LevelSet(middle = -0.5f).apply(0.5f) < 0.5f)
        val dull = image(80, 80) { x, _ -> (90 + x / 2).let { ColorMath.rgb(it, it, it) } }
        val auto = PictureSettings.autoLevels(PatternGenerator.prepare(dull, plain).histogram)
        assertTrue(auto.dark in 0.3f..0.4f && auto.light in 0.45f..0.55f, "$auto")
        val fixed = PatternGenerator.prepare(dull, plain.copy(levels = mapOf(LevelChannel.ALL to auto))).filtered
        assertTrue(ColorMath.red(fixed.pixels.first()) < 20 && ColorMath.red(fixed.pixels[79]) > 235)
        val noRed = PatternGenerator.prepare(dull, plain.copy(levels = mapOf(LevelChannel.RED to LevelSet(dark = 0.9f)))).filtered.pixels.first()
        assertTrue(ColorMath.red(noRed) == 0 && ColorMath.green(noRed) > 80)
    }

    @Test fun strayStitchesAndRareThreadsGo() {
        val random = Random(3)
        val noisy = image(40, 40) { _, _ -> if (random.nextInt(25) == 0) 0x000000 else 0xF0E0B0 }
        assertTrue(PatternGenerator.generate(noisy, plain).palette.size > 1)
        assertEquals(1, PatternGenerator.generate(noisy, plain.copy(tidy = 1f)).palette.size)
        assertEquals(1, PatternGenerator.generate(noisy, plain.copy(fewestStitches = 200)).palette.size)
        assertEquals(1, PatternGenerator.generate(image(160, 160) { x, y -> if (x % 13 == 4 && y % 11 == 5) 0 else 0xF0E0B0 }, plain.copy(speckles = 0.4f)).palette.size)
    }

    @Test fun blurSoftensEdges() {
        val edge = image(160, 40) { x, _ -> if (x < 80) 0 else 0xFFFFFF }
        fun greys(blur: Float) = PatternGenerator.prepare(edge, plain.copy(blur = blur)).filtered.pixels.take(160).count { ColorMath.red(it) in 20..235 }
        assertEquals(0, greys(0f))
        assertTrue(greys(0.2f) in 1 until greys(1f))
    }

    @Test fun swappingOneThreadLeavesTheOthers() {
        val before = PatternGenerator.generate(ball, plain.copy(maxColors = 8))
        val from = before.palette[before.colorAt(20, 20)].thread
        val after = PatternGenerator.generate(ball, plain.copy(maxColors = 8, edits = listOf(ColourEdit(EditKind.SWAP, from.code, "798"))))
        assertEquals("798", after.palette[after.colorAt(20, 20)].thread.code)
        assertEquals(before.palette.map { it.thread.code }.toSet() - from.code, after.palette.map { it.thread.code }.toSet() - "798")
    }

    @Test fun swappingWithShadingKeepsTheShading() {
        val s = plain.copy(maxColors = 8)
        val before = PatternGenerator.generate(ball, s)
        val palette = before.palette.map { it.thread }
        val at = before.colorAt(20, 20)
        val shades = ColourEdits.shadesOf(palette, at)
        assertTrue(shades.size >= 3, "the ball has several reds: ${palette.map { it.label }}")
        val after = PatternGenerator.generate(ball, s.copy(edits = listOf(ColourEdit(EditKind.SWAP, palette[at].code, "798", shades = true))))
        assertEquals(before.palette.size, after.palette.size, "no shade is lost")
        // Every stitch that was red is blue now, and light parts are still lighter than dark parts.
        fun l(p: Pattern, x: Int, y: Int) = ColorMath.toLab(p.palette[p.colorAt(x, y)].thread.rgb).l
        assertTrue(l(before, 12, 12) > l(before, 28, 28) && l(after, 12, 12) > l(after, 28, 28))
        for (i in before.cells.indices) if (before.cells[i] in shades) {
            assertEquals(ThreadFamily.BLUE, ThreadFamily.of(after.palette[after.cells[i]].thread.rgb))
        }
        assertEquals(before.palette[before.colorAt(0, 0)].thread, after.palette[after.colorAt(0, 0)].thread, "the ground keeps its thread")
    }

    @Test fun aSwapHoldsWhenTheNumberOfColoursChanges() {
        val from = PatternGenerator.generate(ball, plain.copy(maxColors = 8)).let { it.palette[it.colorAt(0, 0)].thread.code }
        for (n in listOf(4, 6, 12)) {
            val p = PatternGenerator.generate(ball, plain.copy(maxColors = n, edits = listOf(ColourEdit(EditKind.SWAP, from, "743"))))
            assertEquals("743", p.palette[p.colorAt(0, 0)].thread.code)
        }
    }

    @Test fun leavingAThreadOutOrUnstitched() {
        val before = PatternGenerator.generate(ball, plain.copy(maxColors = 6))
        val ground = before.palette[before.colorAt(0, 0)].thread.code
        val bare = PatternGenerator.generate(ball, plain.copy(maxColors = 6, edits = listOf(ColourEdit(EditKind.UNSTITCHED, ground))))
        assertEquals(Pattern.EMPTY, bare.colorAt(0, 0))
        val out = PatternGenerator.generate(ball, plain.copy(maxColors = 6, edits = listOf(ColourEdit(EditKind.LEAVE_OUT, ground))))
        assertTrue(out.colorAt(0, 0) >= 0 && out.palette.none { it.thread.code == ground })
        assertEquals(before.totalStitches, out.totalStitches)
    }

    @Test fun backgroundCanStayUnstitched() {
        val p = PatternGenerator.generate(ball, plain.copy(background = BackgroundMode.REMOVE, subject = NormRect(0.15f, 0.15f, 0.85f, 0.85f)))
        assertEquals(Pattern.EMPTY, p.colorAt(0, 0))
        assertTrue(p.colorAt(20, 20) >= 0)
    }

    @Test fun specialStitches() {
        val s = plain.copy(maxColors = 4, outline = true, roundEdges = true)
        val p = PatternGenerator.generate(ball, s)
        assertTrue(p.partials.any { it.kind == PartialKind.HALF_FORWARD } && p.partials.any { it.kind == PartialKind.QUARTER_TOP_LEFT })
        assertTrue(p.partials.all { p.colorAt(it.x, it.y) == Pattern.EMPTY }, "a square has a full stitch or part stitches, not both")
        assertTrue(p.backstitches.any { it.x1 != it.x2 && it.y1 != it.y2 }, "the outline slants along rounded edges")
        assertTrue(PatternGenerator.generate(ball, s.copy(roundEdges = false)).backstitches.all { it.x1 == it.x2 || it.y1 == it.y2 })
        val red = PatternGenerator.generate(ball, s.copy(outlineThread = "743"))
        assertTrue(red.backstitches.all { red.palette[it.color].thread.code == "743" })

        val half = PatternGenerator.generate(ball, plain.copy(halfBackground = true))
        assertEquals(Pattern.EMPTY, half.colorAt(0, 0))
        assertTrue(half.partials.any { it.x == 0 && it.y == 0 && it.kind == PartialKind.HALF_FORWARD })
        assertTrue(half.colorAt(20, 20) >= 0)
    }

    @Test fun squareCornersAreNotRounded() {
        val square = image(40, 40) { x, y -> if (x in 10..29 && y in 10..29) 0xC72B3B else 0xFFFFFF }
        assertTrue(PatternGenerator.generate(square, plain.copy(roundEdges = true)).partials.isEmpty())
    }

    @Test fun dotsBecomeKnotsOrBeads() {
        val eyes = image(40, 40) { x, y -> if (y == 15 && (x == 12 || x == 27)) 0 else 0xF0C8A0 }
        val knots = PatternGenerator.generate(eyes, plain.copy(dots = DotStitch.KNOTS, tidy = 1f, fewestStitches = 50))
        assertEquals(listOf(12.5f to 15.5f, 27.5f to 15.5f), knots.knots.map { it.x to it.y }.sortedBy { it.first })
        assertEquals(2, knots.palette.size, "the knots keep their thread")
        assertEquals(1600, knots.totalStitches)
        assertTrue(PatternGenerator.generate(eyes, plain.copy(dots = DotStitch.BEADS)).knots.all { it.kind == KnotKind.BEAD })
    }

    @Test fun everyColourInThePatternIsInTheKey() {
        val s = PictureSettings(widthStitches = 60, blend = true, outline = true, roundEdges = true, halfBackground = true, dots = DotStitch.KNOTS, maxColors = 15)
        for (img in listOf(ball, rainbow)) {
            val p = PatternGenerator.generate(img, s)
            val used = p.cells.filter { it >= 0 } + p.partials.map { it.color } + p.backstitches.map { it.color } + p.knots.map { it.color }
            assertEquals(p.palette.indices.toSet(), used.toSet())
        }
    }

    @Test fun aChangeOfThreadDoesNotNeedThePictureAgain() {
        val ready = PatternGenerator.prepare(ball, plain)
        assertTrue(ready.fits(plain.copy(maxColors = 5, tidy = 1f, outline = true, fabricCount = 18)))
        assertFalse(ready.fits(plain.copy(brightness = 0.1f)))
        assertFalse(ready.fits(plain.copy(halfBackground = true)), "half stitches need the subject")
    }

    @Test fun smallPixelArtKeepsItsPixels() {
        val art = image(24, 24) { x, y -> if ((x + y) % 2 == 0) 0xC72B3B else 0xFFFFFF }
        val p = PatternGenerator.generate(art, PictureSettings.startFor(art))
        assertEquals(24 to 24, p.width to p.height)
        assertNotEquals(p.colorAt(0, 0), p.colorAt(1, 0))
        assertEquals(p.colorAt(0, 0), p.colorAt(1, 1))
    }

    @Test fun threadFamilies() {
        fun of(code: String) = ThreadFamily.of(ThreadCatalog.DMC.find(code)!!.rgb)
        assertEquals(ThreadFamily.RED, of("321"))
        assertEquals(ThreadFamily.BLUE, of("798"))
        assertEquals(ThreadFamily.GREEN, of("699"))
        assertEquals(ThreadFamily.YELLOW, of("743"))
        assertEquals(ThreadFamily.GREY, of("310"))
        assertEquals(ThreadFamily.BROWN, of("433"))
        assertEquals(ThreadCatalog.DMC.threads.size, ThreadFamily.entries.sumOf { ThreadFamily.threads(it).size })
        for (f in ThreadFamily.entries) assertTrue(ThreadFamily.threads(f).size >= 15, "$f has ${ThreadFamily.threads(f).size}")
    }

    // ---- Brushes ---------------------------------------------------------------

    /** Down the left quarter of the picture. */
    private fun leftSide(kind: BrushKind?, amount: Float) = BrushStroke.of(kind, amount, 0.15f, (0..20).map { 0.15f to it / 20f })

    private fun filtered(img: RgbImage, s: PictureSettings) = PatternGenerator.prepare(PatternGenerator.oriented(img, s), s).filtered

    @Test fun aBrushOnlyChangesWhereItIsPainted() {
        val before = filtered(rainbow, plain)
        for (kind in BrushKind.entries - BrushKind.MERGE) {
            val striped = image(200, 100) { x, y -> if ((x / 10 + y / 10) % 2 == 0) 0x9A6040 else 0x6A7090 }
            val was = filtered(striped, plain)
            val now = filtered(striped, plain.copy(strokes = listOf(leftSide(kind, 0.6f))))
            val changed = now.pixels.indices.filter { now.pixels[it] != was.pixels[it] }.map { it % now.width }
            assertTrue(changed.isNotEmpty(), "$kind did nothing")
            assertTrue(changed.max() <= now.width * 0.31f, "$kind reached ${changed.max()} of ${now.width}")
        }
        // The rubber takes everything off again, and what was never painted is worth nothing to rub out.
        val rubbed = plain.copy(strokes = listOf(leftSide(BrushKind.HUE, 0.5f), BrushStroke.of(null, 0f, 0.4f, (0..20).map { 0.15f to it / 20f })))
        assertTrue(before.pixels.contentEquals(filtered(rainbow, rubbed).pixels))
        val merged = plain.copy(strokes = listOf(leftSide(BrushKind.MERGE, 0.5f)))
        assertTrue(PatternGenerator.prepare(rainbow, plain).fits(merged), "merging needs no new filtering")
    }

    @Test fun paintingTwiceIsNotStronger() {
        val once = plain.copy(strokes = listOf(leftSide(BrushKind.BRIGHTNESS, 0.3f)))
        val a = filtered(ball, once); val b = filtered(ball, once.copy(strokes = once.strokes + once.strokes))
        val middle = a.width * a.height / 2 + (a.width * 0.15f).toInt()
        assertEquals(a.pixels[middle], b.pixels[middle])
        assertNotEquals(filtered(ball, plain).pixels[middle], a.pixels[middle])
    }

    @Test fun mergeBrushJoinsLikeColoursOnlyThere() {
        val s = plain.copy(maxColors = 20)
        val was = PatternGenerator.generate(ball, s)
        val now = PatternGenerator.generate(ball, s.copy(strokes = listOf(BrushStroke.of(BrushKind.MERGE, 0.5f, 0.12f, listOf(0.5f to 0.5f)))))
        fun colours(p: Pattern, xs: IntRange, ys: IntRange) = ys.flatMap { y -> xs.map { x -> p.palette[p.colorAt(x, y)].thread.code } }
        assertTrue(colours(was, 17..22, 17..22).distinct().size >= 3)
        assertEquals(1, colours(now, 17..22, 17..22).distinct().size)
        assertEquals(colours(was, 0..39, 0..13), colours(now, 0..39, 0..13), "outside the brush nothing changes")
        // Red petals and a blue sky are not alike, so painting over both keeps both.
        val edge = PatternGenerator.generate(ball, s.copy(strokes = listOf(leftSide(BrushKind.MERGE, 0.5f), BrushStroke.of(BrushKind.MERGE, 0.5f, 0.1f, listOf(0.1f to 0.5f, 0.4f to 0.5f)))))
        assertNotEquals(edge.palette[edge.colorAt(1, 20)].thread, edge.palette[edge.colorAt(14, 20)].thread)
    }

    @Test fun strokesStayOnTheirSpot() {
        val spot = BrushStroke.of(BrushKind.BRIGHTNESS, -0.9f, 0.1f, listOf(0.25f to 0.25f))
        val white = image(200, 100) { _, _ -> 0xF0F0F0 }
        fun darkest(s: PictureSettings): Pair<Float, Float> {
            val f = filtered(white, s)
            val dark = f.pixels.indices.filter { ColorMath.red(f.pixels[it]) < 150 }
            return dark.map { it % f.width + 0.5f }.average().toFloat() / f.width to dark.map { it / f.width + 0.5f }.average().toFloat() / f.height
        }
        fun near(x: Float, y: Float, s: PictureSettings) = darkest(s).let { assertTrue(hypot(it.first - x, it.second - y) < 0.03f, "$it instead of $x, $y") }
        val s = plain.copy(strokes = listOf(spot))
        near(0.25f, 0.25f, s)
        near(0.75f, 0.25f, s.turned())
        near(0.75f, 0.25f, s.flipped())
        near(0.75f, 0.75f, s.flipped().turned())
        near(0.25f, 0.25f, s.flipped().turned().flipped().turned())
        near(0.5f, 0.5f, s.copy(crop = NormRect(0f, 0f, 0.5f, 0.5f)))
    }

    @Test fun oneRangeOfColoursAtATime() {
        val both = image(80, 80) { x, _ -> if (x < 40) 0xC03030 else 0x3050C0 }
        val s = plain.withShift(ColourRange.BLUE, HueShift(hue = -90f, saturation = 0.2f))
        val f = filtered(both, s)
        assertEquals(0xC03030, f.pixels[f.width * 10 + 5] and 0xFFFFFF, "red stays")
        assertNotEquals(0x3050C0, f.pixels[f.width * 10 + f.width - 5] and 0xFFFFFF)
        val grey = image(80, 80) { x, _ -> if (x < 40) 0x808080 else 0x404040 }
        assertTrue(filtered(grey, plain).pixels.contentEquals(filtered(grey, s).pixels), "greys stay")
        assertEquals(plain, s.withShift(ColourRange.BLUE, HueShift()), "putting it back leaves nothing behind")
        assertEquals(0.4f, plain.withShift(null, HueShift(10f, 0.4f, 0.1f)).saturation, "all colours are the usual sliders")
    }
}
