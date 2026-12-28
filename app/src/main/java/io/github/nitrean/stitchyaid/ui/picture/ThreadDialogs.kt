package io.github.nitrean.stitchyaid.ui.picture

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.nitrean.stitchyaid.core.image.ColourEdit
import io.github.nitrean.stitchyaid.core.image.ColourEdits
import io.github.nitrean.stitchyaid.core.image.EditKind
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import io.github.nitrean.stitchyaid.core.threads.ThreadFamily
import io.github.nitrean.stitchyaid.ui.chart.Swatch
import io.github.nitrean.stitchyaid.ui.common.FitText
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.PickRow
import io.github.nitrean.stitchyaid.ui.common.SwitchRow
import io.github.nitrean.stitchyaid.ui.theme.roomy

/** Change one thread of the pattern, alone or with its lighter and darker shades. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ThreadChangeDialog(session: PictureSession, pattern: Pattern, index: Int, onClose: () -> Unit) {
    val palette = remember(pattern) { pattern.palette.map { it.thread } }
    val thread = palette[index]
    val shades = remember(pattern, index) { ColourEdits.shadesOf(palette, index) }
    var withShades by remember(index) { mutableStateOf(shades.size > 1) }
    var picking by remember { mutableStateOf(false) }
    fun apply(e: ColourEdit) { onClose(); session.edit(e) }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Swatch(thread.rgb, pattern.palette[index].symbol, 56)
                    Spacer(Modifier.width(12.dp))
                    Text("${thread.label}  ${thread.name}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                }
                if (shades.size > 1) {
                    SwitchRow("Change its shades too", null, withShades, { withShades = it }, help = "Lighter and darker ones move along, so the shading stays")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (i in if (withShades) shades else listOf(index)) Swatch(palette[i].rgb, "", 40)
                    }
                }
                LabelButton("Use another thread", Icons.Filled.Palette, { picking = true }, Modifier.fillMaxWidth())
                if (palette.size > 1) LabelButton("Leave this colour out", null, { apply(ColourEdit(EditKind.LEAVE_OUT, thread.code)) }, Modifier.fillMaxWidth(), outlined = true)
                LabelButton("Don't stitch this colour", null, { apply(ColourEdit(EditKind.UNSTITCHED, thread.code)) }, Modifier.fillMaxWidth(), outlined = true)
                LabelButton("Cancel", null, onClose, Modifier.fillMaxWidth(), outlined = true)
            }
        }
    }
    if (picking) ThreadChooserDialog(
        if (withShades && shades.size > 1) "New colour for ${shades.size} shades" else "Use another thread", thread.rgb,
        { t -> apply(ColourEdit(EditKind.SWAP, thread.code, t.code, withShades && shades.size > 1)) },
    ) { picking = false }
}

/** Every thread, found by eye (pick a colour, then a shade) or by its number or name. */
@Composable
internal fun ThreadChooserDialog(title: String, startAt: Int, onPick: (ThreadColor) -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var family by remember { mutableStateOf(ThreadFamily.of(startAt)) }
    val shown = remember(query, family) { if (query.isBlank()) ThreadFamily.threads(family) else ThreadCatalog.DMC.search(query) }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(72.dp.roomy()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it.take(30) }, singleLine = true,
                            label = { Text("DMC number or name") }, textStyle = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isBlank()) item(span = { GridItemSpan(maxLineSpan) }) { PickRow(ThreadFamily.entries, family, { it.label }, { family = it }) }
                    items(shown, key = { it.code }) { t ->
                        Column(
                            Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { onPick(t) }
                                .semantics { contentDescription = "${t.label} ${t.name}" }.heightIn(min = 72.dp).padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Swatch(t.rgb, "", 48)
                            FitText(t.code, MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                LabelButton("Cancel", null, onClose, Modifier.fillMaxWidth(), outlined = true)
            }
        }
    }
}
