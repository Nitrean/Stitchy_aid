package io.github.nitrean.stitchyaid.ui.edit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.nitrean.stitchyaid.core.edit.PatternEditor
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.threads.FabricCalculator
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.chart.ChartCanvas
import io.github.nitrean.stitchyaid.ui.chart.ChartViewport
import io.github.nitrean.stitchyaid.ui.chart.Swatch
import io.github.nitrean.stitchyaid.ui.chart.icon
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.ConfirmDialog
import io.github.nitrean.stitchyaid.ui.common.ControlButton
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.PageTabs
import io.github.nitrean.stitchyaid.ui.common.PickRow
import io.github.nitrean.stitchyaid.ui.common.PictureAndPanel
import kotlin.math.max
import kotlin.math.min

/**
 * Fix or recolour: put right a pattern that was read wrongly (a colour, a symbol read twice,
 * a row repeated where pages overlap, a stray square), or swap threads. Not for designing:
 * there is no blank canvas, only the pattern as it came in.
 */
@Composable
fun EditScreen(vm: AppViewModel, session: EditSession) {
    AppScaffold(title = "Fix or recolour", onBack = vm.nav::back, subtitle = session.project.pattern.title) {
        PictureAndPanel(
            picture = { EditChart(vm, session, it) },
            panel = { Tools(vm, session, it) },
            panelLeft = vm.settings.panelLeft,
        )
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
            Surface(
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
            ) {
                Text(hint(session), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }
}

private fun hint(session: EditSession): String {
    val pal = session.project.pattern.palette
    return when (session.tool) {
        EditTool.MOVE -> "Pick a tool to change squares"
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
private fun Tools(vm: AppViewModel, session: EditSession, modifier: Modifier) {
    val p = session.project.pattern
    var changing by remember { mutableIntStateOf(-1) }
    var adding by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The tools in use all the time, always in the same place.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ControlButton("Undo", Icons.AutoMirrored.Filled.Undo, Modifier.weight(1f), enabled = session.canUndo) { vm.editing.undo() }
            for ((tool, icon) in listOf(EditTool.MOVE to Icons.Filled.OpenWith, EditTool.PAINT to Icons.Filled.Brush, EditTool.PICK to Icons.Filled.Colorize, EditTool.ERASE to Icons.Outlined.CleaningServices)) {
                val name = when (tool) { EditTool.MOVE -> "Move"; EditTool.PAINT -> "Paint"; EditTool.PICK -> "Pick"; else -> "Clear" }
                ControlButton(name, icon, Modifier.weight(1f), on = session.tool == tool) { session.tool = tool }
            }
        }
        PageTabs(listOf("Colours", "Rows", "Pattern"), tab, { tab = it })
        key(tab) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (tab) {
                    0 -> Colours(session, { changing = it }) { adding = true }
                    1 -> RowsAndColumns(session)
                    else -> WholePattern(vm, session)
                }
            }
        }
    }
    if (changing in p.palette.indices) ColourDialog(vm, session, changing) { changing = -1 }
    if (adding) ThreadPicker("Add a colour", onPick = { t -> vm.editing.change { pr, now -> PatternEditor.addColour(pr, t, now) }; adding = false; session.colour = session.project.pattern.palette.lastIndex; session.tool = EditTool.PAINT }) { adding = false }
}

/** Tap a colour to paint with it; Change swaps the thread. */
@Composable
private fun Colours(session: EditSession, onChange: (Int) -> Unit, onAdd: () -> Unit) {
    val p = session.project.pattern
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
                Text("${e.thread.label}  ${e.thread.name}", style = MaterialTheme.typography.titleSmall)
                Text("${counts.getOrElse(i) { 0 }} stitches", style = MaterialTheme.typography.bodyMedium)
            }
            LabelButton("Change", null, { onChange(i) }, outlined = true)
        }
    }
    LabelButton("Add a colour", Icons.Filled.Add, { onAdd() }, outlined = true)
}

/** For rows and columns repeated where pages overlap, or missing ones. */
@Composable
private fun RowsAndColumns(session: EditSession) {
    val p = session.project.pattern
    Text("${p.width} × ${p.height} squares. Take out a row or column that was read twice, or add one that is missing.", style = MaterialTheme.typography.bodyLarge)
    PickRow(
        listOf(EditTool.REMOVE_ROW, EditTool.REMOVE_COLUMN, EditTool.ADD_ROW, EditTool.ADD_COLUMN), session.tool, { it.label }, { session.tool = it },
        icon = { if (it == EditTool.REMOVE_ROW || it == EditTool.ADD_ROW) Icons.Filled.TableRows else Icons.Filled.ViewColumn },
    )
}

@Composable
private fun WholePattern(vm: AppViewModel, session: EditSession) {
    val p = session.project.pattern
    var title by remember(session.project.id) { mutableStateOf(p.title) }
    OutlinedTextField(
        value = title, onValueChange = { title = it.take(80) }, label = { Text("Name") }, singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth(),
    )
    LabelButton("Save the name", null, { vm.editing.change { pr, now -> PatternEditor.rename(pr, title, now) } }, outlined = true, enabled = title.isNotBlank() && title != p.title)
    Text("Fabric count", style = MaterialTheme.typography.titleSmall)
    PickRow(FabricCalculator.COUNTS, p.fabricCount, { "$it" }, { n -> vm.editing.change { pr, now -> PatternEditor.setFabricCount(pr, n, now) } })
    Text("Mirror (your progress turns with it)", style = MaterialTheme.typography.titleSmall)
    LabelButton("Left to right", Icons.Filled.Flip, { vm.editing.change { pr, now -> PatternEditor.mirror(pr, leftRight = true, now = now) } }, outlined = true, modifier = Modifier.fillMaxWidth())
    LabelButton("Upside down", Icons.Filled.Flip, { vm.editing.change { pr, now -> PatternEditor.mirror(pr, leftRight = false, now = now) } }, outlined = true, modifier = Modifier.fillMaxWidth())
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
    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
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
                PickRow((1..6).toList(), e.strands, { "$it" }, { n -> vm.editing.change { pr, now -> PatternEditor.setStrands(pr, index, n, now) } })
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
    val found = remember(query) { ThreadCatalog.DMC.search(query) }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(
                    value = query, onValueChange = { query = it.take(30) }, singleLine = true,
                    label = { Text("DMC number or name") }, textStyle = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
