package io.github.nitrean.stitchyaid.ui.common

import io.github.nitrean.stitchyaid.core.model.Project

/** Plain-language facts about a project for lists and cards. Figures come from ProjectSummary. */
object ProjectInfo {
    fun sizeText(p: Project): String {
        val colours = p.pattern.palette.size
        return "${p.pattern.width} × ${p.pattern.height} stitches, $colours ${if (colours == 1) "colour" else "colours"}"
    }
}
