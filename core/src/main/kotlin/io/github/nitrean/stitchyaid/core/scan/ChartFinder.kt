package io.github.nitrean.stitchyaid.core.scan

import io.github.nitrean.stitchyaid.core.image.RgbImage
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Where the chart is on a page, and how sure the finder is (0..1, the share of the page it covers). */
data class FoundChart(val quad: Quad, val score: Float)

/**
 * Finds the chart on a photo or PDF page. A chart's grid lines join every square into one
 * big connected shape, while titles, the colour key and page numbers are small separate shapes.
 * So the chart is the biggest connected patch of "ink", and its corners are the corners of that patch.
 */
object ChartFinder {
    private const val WORK = 360

    fun find(img: RgbImage): FoundChart {
        val k = max(1, (max(img.width, img.height) + WORK - 1) / WORK)
        val w = img.width / k; val h = img.height / k
        if (w < 8 || h < 8) return FoundChart(Quad.inset(0.02f), 0f)

        // Ink map at low resolution. The darkest pixel of each block counts, so thin grid lines survive.
        val lum = IntArray(img.width * img.height) { luma(img.pixels[it]) }
        val paper = percentile(lum, 0.92)
        val ink = BooleanArray(w * h)
        for (by in 0 until h) for (bx in 0 until w) {
            var hit = false
            loop@ for (yy in by * k until by * k + k) for (xx in bx * k until bx * k + k) {
                val p = img.pixels[yy * img.width + xx]
                if (paper - lum[yy * img.width + xx] > 45 || chroma(p) > 60) { hit = true; break@loop }
            }
            ink[by * w + bx] = hit
        }
        val grown = dilate(ink, w, h)

        // Label connected shapes; prefer the biggest that doesn't run off the edge of the photo (a table edge).
        val label = IntArray(w * h) { -1 }
        val stack = IntArray(w * h)
        data class Blob(val count: Int, val touchesEdge: Boolean, val id: Int)
        val blobs = mutableListOf<Blob>()
        for (start in 0 until w * h) {
            if (!grown[start] || label[start] >= 0) continue
            val id = blobs.size
            var sp = 0; var count = 0; var edge = false
            label[start] = id; stack[sp++] = start
            while (sp > 0) {
                val i = stack[--sp]; count++
                val x = i % w; val y = i / w
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) edge = true
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (grown[j] && label[j] < 0) { label[j] = id; stack[sp++] = j }
                }
            }
            blobs += Blob(count, edge, id)
        }
        if (blobs.isEmpty()) return FoundChart(Quad.inset(0.02f), 0f)
        val biggest = blobs.maxBy { it.count }
        val inner = blobs.filter { !it.touchesEdge }.maxByOrNull { it.count }
        val pick = if (inner != null && inner.count > biggest.count * 0.25) inner else biggest

        // Corners: the shape's points furthest towards each corner of the page.
        var tl = Long.MAX_VALUE; var br = Long.MIN_VALUE; var tr = Long.MIN_VALUE; var bl = Long.MAX_VALUE
        var tli = 0; var bri = 0; var tri = 0; var bli = 0
        for (i in 0 until w * h) {
            if (label[i] != pick.id || !ink[i]) continue
            val x = i % w; val y = i / w
            val s = (x + y).toLong(); val d = (x - y).toLong()
            if (s < tl) { tl = s; tli = i }
            if (s > br) { br = s; bri = i }
            if (d > tr) { tr = d; tri = i }
            if (d < bl) { bl = d; bli = i }
        }
        fun pt(i: Int, right: Boolean, bottom: Boolean) = Pt(
            (((i % w) + if (right) 1f else 0f) / w).coerceIn(0f, 1f),
            (((i / w) + if (bottom) 1f else 0f) / h).coerceIn(0f, 1f),
        )
        val quad = Quad(pt(tli, false, false), pt(tri, true, false), pt(bri, true, true), pt(bli, false, true))
        return FoundChart(quad, pick.count.toFloat() / (w * h))
    }

    private fun dilate(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(m.size)
        for (y in 0 until h) for (x in 0 until w) {
            if (!m[y * w + x]) continue
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx; val ny = y + dy
                if (nx in 0 until w && ny in 0 until h) out[ny * w + nx] = true
            }
        }
        return out
    }

    internal fun luma(p: Int): Int = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000

    internal fun chroma(p: Int): Int {
        val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
        return max(r, max(g, b)) - min(r, min(g, b))
    }

    internal fun percentile(values: IntArray, q: Double): Int {
        val hist = IntArray(256)
        for (v in values) hist[v.coerceIn(0, 255)]++
        val target = (values.size * q).toLong()
        var acc = 0L
        for (i in 0 until 256) { acc += hist[i]; if (acc >= target) return i }
        return 255
    }
}

/**
 * Counts the squares across and down a straightened chart by looking for the grid lines:
 * thin dark lines repeat at a steady spacing, so the count with the strongest regular comb wins.
 */
object GridCounter {
    fun count(img: RgbImage): Pair<Int, Int> {
        val w = img.width; val h = img.height
        val lum = IntArray(w * h) { ChartFinder.luma(img.pixels[it]) }
        val cols = FloatArray(w); val rows = FloatArray(h)
        for (y in 0 until h) for (x in 0 until w) {
            val c = lum[y * w + x]
            if (x in 2 until w - 2) cols[x] += max(0f, (lum[y * w + x - 2] + lum[y * w + x + 2]) / 2f - c)
            if (y in 2 until h - 2) rows[y] += max(0f, (lum[(y - 2) * w + x] + lum[(y + 2) * w + x]) / 2f - c)
        }
        return best(cols) to best(rows)
    }

    /** The number of squares whose grid lines line up best with the dark lines in [profile]. */
    internal fun best(profile: FloatArray): Int {
        val n = profile.size
        val maxCount = max(1, n / 4)
        val mean = profile.average().toFloat()
        val scores = FloatArray(maxCount + 1)
        for (count in 2..maxCount) {
            val step = n.toFloat() / count
            var sum = 0f; var used = 0
            // Inner lines only: the outer border is always dark.
            for (i in 1 until count) {
                val x = (i * step).roundToInt()
                var m = 0f
                for (d in -1..1) { val j = x + d; if (j in 0 until n) m = max(m, profile[j]) }
                sum += m; used++
            }
            // Lines halfway between two squares must be light, or this is double the real count.
            var mid = 0f
            for (i in 0 until count) mid += profile[((i + 0.5f) * step).roundToInt().coerceIn(0, n - 1)]
            scores[count] = if (used == 0) 0f else sum / used - mid / count - mean * 0.1f
        }
        val top = scores.max()
        if (top <= 0f) return max(1, n / 10)
        // A comb of every second or tenth line also scores well; the finest comb that is nearly as strong is the real grid.
        for (count in maxCount downTo 2) if (scores[count] >= top * 0.8f) return count
        return scores.indices.maxBy { scores[it] }
    }
}
