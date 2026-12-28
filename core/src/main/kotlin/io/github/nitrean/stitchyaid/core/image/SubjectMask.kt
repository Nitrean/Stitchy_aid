package io.github.nitrean.stitchyaid.core.image

import io.github.nitrean.stitchyaid.core.color.ColorMath
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Separates the subject from the background. The person only draws a box
 * around the subject; the colours inside and outside the box decide, pixel by
 * pixel, what belongs to the subject. Returns 1 for subject, 0 for background,
 * with a soft edge in between.
 */
object SubjectMask {

    fun compute(img: FloatImage, box: NormRect, softness: Int = 2): FloatArray {
        val w = img.width; val h = img.height
        val b = box.normalized()
        val bx0 = (b.left * w).toInt().coerceIn(0, w - 1)
        val by0 = (b.top * h).toInt().coerceIn(0, h - 1)
        val bx1 = (b.right * w).toInt().coerceIn(bx0 + 1, w)
        val by1 = (b.bottom * h).toInt().coerceIn(by0 + 1, h)

        val lab = Array(img.size) { i ->
            val l = ColorMath.toLab(ColorMath.rgb(img.r[i].toInt(), img.g[i].toInt(), img.b[i].toInt()))
            floatArrayOf(l.l.toFloat(), l.a.toFloat(), l.b.toFloat())
        }

        // Background colours: everything outside the box, or a thin frame of the box if it fills the picture.
        val bgSamples = ArrayList<FloatArray>()
        val fgSamples = ArrayList<FloatArray>()
        val frameX = max(1, (bx1 - bx0) / 25); val frameY = max(1, (by1 - by0) / 25)
        val coreX0 = bx0 + (bx1 - bx0) / 4; val coreX1 = bx1 - (bx1 - bx0) / 4
        val coreY0 = by0 + (by1 - by0) / 4; val coreY1 = by1 - (by1 - by0) / 4
        val outsideCount = img.size - (bx1 - bx0) * (by1 - by0)
        val useFrame = outsideCount < img.size / 20
        for (y in 0 until h) for (x in 0 until w) {
            val inside = x in bx0 until bx1 && y in by0 until by1
            val i = y * w + x
            if (!inside) bgSamples += lab[i]
            else if (useFrame && (x < bx0 + frameX || x >= bx1 - frameX || y < by0 + frameY || y >= by1 - frameY)) bgSamples += lab[i]
            if (x in coreX0 until coreX1 && y in coreY0 until coreY1) fgSamples += lab[i]
        }
        if (bgSamples.isEmpty() || fgSamples.isEmpty()) return FloatArray(img.size) { 1f }

        val bg = KMeans.cluster(subsample(bgSamples), 6)
        val fg = KMeans.cluster(subsample(fgSamples), 6)

        var mask = BooleanArray(img.size)
        for (y in by0 until by1) for (x in bx0 until bx1) {
            val i = y * w + x
            val dF = fg.minOf { dist(it, lab[i]) }
            val dB = bg.minOf { dist(it, lab[i]) }
            // The middle of the box is most likely the subject, its corners the least.
            val fromMiddle = hypot((x - (bx0 + bx1) / 2f) / ((bx1 - bx0) / 2f), (y - (by0 + by1) / 2f) / ((by1 - by0) / 2f))
            mask[i] = dF <= dB * (1f + 3f * (1f - fromMiddle).coerceAtLeast(0f))
        }

        // Tidy up: majority vote smooths ragged edges, then keep the main shape and fill its holes.
        repeat(3) { mask = majority(mask, w, h, max(2, w / 100)) }
        mask = keepLargest(mask, w, h)
        mask = fillHoles(mask, w, h)

        val soft = FloatArray(img.size) { if (mask[it]) 1f else 0f }
        ImageFilters.blurChannel(soft, w, h, softness)
        return soft
    }

    private fun subsample(list: List<FloatArray>, max: Int = 3000): List<FloatArray> {
        if (list.size <= max) return list
        val step = list.size.toDouble() / max
        return List(max) { list[(it * step).toInt()] }
    }

    private fun dist(a: FloatArray, b: FloatArray): Float {
        val dl = a[0] - b[0]; val da = a[1] - b[1]; val db = a[2] - b[2]
        return dl * dl + da * da + db * db
    }

    private fun majority(m: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val out = BooleanArray(m.size)
        for (y in 0 until h) for (x in 0 until w) {
            var on = 0; var n = 0
            for (dy in -r..r) {
                val yy = y + dy
                if (yy !in 0 until h) continue
                for (dx in -r..r) {
                    val xx = x + dx
                    if (xx !in 0 until w) continue
                    n++
                    if (m[yy * w + xx]) on++
                }
            }
            out[y * w + x] = on * 2 > n
        }
        return out
    }

