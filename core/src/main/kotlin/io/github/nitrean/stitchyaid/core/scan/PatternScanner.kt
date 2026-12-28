package io.github.nitrean.stitchyaid.core.scan

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.PartialStitch
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Symbols
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.serialization.Serializable

/** How the chart shows its stitches. */
enum class ChartStyle(val label: String) {
    /** Coloured squares, often with a symbol on top. */
    COLOUR("Coloured squares"),
    /** Black symbols on white: each different symbol is a different thread. */
    SYMBOLS("Black and white symbols"),
}

/** One photo or PDF page and where the chart is on it. */
class Shot(val image: RgbImage, val quad: Quad)

@Serializable
data class ScanSettings(
    val across: Int = 0,
    val down: Int = 0,
    /** 0..0.45: how much of each square's edge to ignore, so grid lines don't colour the stitch. */
    val cellInset: Float = 0.22f,
    /** 0..1: how readily similar colours (or symbols) are treated as the same thread. */
    val merge: Float = 0.35f,
    /** Null means work it out from the chart. */
    val style: ChartStyle? = null,
    /** Only use threads from the PDF's colour key, when one was found. */
    val keyOnly: Boolean = true,
    /** Look for half, quarter and back stitches as well as full stitches. */
    val findShapes: Boolean = true,
)

class ScanResult(val pattern: Pattern, val style: ChartStyle, val usedKey: Boolean) {
    val halfAndQuarter: Int get() = pattern.partials.size
    val backstitches: Int get() = pattern.backstitches.size
}

/** Turns a straightened, colour-fixed chart picture into a stitchable pattern. */
object PatternScanner {
    /** Pixels per square when straightening, enough to see each symbol. */
    fun cellPixels(across: Int, down: Int): Int = (1800 / max(1, max(across, down))).coerceIn(6, 24)

    /** Straightens every shot to the same size and combines them. */
    fun straighten(shots: List<Shot>, w: Int, h: Int): RgbImage = Warp.median(shots.map { Warp.rectify(it.image, it.quad, w, h) })

    /** The shape of the chart in the first shot, as width over height in pixels. */
    fun aspect(shot: Shot): Float {
        val c = shot.quad.corners
        fun d(a: Pt, b: Pt) = hypot(((b.x - a.x) * shot.image.width).toDouble(), ((b.y - a.y) * shot.image.height).toDouble())
        val w = (d(c[0], c[1]) + d(c[3], c[2])) / 2
        val h = (d(c[0], c[3]) + d(c[1], c[2])) / 2
        return if (h <= 0) 1f else (w / h).toFloat()
    }

    /** Counts the squares across and down. */
    fun countSquares(shots: List<Shot>): Pair<Int, Int> {
        val a = aspect(shots[0])
        val side = 1400
        val w = if (a >= 1f) side else (side * a).roundToInt().coerceAtLeast(16)
        val h = if (a >= 1f) (side / a).roundToInt().coerceAtLeast(16) else side
        val (x, y) = GridCounter.count(straighten(shots.take(1), w, h))
        return x.coerceIn(1, 500) to y.coerceIn(1, 500)
    }

    /** The straightened chart with the grid drawn on, to check the count lines up. */
    fun withGrid(img: RgbImage, across: Int, down: Int, lineRgb: Int = 0x10B981, thickness: Int = 1): RgbImage {
        val px = img.pixels.copyOf()
        val sx = img.width.toFloat() / across; val sy = img.height.toFloat() / down
        val line = (0xFF shl 24) or lineRgb
        for (i in 0..across) {
            val x = (i * sx).roundToInt()
            val thick = if (i % 10 == 0) thickness * 2 else thickness
            for (t in -thick / 2 until thick - thick / 2) {
                val xx = (x + t).coerceIn(0, img.width - 1)
                for (y in 0 until img.height) px[y * img.width + xx] = line
            }
        }
        for (j in 0..down) {
            val y = (j * sy).roundToInt()
            val thick = if (j % 10 == 0) thickness * 2 else thickness
            for (t in -thick / 2 until thick - thick / 2) {
                val yy = (y + t).coerceIn(0, img.height - 1)
                for (x in 0 until img.width) px[yy * img.width + x] = line
            }
        }
        return RgbImage(img.width, img.height, px)
    }

    private class Cell(val rgb: Int, val luma: Int, val chroma: Int, val ink: Float, val sig: FloatArray)

