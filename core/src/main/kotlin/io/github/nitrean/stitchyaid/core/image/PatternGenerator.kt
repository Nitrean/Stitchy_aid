package io.github.nitrean.stitchyaid.core.image

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Symbols
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Ready-made looks for a picture. Each is a combination of the filters in [ImageFilters]. */
@Serializable
enum class PictureStyle(val label: String, val description: String) {
    NONE("Photo", "Keep the picture as it is"),
    PAINTING("Painting", "Smooth patches of colour with crisp edges"),
    CARTOON("Cartoon", "Flat colours with dark outlines"),
    POSTER("Poster", "Bold, flat areas of colour"),
    POP_ART("Pop art", "Bright, strong colours"),
    SKETCH("Pencil sketch", "Black and white with drawn lines"),
    VINTAGE("Vintage", "Warm, faded old-photo colours"),
    PASTEL("Pastel", "Soft, light colours"),
}

/** What to do with everything outside the subject. */
@Serializable
enum class BackgroundMode(val label: String) {
    KEEP("Keep"),
    BLUR("Blur"),
    FADE("Fade"),
    GREY("Black & white"),
    SIMPLIFY("Simplify"),
    REMOVE("Leave unstitched"),
}

/** Every choice in the picture editor. Defaults give a good first result for most photos. */
@Serializable
data class PictureSettings(
    /** Pattern width in stitches; the height follows the picture's shape. */
    val widthStitches: Int = 80,
    val fabricCount: Int = 14,
    val crop: NormRect? = null,
    // Picture
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    // Clean up
    /** Removes speckles and noise, 0..1. */
    val noiseCleanup: Float = 0.3f,
    /** Flattens areas into smooth patches while keeping edges, 0..1. */
    val smoothAreas: Float = 0.3f,
    /** Sharpens edges, 0..1. */
    val edgeStrength: Float = 0.2f,
    val style: PictureStyle = PictureStyle.NONE,
    // Subject
    val subject: NormRect? = null,
    val background: BackgroundMode = BackgroundMode.KEEP,
    // Colours
    val maxColors: Int = 20,
    /** 0 merges similar colours freely, 1 keeps every distinct shade. */
    val colorPrecision: Float = 0.5f,
    /** Colour depth: 0 = full, 1 = very few shades per channel. Applied before choosing threads. */
    val colorDepth: Float = 0f,
    val dithering: Boolean = false,
    // Detail
    /** 0 = keep every single stitch, 1 = remove small specks and thin bits so it's easy to stitch. */
    val detailCleanup: Float = 0.4f,
    /** Adds backstitch outlines along strong edges. */
    val outline: Boolean = false,
    /** 0 = only the strongest edges, 1 = many lines. */
    val outlineAmount: Float = 0.4f,
) {
    fun heightFor(imageWidth: Int, imageHeight: Int): Int {
        val c = crop?.normalized()
        val w = imageWidth * (c?.width ?: 1f)
        val h = imageHeight * (c?.height ?: 1f)
        return max(1, (widthStitches * h / w).roundToInt())
    }
}

/** The finished result, with a picture of each step for the preview. */
class GeneratedPattern(val pattern: Pattern, val filtered: RgbImage, val subjectMask: FloatArray?)

/**
 * Turns a picture into a cross stitch pattern:
 * crop, adjust, clean up, style, treat the background, shrink to the stitch grid,
 * choose threads, tidy up specks and optionally add outlines.
 */
object PatternGenerator {
    const val MIN_WIDTH = 10
    const val MAX_WIDTH = 400
    private const val WORK_FACTOR = 4

