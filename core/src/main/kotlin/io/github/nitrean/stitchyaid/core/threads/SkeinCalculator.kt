package io.github.nitrean.stitchyaid.core.threads

import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * The one formula for how many skeins a number of stitches needs. Everything that shows skeins
 * (the Stitcher's colour list, Threads, a pattern's page) goes through [skeins], via [ThreadUsage].
 *
 * A full cross uses two diagonals on the front and roughly two cell sides on the back, about
 * 4.83 cell widths of thread per strand; backstitch about 2 cell widths per cell of line per
 * strand. A standard skein is 8 m of six strands, so 48 m of single strand. 25 % is added for
 * starting, ending and travelling.
 */
object SkeinCalculator {
    const val SKEIN_SINGLE_STRAND_CM = 8_00.0 * 6
    val THREAD_PER_STITCH = 2 * sqrt(2.0) + 2
    const val BACKSTITCH_PER_CELL = 2.0
    const val WASTE = 1.25

    /**
     * @param stitches full stitches (part stitches counted as half)
     * @param backstitchStrandCells backstitch length in cells, times its strands
     * @param fabricCount stitches per inch (14 for 14-count Aida)
     * @param strands strands used together for the cross stitches
     */
    fun skeins(stitches: Int, backstitchStrandCells: Double, fabricCount: Int, strands: Int): Int {
        val cell = 2.54 / fabricCount.coerceAtLeast(1)
        val cm = (stitches.coerceAtLeast(0) * THREAD_PER_STITCH * cell * strands + backstitchStrandCells * BACKSTITCH_PER_CELL * cell) * WASTE
        if (cm <= 0.0) return 0
        return ceil(cm / SKEIN_SINGLE_STRAND_CM).toInt().coerceAtLeast(1)
    }

    /** Full stitches only, as older callers counted them. */
    fun skeins(stitches: Int, fabricCount: Int, strands: Int): Int = skeins(stitches, 0.0, fabricCount, strands)
}
