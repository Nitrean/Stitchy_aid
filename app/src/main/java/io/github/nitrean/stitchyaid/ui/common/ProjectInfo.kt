package io.github.nitrean.stitchyaid.ui.common

import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.progress.CellSet

/** Plain-language facts about a project for lists and cards. */
object ProjectInfo {
    fun percentDone(p: Project): Int {
        val total = p.pattern.totalStitches
        if (total == 0) return 0
        val done = CellSet(p.doneCells).count()
        return (done * 100L / total).toInt().coerceIn(0, 100)
    }

    fun fractionDone(p: Project): Float = percentDone(p) / 100f

    /** Today as days since 1 January 1970 in local time, as the progress history counts days. */
    fun today(now: Long = System.currentTimeMillis()): Long = (now + java.util.TimeZone.getDefault().getOffset(now)) / 86_400_000L

    fun sizeText(p: Project): String {
        val colours = p.pattern.palette.size
        return "${p.pattern.width} × ${p.pattern.height} stitches, $colours ${if (colours == 1) "colour" else "colours"}"
    }
}
