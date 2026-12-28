package io.github.nitrean.stitchyaid.core.image

import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Symbols
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import java.util.concurrent.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A picture after its filters, and shrunk to one colour per stitch. */
class PreparedPicture internal constructor(
    internal val key: PictureSettings,
    val filtered: RgbImage,
    /** How many pixels of each brightness (0..255) the cropped picture has before any change. */
    val histogram: IntArray,
    internal val grid: FloatImage,
    internal val subject: FloatArray?,
    internal val empty: BooleanArray,
    internal val frame: Brushes.Frame,
) {
    /** Whether this is still right for [settings], so only the stitches have to be worked out again. */
    fun fits(settings: PictureSettings): Boolean = key == settings.pictureKey
}

/**
 * Turns a picture into a cross stitch pattern, in two steps so that a change of thread doesn't
 * filter the whole picture again:
 * [prepare] turns, crops, corrects and cleans the picture and shrinks it to the stitch grid;
 * [stitch] chooses the threads, tidies up and adds the special stitches.
 */
object PatternGenerator {
    const val MIN_WIDTH = 10
    const val MAX_WIDTH = 400
    const val MAX_HEIGHT = 600
    const val MAX_COLOURS = 80

    /** Filters run at a few pixels per stitch: enough detail for edges, quick enough while a slider moves. */
    private const val WORK_FACTOR = 4
    private const val WORK_WIDTH = 640

    internal fun heightFor(widthStitches: Int, w: Float, h: Float): Int =
        max(1, (widthStitches * h / w).roundToInt()).coerceAtMost(MAX_HEIGHT)

    /** The picture turned and mirrored, but not cropped: what the crop box is drawn on. */
    fun oriented(source: RgbImage, s: PictureSettings): RgbImage {
        if (s.quarterTurns == 0 && !s.mirrored) return source
        val w = source.width; val h = source.height
        val sideways = s.quarterTurns % 2 != 0
        val ow = if (sideways) h else w; val oh = if (sideways) w else h
        val out = IntArray(ow * oh)
        for (y in 0 until oh) for (x in 0 until ow) {
            val tx = if (s.mirrored) ow - 1 - x else x
            val (sx, sy) = when (s.quarterTurns) {
                1 -> y to h - 1 - tx
                2 -> w - 1 - tx to h - 1 - y
                3 -> w - 1 - y to tx
                else -> tx to y
            }
            out[y * ow + x] = source.pixels[sy * w + sx]
        }
        return RgbImage(ow, oh, out)
    }

    /** [turned] is the picture from [oriented]. */
    fun prepare(turned: RgbImage, settings: PictureSettings, cancelled: () -> Boolean = { false }): PreparedPicture {
        fun step() { if (cancelled()) throw CancellationException() }
        val s = settings.pictureKey
        val cropped = s.crop?.normalized()?.takeIf { it.width > 0.02f && it.height > 0.02f }?.let { turned.crop(it) } ?: turned
        val frame = Brushes.Frame(
            if (cropped === turned) NormRect(0f, 0f, 1f, 1f) else s.crop!!.normalized(), turned.width, turned.height,
        )
        val sw = s.widthStitches.coerceIn(MIN_WIDTH, MAX_WIDTH)
        val sh = heightFor(sw, cropped.width.toFloat(), cropped.height.toFloat())

        val ww = min(cropped.width, min(sw * WORK_FACTOR, WORK_WIDTH)).coerceAtLeast(sw)
        val wh = max(sh, (ww * cropped.height.toFloat() / cropped.width).roundToInt())
        val img = cropped.toFloat().resize(ww, wh)
        val perStitch = ww.toFloat() / sw
        val histogram = histogram(img)
        step()

        val mask = s.subject?.normalized()?.takeIf { it.width > 0.02f && it.height > 0.02f }?.let {
            SubjectMask.compute(img, it, softness = max(1, ww / 150))
        }
        step()

        ImageFilters.levels(img, s.level(LevelChannel.ALL), s.level(LevelChannel.RED), s.level(LevelChannel.GREEN), s.level(LevelChannel.BLUE))
        ImageFilters.colourShift(img, s.warmth, s.tint, s.hue)
        ImageFilters.colourRanges(img, s.ranges)
        ImageFilters.adjust(img, s.brightness, s.contrast, s.saturation)
        Brushes.paintColour(img, s.strokes, frame)
        step()
        ImageFilters.median(img, (s.speckles * 3).roundToInt())
        step()
        // Measured in stitches, so a slider does the same to a small and a large pattern.
        if (s.blur > 0f) ImageFilters.blur(img, max(1, (s.blur * 1.5f * perStitch).roundToInt()))
        ImageFilters.kuwahara(img, (s.smoothAreas * perStitch).roundToInt())
        step()
        applyStyle(img, s.style)
        step()
        if (mask != null) applyBackground(img, mask, s.background)
        ImageFilters.strengthenEdges(img, s.edgeStrength)
        Brushes.paintDetail(img, s.strokes, frame, perStitch)
        step()

        val grid = img.resize(sw, sh)
        val gridMask = mask?.let { m -> FloatImage(ww, wh, m, m, m, FloatArray(m.size) { 1f }).resize(sw, sh).r }
        // See-through pixels, a removed background and what is outside an oval stay unstitched.
        val empty = BooleanArray(sw * sh) { i ->
            grid.a[i] < 0.5f || (s.background == BackgroundMode.REMOVE && gridMask != null && gridMask[i] < 0.5f) ||
                (s.shape == CropShape.OVAL && outsideOval(i % sw, i / sw, sw, sh))
        }
        return PreparedPicture(s, img.toRgb(), histogram, grid, gridMask, empty, frame)
    }