    fun generate(
        source: RgbImage,
        settings: PictureSettings,
        title: String = "My picture",
        catalog: ThreadCatalog = ThreadCatalog.DMC,
        cancelled: () -> Boolean = { false },
    ): GeneratedPattern {
        val cropped = settings.crop?.normalized()?.takeIf { it.width > 0.02f && it.height > 0.02f }?.let { source.crop(it) } ?: source
        val sw = settings.widthStitches.coerceIn(MIN_WIDTH, MAX_WIDTH)
        val sh = max(1, (sw * cropped.height.toFloat() / cropped.width).roundToInt()).coerceAtMost(MAX_WIDTH * 2)

        // Filters run at a few pixels per stitch: enough detail for edges, fast enough for a live preview.
        val ww = min(cropped.width, sw * WORK_FACTOR).coerceAtLeast(sw)
        val wh = max(1, (ww * cropped.height.toFloat() / cropped.width).roundToInt())
        val img = cropped.toFloat().resize(ww, wh)
        check(!cancelled())

        val mask = settings.subject?.normalized()?.takeIf { it.width > 0.02f && it.height > 0.02f }?.let {
            // The subject box is drawn on the cropped picture.
            SubjectMask.compute(img, it, softness = max(1, ww / 150))
        }
        check(!cancelled())

        ImageFilters.adjust(img, settings.brightness, settings.contrast, settings.saturation)
        ImageFilters.median(img, (settings.noiseCleanup * 3).roundToInt())
        ImageFilters.kuwahara(img, (settings.smoothAreas * 4).roundToInt())
        check(!cancelled())
        applyStyle(img, settings.style)
        check(!cancelled())
        if (mask != null) applyBackground(img, mask, settings.background)
        ImageFilters.strengthenEdges(img, settings.edgeStrength)
        if (settings.colorDepth > 0f) ImageFilters.posterize(img, (32 - settings.colorDepth * 29).roundToInt())
        check(!cancelled())

        val filtered = img.toRgb()
        val grid = img.resize(sw, sh)
        val gridMask = mask?.let { m -> downscaleMask(m, ww, wh, sw, sh) }
        // Cells with no picture (see-through pixels, or a removed background) stay unstitched.
        val empty = BooleanArray(sw * sh) { i ->
            grid.a[i] < 0.5f || (settings.background == BackgroundMode.REMOVE && gridMask != null && gridMask[i] < 0.5f)
        }
        check(!cancelled())

        val (palette, cells) = chooseThreads(grid, empty, settings, catalog)
        check(!cancelled())
        val minRegion = (settings.detailCleanup * 6).roundToInt()
        if (minRegion > 0) removeSpecks(cells, sw, sh, minRegion)

        val backstitches = ArrayList<Backstitch>()
        var finalPalette = palette
        if (settings.outline) {
            val (pal, lines) = addOutline(palette, cells, sw, sh, settings.outlineAmount, gridMask, catalog)
            finalPalette = pal; backstitches += lines
        }
        val (compactPalette, compactCells, colorMap) = compact(finalPalette, cells)
        val remappedBack = backstitches.map { it.copy(color = colorMap[it.color]) }.filter { it.color >= 0 }

        val symbols = Symbols.pick(compactPalette.size)
        val entries = compactPalette.mapIndexed { i, t -> PaletteEntry(t, symbols[i], 2) }
        val pattern = Pattern(
            title = title,
            width = sw,
            height = sh,
            palette = entries,
            cells = compactCells,
            backstitches = remappedBack,
            fabricCount = settings.fabricCount,
            notes = "Made from a picture with Needlework.",
        )
        return GeneratedPattern(pattern, filtered, mask)
    }

