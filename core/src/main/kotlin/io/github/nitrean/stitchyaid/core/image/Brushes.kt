package io.github.nitrean.stitchyaid.core.image

import io.github.nitrean.stitchyaid.core.color.ColorMath
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * What a brush does where it is painted. [both] brushes work two ways (more or less, -1..1);
 * the others only have a strength (0..1). [start] is the strength they begin with.
 */
enum class BrushKind(val label: String, val both: Boolean, val start: Float) {
    MERGE("Merge colours", false, 0.3f),
    CONTRAST("Contrast", true, 0.3f),
    BRIGHTNESS("Brightness", true, 0.3f),
    SATURATION("Saturation", true, 0.5f),
    HUE("Hue", true, 0.2f),
    WARMTH("Warmth", true, 0.5f),
    BLUR("Blur", false, 0.5f),
    SHARPEN("Sharpen", false, 0.5f),
}

/**
 * One stroke over the picture. [kind] null rubs out what other strokes did. The [points] are x, y, x, y…
 * from 0 to 1 of the whole turned picture, so a stroke stays on the same spot when the crop box moves;
 * [size] is the brush's radius as a part of the picture's longer side.
 */
@Serializable
data class BrushStroke(val kind: BrushKind?, val amount: Float, val size: Float, val points: List<Float>) {
    internal fun moved(to: (Float, Float) -> Pair<Float, Float>): BrushStroke =
        copy(points = points.chunked(2).flatMap { (x, y) -> to(x, y).toList() })

    companion object {
        /** A stroke from a finger's path, without the points that add nothing to it. */
        fun of(kind: BrushKind?, amount: Float, size: Float, path: List<Pair<Float, Float>>): BrushStroke {
            val kept = ArrayList<Pair<Float, Float>>()
            path.forEachIndexed { i, p ->
                if (kept.isEmpty() || i == path.lastIndex || hypot(p.first - kept.last().first, p.second - kept.last().second) >= size / 4) kept += p
            }
            fun short(v: Float) = (v * 10_000).roundToInt() / 10_000f
            return BrushStroke(kind, amount, size, kept.flatMap { listOf(short(it.first), short(it.second)) })
        }
    }
}

/** Works out where brushes were painted, and changes the picture or its threads only there. */
internal object Brushes {
    /** The part of the whole picture that is worked on, and the size of that whole picture in pixels. */
    class Frame(val crop: NormRect, val wholeWidth: Int, val wholeHeight: Int)

    /** For every pixel how much of [kind] was painted there, or null when it is nowhere. The last stroke over a spot counts. */
    fun amounts(strokes: List<BrushStroke>, kind: BrushKind, frame: Frame, w: Int, h: Int): FloatArray? {
        if (strokes.none { it.kind == kind }) return null
        val out = FloatArray(w * h)
        val cover = FloatArray(w * h)
        for (s in strokes) {
            if (s.kind != null && s.kind != kind) continue
            val xs = w / (frame.crop.width * frame.wholeWidth)
            val ys = h / (frame.crop.height * frame.wholeHeight)
            val r = max(0.75f, s.size * max(frame.wholeWidth, frame.wholeHeight) * (xs + ys) / 2)
            val px = FloatArray(s.points.size / 2) { (s.points[it * 2] - frame.crop.left) * frame.wholeWidth * xs }
            val py = FloatArray(s.points.size / 2) { (s.points[it * 2 + 1] - frame.crop.top) * frame.wholeHeight * ys }
            if (px.isEmpty()) continue
            // The whole stroke is laid down at once, so where it crosses itself it isn't stronger.
            val x0 = floor(px.min() - r).toInt().coerceIn(0, w); val x1 = ceil(px.max() + r).toInt().coerceIn(0, w)
            val y0 = floor(py.min() - r).toInt().coerceIn(0, h); val y1 = ceil(py.max() + r).toInt().coerceIn(0, h)
            for (y in y0 until y1) cover.fill(0f, y * w + x0, y * w + x1)
            for (i in px.indices) {
                val j = max(0, i - 1)
                segment(cover, w, h, px[j], py[j], px[i], py[i], r)
            }
            val goal = if (s.kind == null) 0f else s.amount
            for (y in y0 until y1) for (x in x0 until x1) {
                val i = y * w + x
                if (cover[i] > 0f) out[i] += (goal - out[i]) * cover[i]
            }
        }
        return out.takeIf { o -> o.any { abs(it) > 0.004f } }
    }

    /** Full in the middle of the brush, soft towards its rim. */
    private fun segment(cover: FloatArray, w: Int, h: Int, ax: Float, ay: Float, bx: Float, by: Float, r: Float) {
        val dx = bx - ax; val dy = by - ay
        val long = dx * dx + dy * dy
        for (y in max(0, floor(min(ay, by) - r).toInt()) until min(h, ceil(max(ay, by) + r).toInt())) {
            for (x in max(0, floor(min(ax, bx) - r).toInt()) until min(w, ceil(max(ax, bx) + r).toInt())) {
                val cx = x + 0.5f - ax; val cy = y + 0.5f - ay
                val t = if (long == 0f) 0f else ((cx * dx + cy * dy) / long).coerceIn(0f, 1f)
                val away = hypot(cx - t * dx, cy - t * dy) / r
                val v = ((1f - away) / 0.3f).coerceIn(0f, 1f)
                val i = y * w + x
                if (v > cover[i]) cover[i] = v
            }
        }
    }