    /** Keeps the biggest connected subject area, plus any others at least a fifth as big. */
    private fun keepLargest(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val label = IntArray(m.size) { -1 }
        val sizes = ArrayList<Int>()
        val stack = IntArray(m.size)
        for (start in m.indices) {
            if (!m[start] || label[start] >= 0) continue
            val id = sizes.size
            var sp = 0; var count = 0
            stack[sp++] = start; label[start] = id
            while (sp > 0) {
                val i = stack[--sp]; count++
                val x = i % w; val y = i / w
                fun push(j: Int) { if (m[j] && label[j] < 0) { label[j] = id; stack[sp++] = j } }
                if (x > 0) push(i - 1)
                if (x < w - 1) push(i + 1)
                if (y > 0) push(i - w)
                if (y < h - 1) push(i + w)
            }
            sizes += count
        }
        if (sizes.isEmpty()) return m
        val biggest = sizes.max()
        return BooleanArray(m.size) { label[it] >= 0 && sizes[label[it]] * 5 >= biggest }
    }

    /** Background patches completely surrounded by the subject become subject. */
    private fun fillHoles(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val outside = BooleanArray(m.size)
        val stack = IntArray(m.size)
        var sp = 0
        fun seed(i: Int) { if (!m[i] && !outside[i]) { outside[i] = true; stack[sp++] = i } }
        for (x in 0 until w) { seed(x); seed((h - 1) * w + x) }
        for (y in 0 until h) { seed(y * w); seed(y * w + w - 1) }
        while (sp > 0) {
            val i = stack[--sp]
            val x = i % w; val y = i / w
            if (x > 0) seed(i - 1)
            if (x < w - 1) seed(i + 1)
            if (y > 0) seed(i - w)
            if (y < h - 1) seed(i + w)
        }
        return BooleanArray(m.size) { m[it] || !outside[it] }
    }
}

/** Plain k-means on 3-number colours (Lab), with a fixed start so results never jump around. */
object KMeans {
    fun cluster(points: List<FloatArray>, k: Int, iterations: Int = 10, weights: FloatArray? = null): List<FloatArray> {
        if (points.isEmpty()) return emptyList()
        val kk = min(k, points.size)
        // k-means++ style start, but deterministic: always take the point furthest from the chosen ones.
        val centers = ArrayList<FloatArray>()
        centers += mean(points, weights)
        val nearest = FloatArray(points.size) { Float.MAX_VALUE }
        while (centers.size < kk) {
            val c = centers.last()
            var bestI = 0; var bestD = -1f
            // Big areas count for more, but a small bright spot far from everything else still gets a colour.
            for (i in points.indices) {
                val d = d2(points[i], c)
                if (d < nearest[i]) nearest[i] = d
                val score = nearest[i] * sqrt(weights?.get(i) ?: 1f)
                if (score > bestD) { bestD = score; bestI = i }
            }
            if (bestD <= 0f) break
            centers += points[bestI].copyOf()
        }
        val assign = IntArray(points.size)
        repeat(iterations) {
            for (i in points.indices) {
                var best = 0; var bd = Float.MAX_VALUE
                for (c in centers.indices) { val d = d2(points[i], centers[c]); if (d < bd) { bd = d; best = c } }
                assign[i] = best
            }
            val sums = Array(centers.size) { DoubleArray(4) }
            for (i in points.indices) {
                val s = sums[assign[i]]; val p = points[i]; val wgt = (weights?.get(i) ?: 1f).toDouble()
                s[0] += p[0] * wgt; s[1] += p[1] * wgt; s[2] += p[2] * wgt; s[3] += wgt
            }
            for (c in centers.indices) {
                val s = sums[c]
                if (s[3] > 0) centers[c] = floatArrayOf((s[0] / s[3]).toFloat(), (s[1] / s[3]).toFloat(), (s[2] / s[3]).toFloat())
            }
        }
        return centers
    }

    private fun mean(points: List<FloatArray>, weights: FloatArray?): FloatArray {
        var a = 0.0; var b = 0.0; var c = 0.0; var t = 0.0
        points.forEachIndexed { i, p -> val w = (weights?.get(i) ?: 1f).toDouble(); a += p[0] * w; b += p[1] * w; c += p[2] * w; t += w }
        return floatArrayOf((a / t).toFloat(), (b / t).toFloat(), (c / t).toFloat())
    }

    fun d2(a: FloatArray, b: FloatArray): Float {
        val x = a[0] - b[0]; val y = a[1] - b[1]; val z = a[2] - b[2]
        return x * x + y * y + z * z
    }
}
