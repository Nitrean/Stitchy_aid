package io.github.nitrean.stitchyaid.ui.edit

import androidx.compose.foundation.BorderStroke
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.edit.PatternEditor
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.edit.EditSession

import io.github.nitrean.stitchyaid.ui.chart.ChartCanvas
import io.github.nitrean.stitchyaid.ui.chart.ChartViewport
import io.github.nitrean.stitchyaid.ui.chart.ControlButton
import io.github.nitrean.stitchyaid.ui.chart.Swatch
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.ConfirmDialog
import io.github.nitrean.stitchyaid.ui.common.Fold
import io.github.nitrean.stitchyaid.ui.common.LabelButton

/**
 * Fix or recolour: put right a pattern that was read wrongly (a colour, a symbol read twice,
 * a row repeated where pages overlap, a stray square), or swap threads. Not for designing:
 * there is no blank canvas, only the pattern as it came in.
 */
@Composable
fun EditScreen(vm: AppViewModel, session: EditSession) {
    AppScaffold(title = "Fix or recolour", onBack = vm.nav::back, onHome = null) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= Sizes.Medium
            val panelWidth = if (maxWidth >= Sizes.Expanded) 400.dp else 340.dp
            val toolsHeight = minOf(420.dp, maxHeight * 0.45f)
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    EditChart(vm, session, Modifier.weight(1f).fillMaxHeight())
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Tools(vm, session, Modifier.width(panelWidth).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    EditChart(vm, session, Modifier.weight(1f).fillMaxWidth())
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    // As in the Stitcher: the chart keeps at least 55 % of the height; the tools below scroll.
                    Tools(vm, session, Modifier.fillMaxWidth().heightIn(max = toolsHeight))
                }
            }
        }
    }
    session.confirm?.let { (tool, n) ->
        val what = when (tool) {
            EditTool.REMOVE_ROW -> "Remove row ${n + 1}?" to "Every stitch in row ${n + 1} is removed and the rows below move up. Use this for a row repeated where two pages overlap."
            EditTool.REMOVE_COLUMN -> "Remove column ${n + 1}?" to "Every stitch in column ${n + 1} is removed and the columns to the right move left. Use this for a column repeated where two pages overlap."
            EditTool.ADD_ROW -> "Add a row above row ${n + 1}?" to "An empty row is added; paint its squares afterwards."
            else -> "Add a column left of column ${n + 1}?" to "An empty column is added; paint its squares afterwards."
        }
        ConfirmDialog(
            title = what.first, text = what.second + " Undo takes it back.",
            confirmText = if (tool == EditTool.REMOVE_ROW || tool == EditTool.REMOVE_COLUMN) "Remove" else "Add",
            cancelText = "Cancel",
            onConfirm = vm.editing::confirm,
            onCancel = { session.confirm = null },
        )
    }
}