    fun scan(
        img: RgbImage,
        s: ScanSettings,
        key: List<ThreadColor> = emptyList(),
        title: String = "Scanned pattern",
        catalog: ThreadCatalog = ThreadCatalog.DMC,
    ): ScanResult {
        val across = s.across.coerceAtLeast(1); val down = s.down.coerceAtLeast(1)
        val cells = Array(across * down) { i -> readCell(img, i % across, i / across, across, down, s.cellInset) }

        val style = s.style ?: guessStyle(cells)
        val useKey = s.keyOnly && key.isNotEmpty()
        val allowed: List<Int>? = if (useKey) key.mapNotNull { k -> catalog.threads.indexOfFirst { it.code == k.code }.takeIf { it >= 0 } } else null

        // Half, quarter and three-quarter stitches, and backstitch lines across empty squares.
        val shapes: Array<StitchShapes.CellShape?> = if (s.findShapes) {
            val paper = StitchShapes.paperLuma(img)
            val found = Array(cells.size) { i -> StitchShapes.cell(img, i % across, i / across, across, down, s.cellInset, paper, style == ChartStyle.SYMBOLS) }
            // When a large share of squares read as part stitches, the chart was misread: keep none.
            if (found.count { it != null } > cells.size * 0.3) arrayOfNulls(cells.size) else found
        } else arrayOfNulls(cells.size)
        val isShape = BooleanArray(cells.size) { shapes[it] != null }

        val groupOf = IntArray(cells.size) { -1 }
        val threads: MutableList<ThreadColor>
        val paletteOf: LinkedHashMap<Int, Int>
        val partThread: (Int, StitchShapes.Part) -> Int
        when (style) {
            ChartStyle.COLOUR -> {
                val stitched = cells.indices.filter { i -> val c = cells[i]; !isShape[i] && !(c.luma > 212 && c.chroma < 22 && c.ink < 0.06f) }
                val labs = cells.map { lab(it.rgb) }
                val threshold = 4f + s.merge * 22f
                val groups = cluster(stitched, { labs[it] }, threshold, minCount = max(2, stitched.size / 2000))
                val groupThread = groups.means.map { m -> catalog.nearestIndex(ColorMath.labToRgb(m[0].toDouble(), m[1].toDouble(), m[2].toDouble()), allowed) }
                val (t, m) = remap(groups, groupThread, groupOf, catalog)
                threads = t; paletteOf = m
                partThread = { _, part ->
                    val l = lab(part.rgb)
                    val g = groups.means.indices.minByOrNull { dist(l, groups.means[it]) }
                    if (g != null && dist(l, groups.means[g]) < threshold * 1.6f) groupThread[g] else catalog.nearestIndex(part.rgb, allowed)
                }
            }
            ChartStyle.SYMBOLS -> {
                val stitched = cells.indices.filter { !isShape[it] && cells[it].ink >= 0.04f }
                val groups = cluster(stitched, { cells[it].sig }, 0.12f + s.merge * 0.5f, minCount = max(2, stitched.size / 1500))
                // There's no way to read which symbol is which thread, so each symbol gets its own clear colour.
                val order = groups.counts.indices.sortedByDescending { groups.counts[it] }
                val pool = (if (useKey) key.map { it.code } else emptyList()) + DISTINCT.filter { c -> !useKey || key.none { it.code == c } }
                val groupThread = IntArray(groups.means.size)
                order.forEachIndexed { rank, g ->
                    val code = pool.getOrNull(rank) ?: DISTINCT[rank % DISTINCT.size]
                    groupThread[g] = catalog.threads.indexOfFirst { it.code == code }.coerceAtLeast(0)
                }
                val (t, m) = remap(groups, groupThread.toList(), groupOf, catalog)
                threads = t; paletteOf = m
                partThread = { cell, _ ->
                    val sig = cells[cell].sig
                    val g = groups.means.indices.minByOrNull { dist(sig, groups.means[it]) }
                    if (g != null) groupThread[g] else catalog.threads.indexOfFirst { it.code == DISTINCT[0] }.coerceAtLeast(0)
                }
            }
        }
        fun paletteIndex(threadIndex: Int): Int = paletteOf.getOrPut(threadIndex) { threads += catalog.threads[threadIndex]; threads.size - 1 }

        val partials = ArrayList<PartialStitch>()
        val lines = ArrayList<StitchShapes.Line>()
        for (i in cells.indices) {
            val shape = shapes[i] ?: continue
            for (part in shape.parts) partials += PartialStitch(i % across, i / across, part.kind, paletteIndex(partThread(i, part)))
            shape.diagonal?.let { lines += it }
        }
        if (s.findShapes) lines += StitchShapes.gridLines(img, across, down)
        val pieces = lines.map { l -> Backstitch(l.x1, l.y1, l.x2, l.y2, paletteIndex(catalog.nearestIndex(l.rgb, allowed))) }
        val backstitches = StitchShapes.join(pieces, { it.x1 }, { it.y1 }, { it.x2 }, { it.y2 }, { it.color }) { x1, y1, x2, y2, c -> Backstitch(x1, y1, x2, y2, c) }

        val symbols = Symbols.pick(threads.size)
        val pattern = Pattern(
            title = title,
            width = across,
            height = down,
            palette = threads.mapIndexed { i, t -> PaletteEntry(t, symbols[i]) },
            cells = groupOf,
            partials = partials,
            backstitches = backstitches,
            notes = if (style == ChartStyle.SYMBOLS) "Scanned from a black and white chart: each colour stands for one of the chart's symbols. Check them against the key." else "",
        )
        return ScanResult(pattern, style, useKey)
    }

