package io.github.nitrean.stitchyaid.core.image

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.color.Lab
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Threads, and for every square the one it is stitched with ([Pattern.EMPTY] for none). */
class ColouredGrid(val palette: List<ThreadColor>, val cells: IntArray) {
    fun counts(): IntArray = IntArray(palette.size).also { n -> for (c in cells) if (c >= 0) n[c]++ }
}

/** Picks the real threads that together match a picture best, and gives one to every stitch. */
internal object ThreadChooser {

    fun choose(
        grid: FloatImage, empty: BooleanArray, most: Int, mergeSimilar: Float, blend: Boolean, catalog: ThreadCatalog, onlyThreads: Set<String>?,
    ): ColouredGrid {
        val n = grid.size
        val allowed = catalog.threads.indices.filter { onlyThreads == null || catalog.threads[it].code in onlyThreads }
        // Squares of nearly the same colour are handled together: a few thousand colours instead of every square.
        val binOf = IntArray(n) { -1 }
        val binIndex = HashMap<Int, Int>()
        val sums = ArrayList<DoubleArray>()
        for (i in 0 until n) {
            if (empty[i]) continue
            val l = ColorMath.toLab(rgbAt(grid, i))
            val key = ((l.l / 2).toInt() shl 16) or (((l.a + 128) / 3).toInt() shl 8) or ((l.b + 128) / 3).toInt()
            val b = binIndex.getOrPut(key) { sums += DoubleArray(4); sums.lastIndex }
            val s = sums[b]
            s[0] += l.l; s[1] += l.a; s[2] += l.b; s[3] += 1.0
            binOf[i] = b
        }
        if (sums.isEmpty() || allowed.isEmpty()) return ColouredGrid(emptyList(), IntArray(n) { Pattern.EMPTY })
        val bins = sums.map { Lab(it[0] / it[3], it[1] / it[3], it[2] / it[3]) }
        val weights = FloatArray(sums.size) { sums[it][3].toFloat() }

        // Find more colours than asked for, use the closest real thread for each, then let the least needed go.
        val centres = KMeans.cluster(bins.map { floatArrayOf(it.l.toFloat(), it.a.toFloat(), it.b.toFloat()) }, min(bins.size, most * 3 + 12), iterations = 8, weights = FloatArray(weights.size) { sqrt(weights[it]) })
        val found = centres.map { c -> catalog.nearestIndex(ColorMath.labToRgb(c[0].toDouble(), c[1].toDouble(), c[2].toDouble()), allowed) }.distinct()
        val kept = reduce(found.map { catalog.threads[it] }, bins, weights, most, 1.0 + mergeSimilar * 14.0)
        val labs = kept.map { ColorMath.toLab(it.rgb) }

        val cells = IntArray(n) { Pattern.EMPTY }
        if (blend) dither(grid, empty, kept, labs, cells)
        else {
            val threadOfBin = IntArray(bins.size) { b -> labs.indices.minBy { ColorMath.deltaE2000(bins[b], labs[it]) } }
            for (i in 0 until n) if (binOf[i] >= 0) cells[i] = threadOfBin[binOf[i]]
        }
        return ColouredGrid(kept, cells)
    }

    /** Merges threads closer than [closest], then drops those that matter least until [most] are left. */
    private fun reduce(threads: List<ThreadColor>, bins: List<Lab>, weights: FloatArray, most: Int, closest: Double): List<ThreadColor> {
        val labs = threads.map { ColorMath.toLab(it.rgb) }
        val count = DoubleArray(threads.size)
        for (b in bins.indices) count[labs.indices.minBy { ColorMath.deltaE2000(bins[b], labs[it]) }] += weights[b].toDouble()
        val apart = Array(threads.size) { a -> DoubleArray(threads.size) { b -> ColorMath.deltaE2000(labs[a], labs[b]) } }
        val left = threads.indices.filter { count[it] > 0 }.toMutableList()
        while (left.size > 1) {
            // What a thread is worth: how many stitches need it, and how far off they would be without it.
            // A small spot unlike anything else, such as an eye, outweighs one more shade of a big area.
            fun nearest(t: Int) = left.filter { it != t }.minBy { apart[t][it] }
            fun worth(t: Int) = count[t].pow(0.6) * apart[t][nearest(t)].pow(1.5)
            val tooClose = left.filter { apart[it][nearest(it)] < closest }
            val go = when {
                tooClose.isNotEmpty() -> tooClose.minBy { count[it] }
                left.size > most -> left.minBy { worth(it) }
                else -> break
            }
            count[nearest(go)] += count[go]
            left -= go
        }
        return left.map { threads[it] }
    }

    /** Floyd–Steinberg: what one stitch gets wrong, its neighbours make up for. */
    private fun dither(grid: FloatImage, empty: BooleanArray, palette: List<ThreadColor>, labs: List<Lab>, cells: IntArray) {
        val r = grid.r.copyOf(); val g = grid.g.copyOf(); val b = grid.b.copyOf()
        val w = grid.width; val h = grid.height
        val lab = labs.map { floatArrayOf(it.l.toFloat(), it.a.toFloat(), it.b.toFloat()) }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (empty[i]) continue
            val p = ColorMath.toLab(ColorMath.rgb(r[i].roundToInt(), g[i].roundToInt(), b[i].roundToInt()))
                .let { floatArrayOf(it.l.toFloat(), it.a.toFloat(), it.b.toFloat()) }
            val c = lab.indices.minBy { KMeans.d2(lab[it], p) }
            cells[i] = c
            val rgb = palette[c].rgb
            // A little less than the whole error, so it doesn't build up into stray stitches far away.
            val er = (r[i] - ColorMath.red(rgb)) * 0.85f; val eg = (g[i] - ColorMath.green(rgb)) * 0.85f; val eb = (b[i] - ColorMath.blue(rgb)) * 0.85f
            fun spread(xx: Int, yy: Int, f: Float) {
                if (xx !in 0 until w || yy !in 0 until h) return
                val j = yy * w + xx
                if (empty[j]) return
                r[j] += er * f; g[j] += eg * f; b[j] += eb * f
            }
            spread(x + 1, y, 7 / 16f); spread(x - 1, y + 1, 3 / 16f); spread(x, y + 1, 5 / 16f); spread(x + 1, y + 1, 1 / 16f)
        }
    }

    private fun rgbAt(img: FloatImage, i: Int) = ColorMath.rgb(img.r[i].roundToInt(), img.g[i].roundToInt(), img.b[i].roundToInt())
}
