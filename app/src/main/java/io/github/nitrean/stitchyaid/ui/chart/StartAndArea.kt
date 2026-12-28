package io.github.nitrean.stitchyaid.ui.chart

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy
import io.github.nitrean.stitchyaid.core.plan.StartPoint
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.BigButton
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.PickRow
import io.github.nitrean.stitchyaid.ui.common.SwitchRow
import io.github.nitrean.stitchyaid.ui.theme.edge
import kotlin.math.max
import kotlin.math.min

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
@OptIn(ExperimentalMaterial3Api::class)
fun StartGuide(vm: AppViewModel, session: ChartSession) {
    var strategy by remember { mutableStateOf(session.planSettings.strategy) }
    var start by remember { mutableStateOf(session.planSettings.start.takeIf { it != StartPoint.CHOSEN } ?: StartPoint.CENTRE) }
    fun chosen() = session.planSettings.copy(strategy = strategy, start = start)
    ModalBottomSheet(
        onDismissRequest = { vm.stitching.confirmStart(chosen()) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("How do you like to work?", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            PickRow(PlanStrategy.entries, strategy, { it.label }, { strategy = it }, icon = { it.icon })
            Text("Where do you want to start?", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
            PickRow(StartPoint.entries, start, { it.label }, {
                if (it == StartPoint.CHOSEN) {
                    vm.stitching.confirmStart(chosen())
                    session.pickingStart = true
                } else {
                    start = it
                }
            })
            LabelButton("Only a part of the pattern", Icons.Filled.CropFree, {
                vm.stitching.confirmStart(chosen())
                vm.stitching.startAreaSelection()
            }, outlined = true)
            BigButton("Start stitching", Icons.Filled.PlayArrow, { vm.stitching.confirmStart(chosen()) }, Modifier.padding(top = 8.dp))
        }
    }
}

/** While picking a start square or marking the working area: what to tap now, and Cancel. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun ToolBanner(vm: AppViewModel, session: ChartSession, modifier: Modifier) {
    val text = when {
        session.placingNote -> "Tap the square for the note"
        session.pickingStart -> "Tap the start square"
        session.areaCorner < 0 -> "Tap one corner"
        else -> "Tap the opposite corner"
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
                    onClick = vm.stitching::cancelTool,
                    modifier = Modifier.heightIn(min = 56.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.inverseOnSurface),
                ) { Text("Cancel", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.inverseOnSurface) }
            }
            if (session.selectingArea && session.areaCorner >= 0) {
                // Quick shapes from the square just tapped.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((label, kind) in listOf("This row" to "row", "This column" to "column", "10 × 10" to "block")) {
                        LabelButton(label, null, { vm.stitching.areaPreset(kind) })
                    }
                }
            }
        }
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
        Text("Threads in this area (P shows where to park)", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (ac in session.areaColours) {
                val entry = pattern.palette[ac.color]
                val spot = parkAt[ac.color]
                val on = session.highlight == ac.color
                Surface(
                    onClick = { session.highlight = if (on) -1 else ac.color },
                    shape = MaterialTheme.shapes.small,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    border = edge(),
                    modifier = Modifier.semantics { selected = on },
                ) {
                    Row(Modifier.heightIn(min = 56.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Swatch(entry.thread.rgb, entry.symbol, 36, entry.symbolMask)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(entry.thread.label, style = MaterialTheme.typography.labelLarge)
                            Text(
                                when {
                                    ac.left == 0 && spot != null -> "✓ Park: row ${spot.y + 1}, column ${spot.x + 1}"
                                    ac.left == 0 -> "✓"
                                    else -> "${ac.left} left"
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
        LabelButton("Next area along", null, vm.stitching::nextArea, outlined = true, modifier = Modifier.fillMaxWidth())
        SwitchRow("Show P flags", null, session.showParking, { session.showParking = it })
    }
}
