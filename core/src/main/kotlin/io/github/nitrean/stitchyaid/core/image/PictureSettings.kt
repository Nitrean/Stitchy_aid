package io.github.nitrean.stitchyaid.core.image

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** Ready-made looks for a picture. Each is a combination of the filters in [ImageFilters]. */
enum class PictureStyle(val label: String) {
    NONE("Photo"),
    PAINTING("Painting"),
    CARTOON("Cartoon"),
    POSTER("Poster"),
    POP_ART("Pop art"),
    SKETCH("Pencil"),
    VINTAGE("Old photo"),
    PASTEL("Pastel"),
}

/** What to do with everything outside the subject. */
enum class BackgroundMode(val label: String) {
    KEEP("Keep"),
    BLUR("Blur"),
    FADE("Fade"),
    GREY("Black and white"),
    SIMPLIFY("Simplify"),
    REMOVE("Leave unstitched"),
}

enum class CropShape(val label: String) { RECTANGLE("Rectangle"), OVAL("Oval") }

/** What a single stitch that stands out (an eye, a star) becomes. */
enum class DotStitch(val label: String) { NONE("No"), KNOTS("French knots"), BEADS("Beads") }

/** One set of levels. [dark] and [light] are 0..1 of the picture's range, [middle] -1 (darker) to 1 (lighter). */
@Serializable
data class LevelSet(val dark: Float = 0f, val middle: Float = 0f, val light: Float = 1f) {
    val isPlain: Boolean get() = dark <= 0f && middle == 0f && light >= 1f

    fun apply(v: Float): Float {
        val stretched = ((v - dark) / max(0.02f, light - dark)).coerceIn(0f, 1f)
        return if (middle == 0f) stretched else stretched.pow(2f.pow(-middle * 1.6f))
    }
}

enum class LevelChannel(val label: String) { ALL("All"), RED("Red"), GREEN("Green"), BLUE("Blue") }

/** Hue in degrees (-180..180), saturation and brightness -1..1. */
@Serializable
data class HueShift(val hue: Float = 0f, val saturation: Float = 0f, val brightness: Float = 0f) {
    val isPlain: Boolean get() = hue == 0f && saturation == 0f && brightness == 0f
}

/** The ranges of colour that can be changed apart from the others; [at] is the hue in the middle of each. */
enum class ColourRange(val label: String, val at: Float) {
    RED("Red", 0f), ORANGE("Orange", 28f), YELLOW("Yellow", 56f), GREEN("Green", 120f), BLUE("Blue", 215f), PURPLE("Purple", 275f), PINK("Pink", 325f);

    /** How much a hue belongs to this range: 1 in its middle, 0 at the middle of the next. The shares of a hue add up to 1. */
    internal fun share(hue: Float): Float {
        val next = entries[(ordinal + 1) % entries.size]; val before = entries[(ordinal + entries.size - 1) % entries.size]
        val up = (hue - at).mod(360f); val down = (at - hue).mod(360f)
        val toNext = (next.at - at).mod(360f); val toBefore = (at - before.at).mod(360f)
        return max(1f - up / toNext, 1f - down / toBefore).coerceAtLeast(0f)
    }
}

enum class EditKind { SWAP, LEAVE_OUT, UNSTITCHED }

/**
 * A change to one thread of the made pattern: use [to] instead (with [shades], its lighter and darker
 * relatives move along), leave it out (the closest other thread takes over), or don't stitch it.
 * Kept by thread number, so it still holds after another slider has been moved.
 */
@Serializable
data class ColourEdit(val kind: EditKind, val from: String, val to: String = "", val shades: Boolean = false)