@Composable
private fun EditChart(vm: AppViewModel, session: EditSession, modifier: Modifier) {
    val p = session.project.pattern
    val density = LocalDensity.current.density
    // A new grid size (a row or column removed or added) needs a fresh view of the chart.
    key(p.width, p.height) {
        val viewport = remember { ChartViewport(p.width, p.height, density) }
        val chart = session.chart
        Box(modifier) {
            ChartCanvas(
                chart, viewport,
                onTap = { x, y, _ -> vm.editing.tap(x, y) },
                onViewChanged = {},
                onRotate = {},
                modifier = Modifier.fillMaxSize(),
                swipe = session.tool == EditTool.PAINT || session.tool == EditTool.ERASE,
                onSwipe = vm.editing::swipe,
                showRecent = false,
            )
            androidx.compose.material3.Surface(
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
            ) {
                Text(hint(session), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }
}

private fun hint(session: EditSession): String {
    val pal = session.project.pattern.palette
    return when (session.tool) {
        EditTool.MOVE -> "Two fingers move and zoom. Pick a tool to change squares."
        EditTool.PAINT -> "Tap or swipe to paint with ${pal.getOrNull(session.colour)?.thread?.label ?: "a colour"}"
        EditTool.ERASE -> "Tap or swipe to clear squares"
        EditTool.PICK -> "Tap a square to paint with its colour"
        EditTool.REMOVE_ROW -> "Tap the row to remove"
        EditTool.REMOVE_COLUMN -> "Tap the column to remove"
        EditTool.ADD_ROW -> "Tap the row to add an empty row above"
        EditTool.ADD_COLUMN -> "Tap the column to add an empty column left of"
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun Tools(vm: AppViewModel, session: EditSession, modifier: Modifier) {
    val p = session.project.pattern
    var changing by remember { mutableIntStateOf(-1) }
    var adding by remember { mutableStateOf(false) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm.editing::undo, enabled = session.canUndo, modifier = Modifier.weight(1.3f).heightIn(min = 64.dp)) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Undo", style = MaterialTheme.typography.titleMedium)
            }
            ControlButton("Move", Icons.Filled.OpenWith, Modifier.weight(1f), highlighted = session.tool == EditTool.MOVE) { session.tool = EditTool.MOVE }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlButton("Paint", Icons.Filled.Brush, Modifier.weight(1f), highlighted = session.tool == EditTool.PAINT) { session.tool = EditTool.PAINT }
            ControlButton("Pick", Icons.Filled.Colorize, Modifier.weight(1f), highlighted = session.tool == EditTool.PICK) { session.tool = EditTool.PICK }
            ControlButton("Clear", Icons.Outlined.CleaningServices, Modifier.weight(1f), highlighted = session.tool == EditTool.ERASE) { session.tool = EditTool.ERASE }
        }
        Fold("Colours", Icons.Filled.Palette, value = "${p.palette.size} · tap one to paint, Change to recolour", startOpen = true) {
            val counts = remember(p) { p.stitchCounts() }
            for (i in p.palette.indices) {
                val e = p.palette[i]
                val selected = session.colour == i
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        .border(if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button, onClickLabel = "Paint with this colour") { session.colour = i; if (session.tool != EditTool.ERASE) session.tool = EditTool.PAINT }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Swatch(e.thread.rgb, e.symbol, 44, e.symbolMask)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${e.thread.label}  ${e.thread.name}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${counts.getOrElse(i) { 0 }} stitches · ${e.strands} strands", style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedButton(onClick = { changing = i }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Change", style = MaterialTheme.typography.labelLarge) }
                }
            }
            LabelButton("Add a colour", Icons.Filled.Add, { adding = true }, outlined = true)
        }
        Fold("Rows and columns", Icons.Filled.TableRows, value = "${p.width} × ${p.height}") {
            Text("For rows or columns repeated where pages overlap, or missing ones.", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in listOf(EditTool.REMOVE_ROW, EditTool.REMOVE_COLUMN, EditTool.ADD_ROW, EditTool.ADD_COLUMN)) {
                    FilterChip(
                        selected = session.tool == t,
                        onClick = { session.tool = t },
                        leadingIcon = { Icon(if (t == EditTool.REMOVE_ROW || t == EditTool.ADD_ROW) Icons.Filled.TableRows else Icons.Filled.ViewColumn, contentDescription = null) },
                        label = { Text(t.label, style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.heightIn(min = 56.dp),
                    )
                }
            }
        }
        Fold("Mirror", Icons.Filled.Flip, value = "Left to right, or upside down") {
            Text("For the other half of a mirrored design. Your progress turns with it.", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelButton("Left ↔ right", null, { vm.editing.change { pr, now -> PatternEditor.mirror(pr, leftRight = true, now = now) } }, outlined = true, modifier = Modifier.weight(1f))
                LabelButton("Upside down", null, { vm.editing.change { pr, now -> PatternEditor.mirror(pr, leftRight = false, now = now) } }, outlined = true, modifier = Modifier.weight(1f))
            }
        }
        Fold("Pattern", Icons.Filled.Info, value = "${p.title} · ${p.fabricCount}-count") {
            var title by remember(session.project.id) { mutableStateOf(p.title) }
            OutlinedTextField(
                value = title, onValueChange = { title = it.take(80) }, label = { Text("Name") }, singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth(),
            )
            LabelButton("Save the name", null, { vm.editing.change { pr, now -> PatternEditor.rename(pr, title, now) } }, outlined = true, enabled = title.isNotBlank() && title != p.title)
            Text("Fabric count", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in io.github.nitrean.stitchyaid.core.threads.FabricCalculator.COUNTS) {
                    FilterChip(
                        selected = p.fabricCount == n,
                        onClick = { vm.editing.change { pr, now -> PatternEditor.setFabricCount(pr, n, now) } },
                        label = { Text("$n", style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.heightIn(min = 56.dp),
                    )
                }
            }
        }
    }
    if (changing in p.palette.indices) ColourDialog(vm, session, changing) { changing = -1 }
    if (adding) ThreadPicker("Add a colour", onPick = { t -> vm.editing.change { pr, now -> PatternEditor.addColour(pr, t, now) }; adding = false; session.colour = session.project.pattern.palette.lastIndex; session.tool = EditTool.PAINT }) { adding = false }
}

/** Change one colour: another thread, another symbol, strands, or merge it into a colour it really is. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ColourDialog(vm: AppViewModel, session: EditSession, index: Int, onClose: () -> Unit) {
    val p = session.project.pattern
    val e = p.palette[index]
    var picking by remember { mutableStateOf(false) }
    var mergeInto by remember { mutableIntStateOf(-1) }
    var symbol by remember(index) { mutableStateOf(e.symbol) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        androidx.compose.material3.Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Swatch(e.thread.rgb, e.symbol, 56, e.symbolMask)
                    Spacer(Modifier.width(12.dp))
                    Text("${e.thread.label}  ${e.thread.name}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                }
                LabelButton("Use another thread", Icons.Filled.Palette, { picking = true }, outlined = false, modifier = Modifier.fillMaxWidth())
                Text("Symbol", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = symbol, onValueChange = { symbol = it.take(2) }, singleLine = true, textStyle = MaterialTheme.typography.headlineSmall, modifier = Modifier.width(110.dp))
                    OutlinedButton(
                        onClick = { vm.editing.change { pr, now -> PatternEditor.setSymbol(pr, index, symbol, now) } },
                        enabled = symbol.isNotBlank() && symbol != e.symbol,
                        modifier = Modifier.heightIn(min = 56.dp),
                    ) { Text("Use this symbol", style = MaterialTheme.typography.labelLarge) }
                }
                Text("Strands", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in 1..6) FilterChip(
                        selected = e.strands == n,
                        onClick = { vm.editing.change { pr, now -> PatternEditor.setStrands(pr, index, n, now) } },
                        label = { Text("$n", style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.heightIn(min = 56.dp),
                    )
                }
                if (p.palette.size > 1) {
                    Text("Same thread as another colour? Merge it into:", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (j in p.palette.indices) {
                            if (j == index) continue
                            val o = p.palette[j]
                            OutlinedButton(onClick = { mergeInto = j }, modifier = Modifier.heightIn(min = 56.dp)) {
                                Swatch(o.thread.rgb, o.symbol, 28, o.symbolMask)
                                Spacer(Modifier.width(6.dp))
                                Text(o.thread.label, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Done", style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
    if (picking) ThreadPicker("Use another thread", onPick = { t -> vm.editing.change { pr, now -> PatternEditor.recolour(pr, index, t, now) }; picking = false }) { picking = false }
    if (mergeInto >= 0) {
        val o = p.palette.getOrNull(mergeInto)
        if (o != null) ConfirmDialog(
            title = "Merge into ${o.thread.label}?",
            text = "Every ${e.thread.label} stitch becomes ${o.thread.label} (${o.symbol}), and ${e.thread.label} leaves the key. Your progress stays. Undo takes it back.",
            confirmText = "Merge",
            cancelText = "Cancel",
            onConfirm = { val target = mergeInto; mergeInto = -1; onClose(); vm.editing.change { pr, now -> PatternEditor.merge(pr, index, target, now) } },
            onCancel = { mergeInto = -1 },
        )
    }
}

/** Find a thread by its number or name. */
@Composable
fun ThreadPicker(title: String, onPick: (ThreadColor) -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = ThreadCatalog.DMC.threads
    val q = query.trim().lowercase().removePrefix("dmc").trim()
    val found = remember(q) {
        if (q.isEmpty()) all.take(40)
        else all.filter { it.code.lowercase() == q }.plus(all.filter { it.code.lowercase().startsWith(q) || it.name.lowercase().contains(q) }).distinct().take(40)
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        androidx.compose.material3.Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(
                    value = query, onValueChange = { query = it.take(30) }, singleLine = true,
                    label = { Text("DMC number or name") }, textStyle = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth(),
                )
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(found.size) { k ->
                        val t = found[k]
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).clickable { onPick(t) }.padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Swatch(t.rgb, "", 40)
                            Spacer(Modifier.width(12.dp))
                            Text("${t.label}  ${t.name}", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Cancel", style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}
