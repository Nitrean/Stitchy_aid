package io.github.nitrean.stitchyaid.ui.chart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nitrean.stitchyaid.core.plan.PlanStep
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy
import io.github.nitrean.stitchyaid.core.plan.StartPoint
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.Fold
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.PickRow
import io.github.nitrean.stitchyaid.ui.common.SwitchRow
import io.github.nitrean.stitchyaid.ui.theme.textRoom
import kotlin.math.min

/** Moves the chart to the step, close enough to read it, and for one-colour steps shows that colour on its own. */
fun showStep(session: ChartSession, step: PlanStep, viewport: ChartViewport, look: ChartLook, onViewChanged: () -> Unit) {
    val byColour = session.planSettings.strategy == PlanStrategy.BY_COLOUR
    if (step.color >= 0 && byColour) session.highlight = step.color
    val first = step.cells.firstOrNull()
    val w = session.project.pattern.width
    if (viewport.cellDp < look.squareDp * 0.6f && first != null) viewport.zoomToCell(first % w + 0.5f, first / w + 0.5f, look.squareDp)
    if (byColour && first != null) {
        viewport.centerOn(first % w + 0.5f, first / w + 0.5f)
    } else {
        viewport.centerOn((step.left + step.right + 1) / 2f, (step.top + step.bottom + 1) / 2f)
    }
    onViewChanged()
}

/** What to say about the step to stitch now. */
internal fun nowText(session: ChartSession): String {
    val step = session.plan.firstOrNull()
    return when {
        step != null -> "Now: ${step.title}"
        !session.planReady -> "Working out the plan…"
        session.planSettings.hasArea -> "This area is done ✓"
        session.tracker.everythingDone -> "All done ✓"
        else -> "Every full stitch is done. The rest is still to tick off."
    }
}

/** One line over the chart's controls: what to stitch now, and Show me to go there. */
@Composable
internal fun NowLine(session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, modifier: Modifier = Modifier) {
    val step = session.plan.firstOrNull()
    val look = LocalChartLook.current
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (step != null && step.color >= 0) {
            val e = session.project.pattern.palette[step.color]
            Swatch(e.thread.rgb, e.symbol, 40, e.symbolMask)
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            // Big words: the thread number is enough, its name is in the plan.
            val short = step != null && step.color >= 0 && textRoom() > 1.3f && session.planSettings.strategy == PlanStrategy.BY_COLOUR
            Text(
                if (short) "Now: ${session.project.pattern.palette[step!!.color].thread.label}" else nowText(session),
                style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            if (step != null) Text("${step.remaining} left", style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        if (step != null) LabelButton("Show me", null, { showStep(session, step, viewport, look, onViewChanged) }, outlined = true)
    }
}

/** The stitching plan: what to do now, how to work, where to start, and every step in order. */
@Composable
internal fun PlanPane(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, modifier: Modifier, onDone: () -> Unit) {
    val s = session.planSettings
    val look = LocalChartLook.current
    val step = session.plan.firstOrNull()
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Panel(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primaryContainer, padding = 14.dp) {
                Text(nowText(session), style = MaterialTheme.typography.titleMedium)
                if (step != null) {
                    Text("${step.remaining} left · ${session.plan.size} ${if (session.plan.size == 1) "step" else "steps"} to go", style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabelButton("Show me", null, { showStep(session, step, viewport, look, onViewChanged); onDone() }, Modifier.weight(1f))
                        LabelButton("Later", null, { vm.stitching.skipStep(step.key) }, Modifier.weight(1f), outlined = true)
                    }
                }
            }
        }
        item {
            Fold("Work by", s.strategy.icon, value = s.strategy.label) { close ->
                PickRow(PlanStrategy.entries, s.strategy, { it.label }, { st ->
                    vm.stitching.updatePlan(s.copy(strategy = st, focus = null, skipped = emptyList(), confirmed = true))
                    vm.settings.changeDefaultStrategy(st)
                    close()
                }, icon = { it.icon })
            }
        }
        item {
            Fold("Start from", Icons.Filled.TouchApp, value = s.start.label) { close ->
                PickRow(StartPoint.entries, s.start, { it.label }, { sp ->
                    if (sp == StartPoint.CHOSEN) {
                        vm.stitching.cancelTool()
                        session.pickingStart = true
                        onDone()
                    } else {
                        vm.stitching.updatePlan(s.copy(start = sp, focus = null, confirmed = true))
                    }
                    close()
                })
            }
        }
        item {
            Fold("Working area", Icons.Filled.CropFree, value = if (s.hasArea) "Only the part you marked" else "Whole pattern") {
                LabelButton(if (s.hasArea) "Mark another area" else "Mark an area", Icons.Filled.CropFree, { vm.stitching.startAreaSelection(); onDone() }, modifier = Modifier.fillMaxWidth())
                if (s.hasArea) {
                    LabelButton("Back to the whole pattern", null, vm.stitching::clearArea, outlined = true, modifier = Modifier.fillMaxWidth())
                    AreaThreads(vm, session)
                }
            }
        }
        item { SwitchRow("Show the guide on the chart", null, session.showPlan, { session.showPlan = it }) }
        if (session.plan.isNotEmpty()) item { Text("Steps", style = MaterialTheme.typography.titleMedium) }
        itemsIndexed(session.plan.take(300), key = { _, st -> st.key }) { i, st ->
            PlanRow(session, i, st, skipped = st.key in s.skipped) {
                vm.stitching.focusStep(st.key)
                showStep(session, st, viewport, look, onViewChanged)
                onDone()
            }
        }
        if (session.plan.size > 300) item { Text("…and ${session.plan.size - 300} more", style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun PlanRow(session: ChartSession, index: Int, step: PlanStep, skipped: Boolean, onClick: () -> Unit) {
    Panel(Modifier.fillMaxWidth(), onClick = onClick, padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 44.dp)) {
            if (step.color >= 0) {
                val e = session.project.pattern.palette[step.color]
                Swatch(e.thread.rgb, e.symbol, 40, e.symbolMask)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("${index + 1}. ${step.title}", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${step.remaining} of ${step.total} left" + if (skipped) " · moved to later" else "", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
