package io.github.nitrean.stitchyaid.ui.chart

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy
import io.github.nitrean.stitchyaid.core.plan.StartPoint
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.ChartSession
import io.github.nitrean.stitchyaid.ui.theme.Sizes

/** A short name for each way of working, for buttons. */
val PlanStrategy.short: String
    get() = when (this) {
        PlanStrategy.BY_COLOUR -> "Colour"
        PlanStrategy.BY_AREA -> "Patch"
        PlanStrategy.BY_ROW -> "Row"
        PlanStrategy.BY_COLUMN -> "Column"
        PlanStrategy.BY_BLOCK -> "Block"
    }

val PlanStrategy.icon: ImageVector
    get() = when (this) {
        PlanStrategy.BY_COLOUR -> Icons.Filled.Palette
        PlanStrategy.BY_AREA -> Icons.Filled.FormatColorFill
        PlanStrategy.BY_ROW -> Icons.Filled.TableRows
        PlanStrategy.BY_COLUMN -> Icons.Filled.ViewColumn
        PlanStrategy.BY_BLOCK -> Icons.Filled.GridView
    }

/**
 * Shown the first time a pattern is opened: how would you like to stitch, and where
 * would you like to start? Two simple questions with big answers, then Start stitching.
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
fun StartGuide(vm: AppViewModel, session: ChartSession) {
    var strategy by remember { mutableStateOf(session.planSettings.strategy) }
    var start by remember { mutableStateOf(session.planSettings.start.takeIf { it != StartPoint.CHOSEN } ?: StartPoint.CENTRE) }
    fun chosen() = session.planSettings.copy(strategy = strategy, start = start)
    ModalBottomSheet(
        onDismissRequest = { vm.confirmStart(chosen()) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Let's get started", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(
                "Choose how you like to stitch. Needlework shows you what to do next, and you can change this at any time.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("How would you like to stitch?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 3) {
                for (st in PlanStrategy.entries) {
                    Choice(st.label, st.help, st.icon, selected = strategy == st, modifier = Modifier.weight(1f).widthIn(min = 200.dp)) { strategy = st }
                }
            }
            Text("Where would you like to start?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                StartPicker(start, Modifier.widthIn(max = 320.dp).weight(1f)) { start = it }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { vm.confirmStart(chosen()); session.pickingStart = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.TouchTarget),
                    ) {
                        Icon(Icons.Filled.TouchApp, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Tap a square on the chart", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = { vm.confirmStart(chosen()); vm.startAreaSelection() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.TouchTarget),
                    ) {
                        Icon(Icons.Filled.CropFree, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Mark a working area", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Button(onClick = { vm.confirmStart(chosen()) }, modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(top = 8.dp)) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(10.dp))
                Text("Start stitching", style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

/** One big answer to pick. */
@Composable
private fun Choice(title: String, text: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 120.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A little picture of the pattern with the four corners and the centre to tap. */
@Composable
fun StartPicker(selected: StartPoint, modifier: Modifier = Modifier, onPick: (StartPoint) -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.aspectRatio(1.2f),
    ) {
        Box(Modifier.padding(10.dp)) {
            StartSpot("Top left", selected == StartPoint.TOP_LEFT, Modifier.align(Alignment.TopStart)) { onPick(StartPoint.TOP_LEFT) }
            StartSpot("Top right", selected == StartPoint.TOP_RIGHT, Modifier.align(Alignment.TopEnd)) { onPick(StartPoint.TOP_RIGHT) }
            StartSpot("Centre", selected == StartPoint.CENTRE, Modifier.align(Alignment.Center)) { onPick(StartPoint.CENTRE) }
            StartSpot("Bottom left", selected == StartPoint.BOTTOM_LEFT, Modifier.align(Alignment.BottomStart)) { onPick(StartPoint.BOTTOM_LEFT) }
            StartSpot("Bottom right", selected == StartPoint.BOTTOM_RIGHT, Modifier.align(Alignment.BottomEnd)) { onPick(StartPoint.BOTTOM_RIGHT) }
        }
    }
}

