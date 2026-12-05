package io.github.nitrean.stitchyaid.ui.chart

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.plan.PlanStep
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy
import io.github.nitrean.stitchyaid.core.plan.StartPoint
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.ChartSession

/** "Now" card: the current step of the stitching plan, with Show me, Later and the full plan. */
@Composable
fun PlanCard(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, onOpenPlan: () -> Unit) {
    val step = session.plan.firstOrNull()
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (session.pickingStart || session.selectingArea) {
                Text(
                    when {
                        session.pickingStart -> "Tap the square you want to start from"
                        session.areaCorner < 0 -> "Tap one corner of your working area"
                        else -> "Now tap the opposite corner"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                PlanButton("Cancel", null, Modifier.fillMaxWidth()) { vm.cancelChartTool() }
                return@Column
            }
            if (step == null) {
                Text(if (session.tracker.doneStitches > 0) "All done. Well stitched!" else "Working out the plan…", style = MaterialTheme.typography.titleMedium)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (step.color >= 0) {
                        Box(
                            Modifier.size(28.dp).clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF000000 or session.project.pattern.palette[step.color].thread.rgb.toLong()))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Now: ${step.title}", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${step.remaining} left · ${session.planSettings.strategy.label} · ${session.plan.size} steps to go", style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (step != null) {
                    PlanButton("Show me", Icons.Filled.CenterFocusStrong, Modifier.weight(1f)) { showStep(session, step, viewport, onViewChanged) }
                    PlanButton("Later", Icons.Filled.SkipNext, Modifier.weight(1f)) { vm.skipStep(step.key) }
                }
                PlanButton("Plan", Icons.AutoMirrored.Filled.FormatListBulleted, Modifier.weight(1f), onOpenPlan)
            }
        }
    }
}

/** Moves the chart to the step, and for one-colour steps shows that colour on its own. */
fun showStep(session: ChartSession, step: PlanStep, viewport: ChartViewport, onViewChanged: () -> Unit) {
    if (step.color >= 0 && session.planSettings.strategy == PlanStrategy.BY_COLOUR) session.highlight = step.color
    val first = step.cells.firstOrNull()
    val w = session.project.pattern.width
    if (session.planSettings.strategy == PlanStrategy.BY_COLOUR && first != null) {
        viewport.centerOn(first % w + 0.5f, first / w + 0.5f)
    } else {
        viewport.centerOn((step.left + step.right + 1) / 2f, (step.top + step.bottom + 1) / 2f)
    }
    onViewChanged()
}

@Composable
private fun PlanButton(text: String, icon: ImageVector?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon != null) Icon(icon, contentDescription = null)
            Text(text, maxLines = 1, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The whole plan: how to work, where to start, and every step in order. */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun PlanSheet(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val s = session.planSettings
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Stitching plan", style = MaterialTheme.typography.headlineSmall) }
            item {
                Text(
                    "Stop, start or change colour whenever you like: the plan follows what you stitch.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            item { Text("How do you like to work?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            PlanStrategy.entries.forEach { st ->
                item(key = "s-${st.name}") {
                    FilterChip(
                        selected = s.strategy == st,
                        onClick = {
                            vm.updatePlan(s.copy(strategy = st, focus = null, skipped = emptyList(), confirmed = true))
                            vm.settings.changeDefaultStrategy(st)
                        },
                        label = {
                            Column(Modifier.padding(vertical = 6.dp)) {
                                Text(st.label, style = MaterialTheme.typography.titleSmall)
                                Text(st.help, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                    )
                }
            }
            item { Text("Where do you want to start?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            StartPoint.entries.chunked(2).forEachIndexed { row, pair ->
                item(key = "p-$row") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { sp ->
                            FilterChip(
                                selected = s.start == sp,
                                onClick = {
                                    if (sp == StartPoint.CHOSEN) {
                                        session.pickingStart = true
                                        onDismiss()
                                    } else {
                                        vm.updatePlan(s.copy(start = sp, focus = null, confirmed = true))
                                    }
                                },
                                label = { Text(sp.label, style = MaterialTheme.typography.titleSmall) },
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                            )
                        }
                    }
                }
            }
            item { Text("Working area", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            item {
                Text(
                    if (s.hasArea) "The plan only covers the area you marked. Everything else is veiled on the chart."
                    else "Mark a part of the pattern to work on, and the plan stays inside it.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { onDismiss(); vm.startAreaSelection() }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                        Text(if (s.hasArea) "Mark a new area" else "Mark an area", maxLines = 1)
                    }
                    if (s.hasArea) {
                        FilledTonalButton(onClick = vm::clearArea, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                            Text("Whole pattern", maxLines = 1)
                        }
                    }
                }
            }
            if (s.hasArea) item { AreaThreads(vm, session) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Show the plan on the chart", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(checked = session.showPlan, onCheckedChange = { session.showPlan = it })
                }
            }
            item { Text("Steps still to do (${session.plan.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            item { Text("Tap a step to do it next.", style = MaterialTheme.typography.bodyMedium) }
            itemsIndexed(session.plan.take(300), key = { _, st -> st.key }) { i, st ->
                PlanRow(session, i, st, skipped = st.key in s.skipped) {
                    vm.focusStep(st.key)
                    showStep(session, st, viewport, onViewChanged)
                    onDismiss()
                }
            }
            if (session.plan.size > 300) item { Text("…and ${session.plan.size - 300} more", style = MaterialTheme.typography.bodyMedium) }
            item { Spacer(Modifier.heightIn(min = 32.dp)) }
        }
    }
}

@Composable
private fun PlanRow(session: ChartSession, index: Int, step: PlanStep, skipped: Boolean, onClick: () -> Unit) {
    val now = index == 0
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (now) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${index + 1}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(36.dp))
            if (step.color >= 0) {
                Box(
                    Modifier.size(28.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF000000 or session.project.pattern.palette[step.color].thread.rgb.toLong()))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
                )
            }
            Column(Modifier.weight(1f)) {
                Text((if (now) "Now: " else "") + step.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${step.remaining} of ${step.total} left" + if (skipped) " · moved to later" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