    private fun applyStyle(img: FloatImage, style: PictureStyle) {
        when (style) {
            PictureStyle.NONE -> Unit
            PictureStyle.PAINTING -> { ImageFilters.kuwahara(img, 4); ImageFilters.adjust(img, 0f, 0.1f, 0.15f) }
            PictureStyle.CARTOON -> {
                ImageFilters.kuwahara(img, 3)
                ImageFilters.posterize(img, 6)
                ImageFilters.adjust(img, 0f, 0.1f, 0.25f)
                ImageFilters.inkEdges(img, 0.5f)
            }
            PictureStyle.POSTER -> { ImageFilters.median(img, 2); ImageFilters.posterize(img, 4); ImageFilters.adjust(img, 0f, 0f, 0.3f) }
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
        val bg = FloatArray(mask.size) { 1f - mask[it] }
        when (mode) {
            BackgroundMode.KEEP, BackgroundMode.REMOVE -> Unit
            BackgroundMode.BLUR -> {
                val blurred = ImageFilters.blur(img.copy(), max(2, img.width / 40))
                ImageFilters.blend(img, blurred, bg)
            }
            BackgroundMode.FADE -> {
                val faded = ImageFilters.lighten(ImageFilters.grayscale(img.copy(), 0.5f), 0.6f)
                ImageFilters.blend(img, faded, bg)
            }
            BackgroundMode.GREY -> ImageFilters.blend(img, ImageFilters.grayscale(img.copy()), bg)
            BackgroundMode.SIMPLIFY -> {
                val simple = ImageFilters.posterize(ImageFilters.blur(img.copy(), max(2, img.width / 30)), 3)
                ImageFilters.blend(img, simple, bg)
            }
        }
    }

    private fun downscaleMask(mask: FloatArray, w: Int, h: Int, tw: Int, th: Int): FloatArray {
        val ch = FloatImage(w, h, mask, mask, mask, FloatArray(mask.size) { 1f }).resize(tw, th)
        return ch.r
    }

    /** Picks up to maxColors threads that best match the picture and assigns one to every stitch. */
    private fun chooseThreads(grid: FloatImage, empty: BooleanArray, s: PictureSettings, catalog: ThreadCatalog): Pair<List<ThreadColor>, IntArray> {
        val n = grid.size
        val lab = Array(n) { i -> labOf(grid.r[i], grid.g[i], grid.b[i]) }
        val points = (0 until n).filter { !empty[it] }.map { lab[it] }
        if (points.isEmpty()) return emptyList<ThreadColor>() to IntArray(n) { Pattern.EMPTY }

        // Over-cluster a little, then snap to real threads and merge look-alikes.
        val k = s.maxColors.coerceIn(2, 80)
        val centers = KMeans.cluster(points, min(points.size, (k * 1.5f).roundToInt()), iterations = 8)
        var threadIdx = centers.map { c -> catalog.nearestIndex(labToRgb(c)) }.distinct()

        // Colour precision: threads closer than this many ΔE units are merged.
        val mergeDistance = 1.5 + (1f - s.colorPrecision) * 10.0
        val counts = HashMap<Int, Int>()
        val threadLabs = threadIdx.associateWith { ColorMath.toLab(catalog.threads[it].rgb) }
        for (p in points) {
            val best = threadIdx.minBy { labDist(p, threadLabs.getValue(it)) }
            counts[best] = (counts[best] ?: 0) + 1
        }
        threadIdx = threadIdx.filter { (counts[it] ?: 0) > 0 }.sortedByDescending { counts[it] ?: 0 }
        val kept = ArrayList<Int>()
        for (t in threadIdx) {
            if (kept.size >= k) break
            val close = kept.any { ColorMath.deltaE2000(threadLabs.getValue(it), threadLabs.getValue(t)) < mergeDistance }
            if (!close) kept += t
        }
        if (kept.isEmpty()) kept += threadIdx.first()

        val palette = kept.map { catalog.threads[it] }
        val palLab = palette.map { ColorMath.toLab(it.rgb).let { l -> floatArrayOf(l.l.toFloat(), l.a.toFloat(), l.b.toFloat()) } }
        val cells = IntArray(n) { Pattern.EMPTY }
        if (s.dithering) {
            // Floyd–Steinberg in RGB, so gradients look smooth with few threads.
            val r = grid.r.copyOf(); val g = grid.g.copyOf(); val b = grid.b.copyOf()
            val w = grid.width; val h = grid.height
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (empty[i]) continue
                val c = nearest(palLab, labOf(r[i], g[i], b[i]))
                cells[i] = c
                val rgb = palette[c].rgb
                val er = r[i] - ColorMath.red(rgb); val eg = g[i] - ColorMath.green(rgb); val eb = b[i] - ColorMath.blue(rgb)
                fun spread(xx: Int, yy: Int, f: Float) {
                    if (xx !in 0 until w || yy !in 0 until h) return
                    val j = yy * w + xx
                    if (empty[j]) return
                    r[j] += er * f; g[j] += eg * f; b[j] += eb * f
                }
                spread(x + 1, y, 7 / 16f); spread(x - 1, y + 1, 3 / 16f); spread(x, y + 1, 5 / 16f); spread(x + 1, y + 1, 1 / 16f)
            }
        } else {
            for (i in 0 until n) if (!empty[i]) cells[i] = nearest(palLab, lab[i])
        }
        return palette to cells
    }

    /**
     * Stitches in tiny same-colour patches (fewer than [minSize] cells) are hard to
     * stitch and barely visible; they take the colour of their neighbours instead.
     */
    fun removeSpecks(cells: IntArray, w: Int, h: Int, minSize: Int) {
        val stack = IntArray(cells.size)
        val seen = BooleanArray(cells.size)
        val members = IntArray(cells.size)
        repeat(2) {
            seen.fill(false)
            for (start in cells.indices) {
                if (seen[start] || cells[start] < 0) continue
                val color = cells[start]
                var sp = 0; var count = 0
                stack[sp++] = start; seen[start] = true
                while (sp > 0) {
                    val i = stack[--sp]; members[count++] = i
                    val x = i % w; val y = i / w
                    fun push(j: Int) { if (!seen[j] && cells[j] == color) { seen[j] = true; stack[sp++] = j } }
                    if (x > 0) push(i - 1)
                    if (x < w - 1) push(i + 1)
                    if (y > 0) push(i - w)
                    if (y < h - 1) push(i + w)
                }
                if (count >= minSize) continue
                // Most common neighbouring colour around this little patch.
                val votes = HashMap<Int, Int>()
                for (m in 0 until count) {
                    val i = members[m]; val x = i % w; val y = i / w
                    for ((dx, dy) in NEIGHBOURS8) {
                        val xx = x + dx; val yy = y + dy
                        if (xx !in 0 until w || yy !in 0 until h) continue
                        val c = cells[yy * w + xx]
                        if (c >= 0 && c != color) votes[c] = (votes[c] ?: 0) + 1
                    }
                }
                val winner = votes.maxByOrNull { it.value }?.key ?: continue
                for (m in 0 until count) cells[members[m]] = winner
            }
        }
    }