/** Every choice when turning a picture into a pattern. The defaults give a good first result for most photos. */
@Serializable
data class PictureSettings(
    // The picture's shape. Turning and mirroring come first, so the crop box is on the turned picture.
    val quarterTurns: Int = 0,
    val mirrored: Boolean = false,
    val crop: NormRect? = null,
    val shape: CropShape = CropShape.RECTANGLE,
    // Size
    /** Pattern width in stitches; the height follows the picture's shape. */
    val widthStitches: Int = 100,
    val fabricCount: Int = 14,
    // Light and colour, -1..1
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    /** Degrees, -180..180. */
    val hue: Float = 0f,
    val levels: Map<LevelChannel, LevelSet> = emptyMap(),
    /** Hue, saturation and brightness of one range of colours; [hue], [saturation] and [brightness] are for all. */
    val ranges: Map<ColourRange, HueShift> = emptyMap(),
    /** What was painted with a brush, in the order it was done. */
    val strokes: List<BrushStroke> = emptyList(),
    // Soften and sharpen, 0..1
    val blur: Float = 0f,
    /** Takes out speckles and camera noise. */
    val speckles: Float = 0.3f,
    /** Flattens areas into smooth patches while keeping edges. */
    val smoothAreas: Float = 0.3f,
    val edgeStrength: Float = 0.2f,
    val style: PictureStyle = PictureStyle.NONE,
    // Subject, on the cropped picture
    val subject: NormRect? = null,
    val background: BackgroundMode = BackgroundMode.KEEP,
    // Threads
    val maxColors: Int = 20,
    /** 0 keeps every shade that was found, 1 merges freely. */
    val mergeSimilar: Float = 0.15f,
    /** Mixes stitches of two threads for soft shading. */
    val blend: Boolean = false,
    val edits: List<ColourEdit> = emptyList(),
    // Easy to stitch
    /** 0 keeps every single stitch, 1 takes out small patches too. */
    val tidy: Float = 0.4f,
    /** A thread used for fewer stitches than this is left out. */
    val fewestStitches: Int = 5,
    // Special stitches
    val outline: Boolean = false,
    /** 0 = only the strongest edges, 1 = many lines. */
    val outlineAmount: Float = 0.4f,
    /** The thread for the outline, or null for the darkest one in the pattern. */
    val outlineThread: String? = null,
    /** Three-quarter and quarter stitches along slanting edges. */
    val roundEdges: Boolean = false,
    val halfBackground: Boolean = false,
    val dots: DotStitch = DotStitch.NONE,
) {
    /** The change to one range of colours, or to all of them for null. */
    fun shift(range: ColourRange?): HueShift = if (range == null) HueShift(hue, saturation, brightness) else ranges[range] ?: HueShift()

    fun withShift(range: ColourRange?, to: HueShift): PictureSettings = when {
        range == null -> copy(hue = to.hue, saturation = to.saturation, brightness = to.brightness)
        to.isPlain -> copy(ranges = ranges - range)
        else -> copy(ranges = ranges + (range to to))
    }

    fun level(channel: LevelChannel): LevelSet = levels[channel] ?: LevelSet()

    /** Whether the subject box matters for the result. */
    val usesSubject: Boolean get() = background != BackgroundMode.KEEP || halfBackground

    /** How many stitches high the pattern gets from a picture of this size (as it was opened). */
    fun heightFor(imageWidth: Int, imageHeight: Int): Int {
        val (w, h) = if (quarterTurns % 2 != 0) imageHeight to imageWidth else imageWidth to imageHeight
        val c = crop?.normalized()
        return PatternGenerator.heightFor(widthStitches, w * (c?.width ?: 1f), h * (c?.height ?: 1f))
    }

    /** Turns the picture a quarter to the right, taking the crop box along. */
    fun turned(): PictureSettings = copy(
        // A mirrored picture is mirrored after turning, so the turn runs the other way underneath.
        quarterTurns = (quarterTurns + if (mirrored) 3 else 1) % 4,
        crop = crop?.let { NormRect(1f - it.bottom, it.left, 1f - it.top, it.right) },
        subject = subject?.let { NormRect(1f - it.bottom, it.left, 1f - it.top, it.right) },
        strokes = strokes.map { s -> s.moved { x, y -> 1f - y to x } },
    )

    fun flipped(): PictureSettings = copy(
        mirrored = !mirrored,
        crop = crop?.let { NormRect(1f - it.right, it.top, 1f - it.left, it.bottom) },
        subject = subject?.let { NormRect(1f - it.right, it.top, 1f - it.left, it.bottom) },
        strokes = strokes.map { s -> s.moved { x, y -> 1f - x to y } },
    )

    /** The choices that change the picture itself; the rest only changes how it becomes stitches. */
    internal val pictureKey: PictureSettings get() = PictureSettings(
        quarterTurns, mirrored, crop, shape, widthStitches, brightness = brightness, contrast = contrast,
        saturation = saturation, warmth = warmth, tint = tint, hue = hue, levels = levels, ranges = ranges,
        // Merging happens in the threads, so it leaves the picture as it is.
        strokes = strokes.filter { it.kind != BrushKind.MERGE }.let { left -> if (left.all { it.kind == null }) emptyList() else left }, blur = blur,
        speckles = speckles, smoothAreas = smoothAreas, edgeStrength = edgeStrength, style = style,
        subject = if (usesSubject) subjectOrMiddle else null, background = background,
    )

    /** The subject box, or the middle of the picture until one has been drawn. */
    val subjectOrMiddle: NormRect get() = subject ?: NormRect(0.15f, 0.1f, 0.85f, 0.95f)

    companion object {
        /** The settings a picture starts with: small pixel art keeps one stitch for each pixel. */
        fun startFor(image: RgbImage): PictureSettings =
            if (image.width <= 150 && image.height <= 200) PictureSettings(
                widthStitches = max(PatternGenerator.MIN_WIDTH, image.width), speckles = 0f, smoothAreas = 0f, edgeStrength = 0f, tidy = 0f, fewestStitches = 1,
            ) else PictureSettings()

        /**
         * Levels that use the whole range from dark to light, worked out from the picture: the darkest
         * and lightest hundredth become black and white, and a dull middle is lifted or lowered.
         */
        fun autoLevels(histogram: IntArray): LevelSet {
            val total = histogram.sum()
            if (total == 0) return LevelSet()
            fun at(share: Double): Int {
                var seen = 0
                for (i in histogram.indices) { seen += histogram[i]; if (seen >= total * share) return i }
                return 255
            }
            val dark = at(0.01) / 255f; val light = at(0.99) / 255f
            if (light - dark < 0.1f) return LevelSet()
            val middle = ((at(0.5) / 255f - dark) / (light - dark)).coerceIn(0.05f, 0.95f)
            // Half of the way towards an even middle: enough to help, not enough to look false.
            val lift = ((0.5f - middle) * 0.8f).coerceIn(-0.4f, 0.4f)
            return LevelSet((dark * 100).roundToInt() / 100f, (lift * 20).roundToInt() / 20f, (light * 100).roundToInt() / 100f)
        }
    }
}
