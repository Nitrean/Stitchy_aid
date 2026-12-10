package io.github.nitrean.stitchyaid.core.threads

import kotlin.math.ceil

/**
 * How big a finished piece is, and how much fabric to cut, from the pattern's size in stitches,
 * the fabric's count and the margin wanted round it (for framing).
 */
object FabricCalculator {
    /** Sizes in centimetres and inches, rounded up a little so the fabric is never too small. */
    data class Size(val designCmW: Double, val designCmH: Double, val fabricCmW: Double, val fabricCmH: Double) {
        val designInW: Double get() = designCmW / CM_PER_INCH
        val designInH: Double get() = designCmH / CM_PER_INCH
        val fabricInW: Double get() = fabricCmW / CM_PER_INCH
        val fabricInH: Double get() = fabricCmH / CM_PER_INCH
    }

    const val CM_PER_INCH = 2.54

    /** The fabric counts offered everywhere a count is picked (Aida 11–18, evenweave and linen 20–40). */
    val COUNTS = listOf(11, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40)

    /**
     * [count] is threads (or holes) per inch. On evenweave and linen stitched [overTwo], each stitch
     * covers two threads, so 28-count over two gives the same size as 14-count Aida.
     */
    fun size(stitchesW: Int, stitchesH: Int, count: Int, overTwo: Boolean, marginCm: Double): Size {
        val perInch = if (overTwo) count / 2.0 else count.toDouble()
        val w = stitchesW / perInch * CM_PER_INCH
        val h = stitchesH / perInch * CM_PER_INCH
        fun up(v: Double) = ceil(v * 2) / 2 // to the next half centimetre
        return Size(up(w), up(h), up(w + 2 * marginCm), up(h + 2 * marginCm))
    }
}
