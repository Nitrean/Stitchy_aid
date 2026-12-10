package io.github.nitrean.stitchyaid.ui.chart

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.SymbolMask
import io.github.nitrean.stitchyaid.core.progress.ColorProgress
import io.github.nitrean.stitchyaid.ui.chart.ChartSession
import io.github.nitrean.stitchyaid.ui.common.LabelButton

/** Every colour in the pattern. Tap one to show only that colour on the chart. */
@Composable
internal fun ColourList(session: ChartSession, modifier: Modifier, onPicked: () -> Unit = {}) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val pattern = session.project.pattern
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase().removePrefix("dmc").trim()
    val rows = session.tracker.colorProgress().filter { it.total > 0 && !(session.hideFinished && it.isFinished) }
        .filter { cp ->
            val e = pattern.palette[cp.color]
            q.isEmpty() || e.symbol.lowercase() == q || e.thread.code.lowercase().startsWith(q) || e.thread.name.lowercase().contains(q)
        }
        // Colours still to do first, the one being stitched at the top.
        .sortedWith(compareByDescending<ColorProgress> { it.color == session.highlight }.thenBy { it.isFinished })
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (pattern.palette.size > 6) item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(30) },
                singleLine = true,
                label = { Text("Find a number, name or symbol") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                textStyle = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        items(rows, key = { it.color }) { cp ->
            ColourRow(session, cp, selected = session.highlight == cp.color) {
                session.highlight = if (session.highlight == cp.color) -1 else cp.color
                onPicked()
            }
        }
        if (rows.isEmpty() && q.isEmpty() && pattern.palette.isNotEmpty()) {
            item { Text("This pattern only has outlines.", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
internal fun ColourRow(session: ChartSession, cp: ColorProgress, selected: Boolean, onClick: () -> Unit) {
    val entry = session.project.pattern.palette[cp.color]
    val border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .border(border, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClickLabel = if (selected) "Show all colours" else "Show only this colour", onClick = onClick)
            .semantics { this.selected = selected }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Swatch(entry.thread.rgb, entry.symbol, 48, entry.symbolMask)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${entry.thread.label}  ${entry.thread.name}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2)
            Text(
                if (cp.isFinished) "Finished!" else "${cp.remaining} of ${cp.total} left · ${skeinsText(session, cp)}",
                style = MaterialTheme.typography.bodyMedium,
            )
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

/** The colour being stitched now: big and clear, with what's left of it. */
@Composable
internal fun CurrentColour(session: ChartSession) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val pattern = session.project.pattern
    val c = session.highlight
    Surface(
        color = if (c >= 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (c >= 0) {
                val entry = pattern.palette[c]
                val cp = session.tracker.colorProgress(c)
                Swatch(entry.thread.rgb, entry.symbol, 52, entry.symbolMask)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Stitching ${entry.thread.label}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (cp.isFinished) "${entry.thread.name}: finished!" else "${entry.thread.name}: ${cp.remaining} left",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                LabelButton("All", null, { session.highlight = -1 }, outlined = true)
            } else {
                Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    "Tap a colour to stitch it alone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
internal fun ColourListHeader(session: ChartSession) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text("Colours", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Row(
            Modifier.clickable(role = Role.Switch) { session.hideFinished = !session.hideFinished }.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Hide finished", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(8.dp))
            Switch(checked = session.hideFinished, onCheckedChange = { session.hideFinished = it })
        }
    }
}