    /** The brushes for light and colour. */
    fun paintColour(img: FloatImage, strokes: List<BrushStroke>, frame: Frame) {
        fun where(kind: BrushKind) = amounts(strokes, kind, frame, img.width, img.height)
        where(BrushKind.CONTRAST)?.let { ImageFilters.localContrast(img, it) }
        where(BrushKind.BRIGHTNESS)?.let { m -> partly(img, m) { a -> ImageFilters.adjust(this, a, 0f, 0f) } }
        where(BrushKind.SATURATION)?.let { m -> partly(img, m) { a -> ImageFilters.adjust(this, 0f, 0f, a) } }
        where(BrushKind.WARMTH)?.let { m -> partly(img, m) { a -> ImageFilters.colourShift(this, a, 0f, 0f) } }
        where(BrushKind.HUE)?.let { m -> partly(img, m) { a -> ImageFilters.colourShift(this, 0f, 0f, a * 180f) } }
    }

    /** The brushes that soften or sharpen, [perStitch] being how many pixels one stitch covers. */
    fun paintDetail(img: FloatImage, strokes: List<BrushStroke>, frame: Frame, perStitch: Float) {
        amounts(strokes, BrushKind.BLUR, frame, img.width, img.height)?.let { m ->
            val most = m.max()
            ImageFilters.blend(img, ImageFilters.blur(img.copy(), max(1, (most * 3f * perStitch).roundToInt())), FloatArray(m.size) { min(1f, m[it] / most) })
        }
        amounts(strokes, BrushKind.SHARPEN, frame, img.width, img.height)?.let { m ->
            val soft = ImageFilters.blur(img.copy(), max(1, perStitch.roundToInt()))
            // Away from the blurred picture instead of towards it.
            ImageFilters.sharpenFrom(img, soft, m)
        }
    }

    /** Runs a filter that looks at one pixel at a time with a strength of its own for each pixel. */
    private fun partly(img: FloatImage, amounts: FloatArray, filter: FloatImage.(Float) -> Unit) {
        val one = FloatImage(1, 1, FloatArray(1), FloatArray(1), FloatArray(1), FloatArray(1))
        for (i in amounts.indices) {
            val a = amounts[i]
            if (abs(a) <= 0.004f) continue
            one.r[0] = img.r[i]; one.g[0] = img.g[i]; one.b[0] = img.b[i]
            one.filter(a)
            img.r[i] = one.r[0]; img.g[i] = one.g[0]; img.b[i] = one.b[0]
        }
    }

    /**
     * The merge brush: in each painted place, threads that look alike become the one used most there.
     * How different they may be grows with the brush's strength; the rest of the pattern keeps its threads.
     */
    fun mergeThreads(grid: ColouredGrid, w: Int, h: Int, strokes: List<BrushStroke>, frame: Frame) {
        val amount = amounts(strokes, BrushKind.MERGE, frame, w, h) ?: return
        val cells = grid.cells
        val labs = grid.palette.map { ColorMath.toLab(it.rgb) }
        val seen = BooleanArray(cells.size)
        val stack = IntArray(cells.size)
        fun painted(i: Int) = cells[i] >= 0 && amount[i] >= 0.05f
        for (start in cells.indices) {
            if (seen[start] || !painted(start)) continue
            val place = ArrayList<Int>()
            var sp = 0
            stack[sp++] = start; seen[start] = true
            while (sp > 0) {
                val i = stack[--sp]; place += i
                val x = i % w; val y = i / w
                fun push(j: Int) { if (!seen[j] && painted(j)) { seen[j] = true; stack[sp++] = j } }
                if (x > 0) push(i - 1)
                if (x < w - 1) push(i + 1)
                if (y > 0) push(i - w)
                if (y < h - 1) push(i + w)
            }
            val alike = 4.0 + place.maxOf { amount[it] } * 36.0
            val count = IntArray(labs.size)
            for (i in place) count[cells[i]]++
            // From the thread used most to the one used least: join the closest one that stays, or stay.
            val stays = ArrayList<Int>()
            val into = IntArray(labs.size) { it }
            for (t in count.indices.filter { count[it] > 0 }.sortedByDescending { count[it] }) {
                val close = stays.minByOrNull { ColorMath.deltaE2000(labs[t], labs[it]) }
                if (close != null && ColorMath.deltaE2000(labs[t], labs[close]) <= alike) into[t] = close else stays += t
            }
            for (i in place) cells[i] = into[cells[i]]
        }
    }
}