@Composable
private fun StartSpot(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.widthIn(min = 88.dp).heightIn(min = 56.dp),
    ) {
        Box(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}

/** While picking a start square or marking the working area: what to tap now, and Cancel. */
@Composable
fun ToolBanner(vm: AppViewModel, session: ChartSession, modifier: Modifier) {
    val text = when {
        session.pickingStart -> "Tap the square where you want to start"
        session.areaCorner < 0 -> "Tap one corner of the area: a line, a column, a 10 × 10 block or any size"
        else -> "Now tap the opposite corner, or use the row, column or block of that square"
    }
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = MaterialTheme.shapes.large,
        shadowElevation = 6.dp,
        modifier = modifier.widthIn(max = 640.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (session.pickingStart) Icons.Filled.TouchApp else Icons.Filled.CropFree, contentDescription = null, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(14.dp))
                Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(14.dp))
                OutlinedButton(
                    onClick = vm::cancelChartTool,
                    modifier = Modifier.heightIn(min = 56.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.inverseOnSurface),
                ) { Text("Cancel", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.inverseOnSurface) }
            }
            if (session.selectingArea && session.areaCorner >= 0) {
                // Quick shapes from the square just tapped.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((label, kind) in listOf("This row" to "row", "This column" to "column", "10 × 10" to "block")) {
                        Button(onClick = { vm.areaPreset(kind) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** In the side panel: choose row, column, block, colour or patch, where to start, and the working area. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun WorkBy(vm: AppViewModel, session: ChartSession, showTitle: Boolean = true, onChosen: () -> Unit = {}) {
    val s = session.planSettings
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showTitle) Text("Work by", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (st in PlanStrategy.entries) {
                FilterChip(
                    selected = s.strategy == st,
                    onClick = {
                        vm.updatePlan(s.copy(strategy = st, focus = null, skipped = emptyList(), confirmed = true))
                        vm.settings.changeDefaultStrategy(st)
                        onChosen()
                    },
                    label = { Text(st.short, style = MaterialTheme.typography.labelLarge) },
                    leadingIcon = { Icon(st.icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
                    modifier = Modifier.heightIn(min = 52.dp),
                )
            }
        }
        val startText = when (s.start) {
            StartPoint.CHOSEN -> "the square you picked"
            else -> s.start.label.lowercase()
        }
        Text(
            "Starting from $startText" + if (s.hasArea) ", inside your working area." else ".",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.cancelChartTool(); session.pickingStart = true; onChosen() }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Text("Pick start", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            if (s.hasArea) {
                OutlinedButton(onClick = vm::clearArea, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Text("Whole pattern", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            } else {
                OutlinedButton(onClick = { vm.startAreaSelection(); onChosen() }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Text("Working area", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        if (s.hasArea) AreaThreads(vm, session)
    }
}

/**
 * Inside the working area: its threads, each with what's left, to pick one thread alone; where
 * each thread parks for the next area; and a button to move on to the next area.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun AreaThreads(vm: AppViewModel, session: ChartSession) {
    val pattern = session.project.pattern
    val parkAt = session.parking.associateBy { it.color }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Threads in this area", style = MaterialTheme.typography.titleSmall)
        Text(
            "Tap one to stitch only that thread here. When a thread is done in the area, park it at its P flag: that's its next stitch outside the area.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (ac in session.areaColours) {
                val entry = pattern.palette[ac.color]
                val spot = parkAt[ac.color]
                FilterChip(
                    selected = session.highlight == ac.color,
                    onClick = { session.highlight = if (session.highlight == ac.color) -1 else ac.color },
                    label = {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(entry.thread.label, style = MaterialTheme.typography.labelLarge)
                            Text(
                                when {
                                    ac.left == 0 && spot != null -> "Done here · park at row ${spot.y + 1}, col ${spot.x + 1}"
                                    ac.left == 0 -> "Done here · finish it off"
                                    else -> "${ac.left} left here"
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    },
                    leadingIcon = { Swatch(entry.thread.rgb, entry.symbol, 28, entry.symbolMask) },
                    modifier = Modifier.heightIn(min = 56.dp),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::nextArea, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Text("Next area", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            OutlinedButton(onClick = { session.showParking = !session.showParking }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Text(if (session.showParking) "Hide P flags" else "Show P flags", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** The working-area tool for the button rows: mark an area, or go back to the whole pattern. */
@Composable
fun AreaButton(vm: AppViewModel, session: ChartSession, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    val has = session.planSettings.hasArea
    Box(modifier) {
        ControlButton("Area", Icons.Filled.CropFree, Modifier.fillMaxWidth(), highlighted = has || session.selectingArea) {
            when {
                session.selectingArea -> vm.cancelChartTool()
                has -> menu = true
                else -> vm.startAreaSelection()
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Mark a new working area", style = MaterialTheme.typography.bodyLarge) },
                onClick = { menu = false; vm.startAreaSelection() },
                modifier = Modifier.heightIn(min = 60.dp),
            )
            DropdownMenuItem(
                text = { Text("Next area along", style = MaterialTheme.typography.bodyLarge) },
                onClick = { menu = false; vm.nextArea() },
                modifier = Modifier.heightIn(min = 60.dp),
            )
            DropdownMenuItem(
                text = { Text(if (session.showParking) "Hide parking flags" else "Show parking flags", style = MaterialTheme.typography.bodyLarge) },
                onClick = { menu = false; session.showParking = !session.showParking },
                modifier = Modifier.heightIn(min = 60.dp),
            )
            DropdownMenuItem(
                text = { Text("Use the whole pattern", style = MaterialTheme.typography.bodyLarge) },
                onClick = { menu = false; vm.clearArea() },
                modifier = Modifier.heightIn(min = 60.dp),
            )
        }
    }
}