    /** [onlyThreads] are the thread numbers that may be used, or null for the whole catalogue. */
    fun stitch(
        picture: PreparedPicture,
        s: PictureSettings,
        title: String,
        catalog: ThreadCatalog = ThreadCatalog.DMC,
        onlyThreads: Set<String>? = null,
        cancelled: () -> Boolean = { false },
    ): Pattern {
        fun step() { if (cancelled()) throw CancellationException() }
        val w = picture.grid.width; val h = picture.grid.height
        val chosen = ThreadChooser.choose(picture.grid, picture.empty, s.maxColors.coerceIn(1, MAX_COLOURS), s.mergeSimilar, s.blend, catalog, onlyThreads)
        step()
        val coloured = ColourEdits.apply(chosen, s.edits, catalog)
        val cells = coloured.cells
        Brushes.mergeThreads(coloured, w, h, s.strokes, picture.frame)
        val knots = StitchTidy.dotsToKnots(coloured, w, h, s.dots)
        // Blended shading is made of single stitches, so tidying would undo it.
        if (!s.blend) StitchTidy.removeSpecks(cells, w, h, (s.tidy * 8).roundToInt())
        StitchTidy.dropRareThreads(coloured, s.fewestStitches, knots.map { it.color }.toSet())
        step()

        val special = SpecialStitches.add(coloured, w, h, s, picture.subject, catalog)

        // Only threads that are used stay in the key, the most used first.
        val counts = IntArray(special.palette.size)
        for (c in special.cells) if (c >= 0) counts[c] += 4
        for (p in special.partials) counts[p.color]++
        for (b in special.backstitches) counts[b.color]++
        for (k in knots) counts[k.color]++
        val order = special.palette.indices.filter { counts[it] > 0 }.sortedByDescending { counts[it] }
        val map = IntArray(special.palette.size) { -1 }
        order.forEachIndexed { new, old -> map[old] = new }
        val symbols = Symbols.pick(order.size)
        return Pattern(
            title = title,
            width = w,
            height = h,
            palette = order.mapIndexed { i, old -> PaletteEntry(special.palette[old], symbols[i], 2) },
            cells = IntArray(w * h) { val c = special.cells[it]; if (c >= 0) map[c] else Pattern.EMPTY },
            partials = special.partials.map { it.copy(color = map[it.color]) },
            backstitches = special.backstitches.map { it.copy(color = map[it.color]) },
            knots = knots.map { it.copy(color = map[it.color]) },
            fabricCount = s.fabricCount,
            notes = "Made from a picture with Needlework.",
        )
    }

    /** Both steps at once. */
    fun generate(source: RgbImage, settings: PictureSettings, title: String = "My picture", onlyThreads: Set<String>? = null): Pattern =
        stitch(prepare(oriented(source, settings), settings), settings, title, onlyThreads = onlyThreads)

    private fun outsideOval(x: Int, y: Int, w: Int, h: Int): Boolean {
        val dx = (x + 0.5f) / w * 2 - 1; val dy = (y + 0.5f) / h * 2 - 1
        return dx * dx + dy * dy > 1f
    }

    private fun histogram(img: FloatImage): IntArray {
        val out = IntArray(256)
        for (i in 0 until img.size) {
            if (img.a[i] < 0.5f) continue
            out[(0.299f * img.r[i] + 0.587f * img.g[i] + 0.114f * img.b[i]).roundToInt().coerceIn(0, 255)]++
        }
        return out
    }

    private fun applyStyle(img: FloatImage, style: PictureStyle) {
        when (style) {
            PictureStyle.NONE -> Unit
            PictureStyle.PAINTING -> { ImageFilters.kuwahara(img, 4); ImageFilters.adjust(img, 0f, 0.1f, 0.15f) }
            PictureStyle.CARTOON -> {
                ImageFilters.kuwahara(img, 3)
                ImageFilters.posterizeLight(img, 7)
                ImageFilters.adjust(img, 0f, 0.1f, 0.25f)
                ImageFilters.inkEdges(img, 0.5f)
            }
            PictureStyle.POSTER -> { ImageFilters.median(img, 2); ImageFilters.posterizeLight(img, 5); ImageFilters.adjust(img, 0f, 0f, 0.3f) }
            PictureStyle.POP_ART -> { ImageFilters.adjust(img, 0f, 0.45f, 0.9f); ImageFilters.posterize(img, 3) }
            PictureStyle.SKETCH -> {
                ImageFilters.grayscale(img)
                ImageFilters.adjust(img, 0.15f, 0.3f, 0f)
                ImageFilters.lighten(img, 0.35f)
                ImageFilters.inkEdges(img, 0.6f, darkness = 0.9f)
            }
            PictureStyle.VINTAGE -> { ImageFilters.sepia(img); ImageFilters.adjust(img, 0.05f, -0.15f, -0.1f) }
            PictureStyle.PASTEL -> { ImageFilters.adjust(img, 0f, -0.2f, -0.25f); ImageFilters.lighten(img, 0.3f) }
        }
    }

    private fun applyBackground(img: FloatImage, mask: FloatArray, mode: BackgroundMode) {
        val changed = when (mode) {
            BackgroundMode.KEEP, BackgroundMode.REMOVE -> return
            BackgroundMode.BLUR -> ImageFilters.blur(img.copy(), max(2, img.width / 40))
            BackgroundMode.FADE -> ImageFilters.lighten(ImageFilters.grayscale(img.copy(), 0.5f), 0.6f)
            BackgroundMode.GREY -> ImageFilters.grayscale(img.copy())
            BackgroundMode.SIMPLIFY -> ImageFilters.posterize(ImageFilters.blur(img.copy(), max(2, img.width / 30)), 3)
        }
        ImageFilters.blend(img, changed, FloatArray(mask.size) { 1f - mask[it] })
    }
}