    /** Backstitch lines along strong colour changes, in the darkest thread (adding black if needed). */
    private fun addOutline(
        palette: List<ThreadColor>, cells: IntArray, w: Int, h: Int, amount: Float, mask: FloatArray?, catalog: ThreadCatalog,
    ): Pair<List<ThreadColor>, List<Backstitch>> {
        if (palette.isEmpty()) return palette to emptyList()
        val labs = palette.map { ColorMath.toLab(it.rgb) }
        val threshold = 45.0 - amount * 33.0
        fun strong(a: Int, b: Int, ia: Int, ib: Int): Boolean {
            if (a == b) return false
            if (mask != null && (mask[ia] >= 0.5f) != (mask[ib] >= 0.5f)) return true
            if (a < 0 || b < 0) return a >= 0 || b >= 0
            return ColorMath.deltaE2000(labs[a], labs[b]) > threshold
        }
        val darkest = palette.indices.minBy { labs[it].l }
        val (outPalette, color) = if (labs[darkest].l < 25) palette to darkest
        else (palette + (catalog.find("310") ?: catalog.nearest(0x000000))) to palette.size

        val lines = ArrayList<Backstitch>()
        // Vertical edges: between (x-1,y) and (x,y). Join runs into long lines.
        for (x in 1 until w) {
            var runStart = -1
            for (y in 0..h) {
                val on = y < h && strong(cells[y * w + x - 1], cells[y * w + x], y * w + x - 1, y * w + x)
                if (on && runStart < 0) runStart = y
                if (!on && runStart >= 0) { lines += Backstitch(x.toFloat(), runStart.toFloat(), x.toFloat(), y.toFloat(), color); runStart = -1 }
            }
        }
        for (y in 1 until h) {
            var runStart = -1
            for (x in 0..w) {
                val on = x < w && strong(cells[(y - 1) * w + x], cells[y * w + x], (y - 1) * w + x, y * w + x)
                if (on && runStart < 0) runStart = x
                if (!on && runStart >= 0) { lines += Backstitch(runStart.toFloat(), y.toFloat(), x.toFloat(), y.toFloat(), color); runStart = -1 }
            }
        }
        return outPalette to lines
    }

    /** Drops threads that ended up unused and sorts by how much each is used. */
    private fun compact(palette: List<ThreadColor>, cells: IntArray): Triple<List<ThreadColor>, IntArray, IntArray> {
        val counts = IntArray(palette.size)
        for (c in cells) if (c >= 0) counts[c]++
        // The outline thread may have no full stitches but is still used.
        val order = palette.indices.sortedByDescending { counts[it] }
        val map = IntArray(palette.size) { -1 }
        val out = ArrayList<ThreadColor>()
        for (i in order) { map[i] = out.size; out += palette[i] }
        val newCells = IntArray(cells.size) { if (cells[it] >= 0) map[cells[it]] else Pattern.EMPTY }
        return Triple(out, newCells, map)
    }

    private fun nearest(pal: List<FloatArray>, p: FloatArray): Int {
        var best = 0; var bd = Float.MAX_VALUE
        for (i in pal.indices) { val d = KMeans.d2(pal[i], p); if (d < bd) { bd = d; best = i } }
        return best
    }

    private fun labOf(r: Float, g: Float, b: Float): FloatArray {
        val l = ColorMath.toLab(ColorMath.rgb(r.roundToInt(), g.roundToInt(), b.roundToInt()))
        return floatArrayOf(l.l.toFloat(), l.a.toFloat(), l.b.toFloat())
    }

    private fun labDist(p: FloatArray, l: io.github.nitrean.stitchyaid.core.color.Lab): Float {
        val a = p[0] - l.l.toFloat(); val b = p[1] - l.a.toFloat(); val c = p[2] - l.b.toFloat()
        return a * a + b * b + c * c
    }

    private fun labToRgb(c: FloatArray): Int = ColorMath.labToRgb(c[0].toDouble(), c[1].toDouble(), c[2].toDouble())

    private val NEIGHBOURS8 = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1, -1 to -1, 1 to -1, -1 to 1, 1 to 1)
}
