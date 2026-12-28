package io.github.nitrean.stitchyaid.core.threads

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import kotlin.math.atan2
import kotlin.math.hypot

/** Everyday colour names, for finding a thread by eye instead of by number. */
enum class ThreadFamily(val label: String) {
    RED("Red"), PINK("Pink"), ORANGE("Orange"), YELLOW("Yellow"), GREEN("Green"),
    BLUE("Blue"), PURPLE("Purple"), BROWN("Brown"), GREY("Grey, black and white");

    companion object {
        fun of(rgb: Int): ThreadFamily {
            val lab = ColorMath.toLab(rgb)
            val strength = hypot(lab.a, lab.b)
            val hue = (Math.toDegrees(atan2(lab.b, lab.a)) + 360) % 360
            return when {
                strength < 9 -> GREY
                hue in 105.0..200.0 -> GREEN
                hue in 200.0..287.0 -> BLUE
                hue in 287.0..345.0 -> PURPLE
                hue > 345 || hue < 20 -> if (lab.l < 45) RED else PINK
                hue < 45 -> if (lab.l > 65) PINK else if (strength < 35) BROWN else RED
                hue < 78 -> if (strength < 45 || lab.l < 50) BROWN else ORANGE
                else -> if (lab.l < 62) (if (hue > 95) GREEN else BROWN) else YELLOW
            }
        }

        /** The threads of one family, light to dark. */
        fun threads(family: ThreadFamily, catalog: ThreadCatalog = ThreadCatalog.DMC): List<ThreadColor> =
            catalog.threads.filter { of(it.rgb) == family }.sortedByDescending { ColorMath.toLab(it.rgb).l }
    }
}