    /** Turns cluster numbers into thread numbers, joining clusters that ended up on the same thread. */
    private fun remap(groups: Groups, groupThread: List<Int>, out: IntArray, catalog: ThreadCatalog): Pair<MutableList<ThreadColor>, LinkedHashMap<Int, Int>> {
        val used = LinkedHashMap<Int, Int>()
        val counts = HashMap<Int, Int>()
        for (g in groups.counts.indices) counts[groupThread[g]] = (counts[groupThread[g]] ?: 0) + groups.counts[g]
        // Most-used thread first, so the colour list reads sensibly.
        for (t in counts.keys.sortedByDescending { counts[it] }) used[t] = used.size
        for ((cell, g) in groups.assignment) out[cell] = used.getValue(groupThread[g])
        return used.keys.map { catalog.threads[it] }.toMutableList() to used
    }

    private class Groups(val means: List<FloatArray>, val counts: IntArray, val assignment: List<Pair<Int, Int>>)

    /** Groups similar values: anything closer than [threshold] to a group joins it, then each item settles in its nearest group. */
    private fun cluster(items: List<Int>, value: (Int) -> FloatArray, threshold: Float, minCount: Int): Groups {
        if (items.isEmpty()) return Groups(emptyList(), IntArray(0), emptyList())
        val ms = mutableListOf<FloatArray>(); val ns = mutableListOf<Int>()
        for (i in items) {
            val v = value(i)
            var best = -1; var bestD = Float.MAX_VALUE
            for (g in ms.indices) { val d = dist(v, ms[g]); if (d < bestD) { bestD = d; best = g } }
            if (best < 0 || (bestD >= threshold && ms.size < 120)) {
                ms += v.copyOf(); ns += 1
            } else {
                val n = ++ns[best]
                val m = ms[best]
                for (k in v.indices) m[k] += (v[k] - m[k]) / n
            }
        }
        var means: List<FloatArray> = ms
        // Tiny groups are usually smudges or a misread square: fold them into their nearest neighbour.
        val keep = means.indices.filter { ns[it] >= minCount }.ifEmpty { listOf(ns.indices.maxBy { ns[it] }) }
        means = keep.map { means[it] }
        val counts = IntArray(means.size)
        val sums2 = Array(means.size) { FloatArray(means[0].size) }
        val assignment = ArrayList<Pair<Int, Int>>(items.size)
        for (i in items) {
            val v = value(i)
            val g = means.indices.minBy { dist(v, means[it]) }
            counts[g]++; for (k in v.indices) sums2[g][k] += v[k]
            assignment += i to g
        }
        val finalMeans = means.indices.map { g -> if (counts[g] == 0) means[g] else FloatArray(means[g].size) { sums2[g][it] / counts[g] } }
        return Groups(finalMeans, counts, assignment)
    }

