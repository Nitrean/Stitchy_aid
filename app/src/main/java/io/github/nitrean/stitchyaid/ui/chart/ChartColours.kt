package io.github.nitrean.stitchyaid.ui.chart

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.SymbolMask
import io.github.nitrean.stitchyaid.core.progress.ColorProgress
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.SwitchRow
import io.github.nitrean.stitchyaid.ui.theme.edge
import kotlin.math.min

/**
 * Every colour in one row to swipe along, always on screen on a phone: tap one to light up its
 * stitches and hide the rest, tap it again (or All) to see everything.
 */
@Composable
internal fun ColourStrip(session: ChartSession, modifier: Modifier = Modifier) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val palette = session.project.pattern.palette
    // Finished colours go to the end, so the ones to stitch are in reach.
    val rows = session.tracker.colorProgress().filter { it.total > 0 }.sortedBy { it.isFinished }
    val state = rememberLazyListState()
    LaunchedEffect(session.highlight) {
        val at = rows.indexOfFirst { it.color == session.highlight }
        if (at >= 0) state.animateScrollToItem(at)
    }
    Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StripItem(session.highlight < 0, "Show all colours", { session.highlight = -1 }, Modifier.fillMaxHeight()) {
            Icon(Icons.Filled.Palette, contentDescription = null, modifier = Modifier.size(40.dp))
            Text("All", style = MaterialTheme.typography.labelMedium)
        }
        LazyRow(Modifier.weight(1f).height(stripHeight()), state = state, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(rows, key = { it.color }) { cp ->
                val e = palette[cp.color]
                val on = session.highlight == cp.color
                StripItem(on, "${e.thread.label} ${e.thread.name}, ${cp.remaining} left", { session.highlight = if (on) -1 else cp.color }, Modifier.fillMaxHeight()) {
                    Swatch(e.thread.rgb, e.symbol, 40, e.symbolMask)
                    Text(e.thread.code, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    Text(if (cp.isFinished) "✓" else "${cp.remaining} left", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
        }
    }
}

/** Room for the swatch and two lines of words. */
@Composable
private fun stripHeight() = 58.dp + with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() + MaterialTheme.typography.bodySmall.lineHeight.toDp() }

@Composable
private fun StripItem(on: Boolean, says: String, onClick: () -> Unit, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        border = edge(),
        modifier = modifier.semantics { contentDescription = says; selected = on },
    ) {
        Column(Modifier.widthIn(min = 68.dp).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, content = content)
    }
}

/** The whole colour list with names and a search box. Tap one to show only that colour on the chart. */
@Composable
internal fun ColourPane(vm: AppViewModel, session: ChartSession, modifier: Modifier, onPicked: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val pattern = session.project.pattern
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase().removePrefix("dmc").trim()
    val rows = session.tracker.colorProgress().filter { it.total > 0 && !(session.hideFinished && it.isFinished) }
        .filter { cp ->
            val e = pattern.palette[cp.color]
            q.isEmpty() || e.symbol.lowercase() == q || e.thread.code.lowercase().startsWith(q) || e.thread.name.lowercase().contains(q)
        }
        // Colours still to do first.
        .sortedBy { it.isFinished }
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (session.highlight >= 0) item { LabelButton("Show all colours", Icons.Filled.Palette, { session.highlight = -1; onPicked() }, modifier = Modifier.fillMaxWidth()) }
        if (pattern.palette.size > 6) item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(30) },
                singleLine = true,
                label = { Text("Number, name or symbol") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                textStyle = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        items(rows, key = { it.color }) { cp ->
            ColourRow(session, cp, on = session.highlight == cp.color) {
                session.highlight = if (session.highlight == cp.color) -1 else cp.color
                onPicked()
            }
        }
        if (rows.isEmpty() && q.isEmpty() && !session.hideFinished) item { Text("This pattern only has outlines.", style = MaterialTheme.typography.bodyLarge) }
        item { SwitchRow("Hide finished colours", null, session.hideFinished, { session.hideFinished = it }) }
        item { LabelButton("Threads to buy and have", Icons.Filled.Inventory2, { vm.nav.openLibrary(session.project.id) }, outlined = true, modifier = Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun ColourRow(session: ChartSession, cp: ColorProgress, on: Boolean, onClick: () -> Unit) {
    val entry = session.project.pattern.palette[cp.color]
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        border = edge(),
        modifier = Modifier.fillMaxWidth().semantics { selected = on },
    ) {
        Row(Modifier.heightIn(min = 68.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Swatch(entry.thread.rgb, entry.symbol, 48, entry.symbolMask)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.thread.label, style = MaterialTheme.typography.titleSmall)
                Text(entry.thread.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                Text(if (cp.isFinished) "Finished ✓" else "${cp.remaining} left, ${skeinsText(session, cp)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A colour square with the chart symbol on it, as it appears on the chart. */
@Composable
fun Swatch(rgb: Int, symbol: String, sizeDp: Int, mask: String = "") {
    val dark = ColorMath.luminance(rgb) < 0.35
    val ink = if (dark) Color.White else Color.Black
    // The designer's own symbol when it was copied from the chart, so the key matches the paper.
    val picture = androidx.compose.runtime.remember(mask) {
        SymbolMask.decode(mask)?.let { bytes ->
            val n = SymbolMask.SIZE
            Bitmap.createBitmap(IntArray(n * n) { (bytes[it].toInt() and 0xFF) shl 24 }, n, n, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
    Box(
        Modifier
            .size(sizeDp.dp)
            .background(Color(0xFF000000.toInt() or rgb), RoundedCornerShape(8.dp))
            .border(1.5.dp, Color(0xFF333333), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) {
            Image(
                picture,
                contentDescription = "Symbol $symbol",
                colorFilter = ColorFilter.tint(ink),
                modifier = Modifier.size((sizeDp * 0.8f).dp),
            )
        } else {
            Text(symbol, color = ink, fontSize = (sizeDp * 0.5f).sp, fontWeight = FontWeight.Bold)
        }
    }
}


internal fun skeinsText(session: ChartSession, cp: ColorProgress): String {
    // The Threads screen's figure for this colour, so the two always agree.
    val n = session.threadNeeds.firstOrNull { it.color == cp.color }?.skeinsLeft ?: 0
    return if (n == 1) "about 1 skein" else "about $n skeins"
}
