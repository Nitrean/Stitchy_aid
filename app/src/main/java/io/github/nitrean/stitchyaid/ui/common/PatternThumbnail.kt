package io.github.nitrean.stitchyaid.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.progress.CellSet

/** One pixel per stitch. Done stitches show in full colour; with [done] set, the rest are faded ([doneParts]: the same for part stitches). */
fun patternBitmap(p: Pattern, done: LongArray? = null, doneParts: LongArray? = null): Bitmap {
    val set = done?.let { CellSet(it) }
    val fabric = 0xFF000000.toInt() or p.fabricColor
    val px = IntArray(p.width * p.height) { i ->
        val c = p.cells[i]
        when {
            c < 0 -> fabric
            set == null || i in set -> 0xFF000000.toInt() or p.palette[c].thread.rgb
            else -> 0xFF000000.toInt() or ColorMath.tint(p.palette[c].thread.rgb, 0.6f)
        }
    }
    // Squares with only part stitches: the colour of the first, lighter for a half stitch that lets the fabric show.
    val partsDone = doneParts?.let { CellSet(it) }
    val seen = HashSet<Int>()
    p.partials.forEachIndexed { n, s ->
        val i = s.y * p.width + s.x
        if (i !in px.indices || p.cells[i] >= 0) return@forEachIndexed
        val alone = seen.add(i)
        if (!alone) { if (s.color == p.partials[n - 1].color) px[i] = 0xFF000000.toInt() or shade(p, s.color, done == null || partsDone?.contains(n) == true); return@forEachIndexed }
        val rgb = shade(p, s.color, done == null || partsDone?.contains(n) == true)
        fun mix(shift: Int) = (((rgb shr shift) and 0xFF) * 6 + ((p.fabricColor shr shift) and 0xFF) * 4) / 10
        px[i] = 0xFF000000.toInt() or ColorMath.rgb(mix(16), mix(8), mix(0))
    }
    val bmp = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888)
    bmp.setPixels(px, 0, p.width, 0, 0, p.width, p.height)
    return bmp
}

private fun shade(p: Pattern, color: Int, done: Boolean): Int = p.palette[color].thread.rgb.let { if (done) it else ColorMath.tint(it, 0.6f) }

/** A picture of a pattern on a quiet background, for tiles. */
@Composable
fun PatternThumbnail(p: Pattern, key: Any, done: LongArray? = null, doneParts: LongArray? = null, height: Dp = 160.dp) {
    val image = remember(key) { patternBitmap(p, done, doneParts).asImageBitmap() }
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            image,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.None,
            modifier = Modifier
                .padding(10.dp)
                .aspectRatio(p.width.toFloat() / p.height, matchHeightConstraintsFirst = true)
                .fillMaxSize(),
        )
    }
}