    private fun dist(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) { val d = a[i] - b[i]; s += d * d }
        return sqrt(s)
    }

    private fun guessStyle(cells: Array<Cell>): ChartStyle {
        val coloured = cells.count { it.chroma > 35 || (it.luma < 170 && it.ink < 0.5f) }
        val inked = cells.count { it.ink >= 0.04f }
        return if (coloured < cells.size * 0.05 && inked > cells.size * 0.05) ChartStyle.SYMBOLS else ChartStyle.COLOUR
    }

    private const val SIG = 4

    private fun readCell(img: RgbImage, cx: Int, cy: Int, across: Int, down: Int, inset: Float): Cell {
        val x0f = img.width.toFloat() * cx / across; val x1f = img.width.toFloat() * (cx + 1) / across
        val y0f = img.height.toFloat() * cy / down; val y1f = img.height.toFloat() * (cy + 1) / down
        val ins = inset.coerceIn(0f, 0.45f)
        val x0 = (x0f + (x1f - x0f) * ins).toInt(); val x1 = max(x0 + 1, (x1f - (x1f - x0f) * ins).roundToInt()).coerceAtMost(img.width)
        val y0 = (y0f + (y1f - y0f) * ins).toInt(); val y1 = max(y0 + 1, (y1f - (y1f - y0f) * ins).roundToInt()).coerceAtMost(img.height)
        val n = (x1 - x0) * (y1 - y0)
        val r = IntArray(n); val g = IntArray(n); val b = IntArray(n); val l = IntArray(n)
        var k = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val p = img.pixels[y * img.width + x]
            r[k] = (p shr 16) and 0xFF; g[k] = (p shr 8) and 0xFF; b[k] = p and 0xFF
            l[k] = (r[k] * 299 + g[k] * 587 + b[k] * 114) / 1000
            k++
        }
        val mr = median(r.copyOf()); val mg = median(g.copyOf()); val mb = median(b.copyOf()); val ml = median(l.copyOf())
        var dark = 0
        for (v in l) if (v < ml - 60) dark++
        val sig = symbolShape(img, x0f, x1f, y0f, y1f, ins * 0.5f, ml)
        val rgb = ColorMath.rgb(mr, mg, mb)
        return Cell(rgb, ml, max(mr, max(mg, mb)) - minOf(mr, mg, mb), dark.toFloat() / n, sig)
    }

    /**
     * The shape of a square's symbol as a few numbers: how much ink, how wide, how tall,
     * which way it leans, and a rough picture centred on the ink. These barely change
     * when the chart is a little out of line, so the same symbol always reads the same.
     */
    private fun symbolShape(img: RgbImage, x0f: Float, x1f: Float, y0f: Float, y1f: Float, ins: Float, paperLuma: Int): FloatArray {
        val x0 = (x0f + (x1f - x0f) * ins).toInt(); val x1 = max(x0 + 1, (x1f - (x1f - x0f) * ins).roundToInt()).coerceAtMost(img.width)
        val y0 = (y0f + (y1f - y0f) * ins).toInt(); val y1 = max(y0 + 1, (y1f - (y1f - y0f) * ins).roundToInt()).coerceAtMost(img.height)
        val w = (x1 - x0).toFloat(); val h = (y1 - y0).toFloat()
        var n = 0f; var sx = 0f; var sy = 0f
        val inkX = ArrayList<Int>(); val inkY = ArrayList<Int>()
        for (y in y0 until y1) for (x in x0 until x1) {
            val p = img.pixels[y * img.width + x]
            val l = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
            if (l < paperLuma - 60) { inkX += x - x0; inkY += y - y0; sx += x - x0; sy += y - y0; n++ }
        }
        val out = FloatArray(4 + SIG * SIG)
        if (n == 0f) return out
        val cx = sx / n; val cy = sy / n
        var m20 = 0f; var m02 = 0f; var m11 = 0f
        for (i in inkX.indices) {
            val dx = inkX[i] - cx; val dy = inkY[i] - cy
            m20 += dx * dx; m02 += dy * dy; m11 += dx * dy
        }
        m20 /= n; m02 /= n; m11 /= n
        out[0] = n / (w * h) * 4f
        out[1] = sqrt(m20) / w * 4f
        out[2] = sqrt(m02) / h * 4f
        out[3] = m11 / (sqrt(m20 * m02) + 1e-3f) * 1.5f
        for (i in inkX.indices) {
            val gx = (((inkX[i] - cx) / w + 0.5f) * SIG).toInt()
            val gy = (((inkY[i] - cy) / h + 0.5f) * SIG).toInt()
            if (gx in 0 until SIG && gy in 0 until SIG) out[4 + gy * SIG + gx] += 1f
        }
        val cellArea = w * h / (SIG * SIG)
        for (i in 4 until out.size) out[i] = out[i] / cellArea * 0.5f
        return out
    }

    private fun median(a: IntArray): Int { a.sort(); return a[a.size / 2] }

    private fun lab(rgb: Int): FloatArray { val l = ColorMath.toLab(rgb); return floatArrayOf(l.l.toFloat(), l.a.toFloat(), l.b.toFloat()) }

    /** Clearly different DMC colours, for charts that only have symbols. */
    private val DISTINCT = listOf("310", "666", "797", "699", "444", "947", "553", "3846", "3371", "818", "906", "602", "3865", "437", "3799", "996", "721", "209", "3812", "839", "321", "995", "307", "905", "3607", "740", "3766", "986", "415", "898")
}
