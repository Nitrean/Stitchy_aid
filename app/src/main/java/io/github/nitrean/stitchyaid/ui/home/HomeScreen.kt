package io.github.nitrean.stitchyaid.ui.home

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.ProjectSummary
import io.github.nitrean.stitchyaid.core.progress.ProjectSummary.Stage
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.BigButton
import io.github.nitrean.stitchyaid.ui.common.MainScaffold
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.PatternThumbnail
import io.github.nitrean.stitchyaid.ui.common.SectionTitle
import io.github.nitrean.stitchyaid.ui.theme.LocalEase
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import io.github.nitrean.stitchyaid.ui.theme.edge
import io.github.nitrean.stitchyaid.ui.theme.roomy
import java.text.NumberFormat
import kotlin.math.max

/**
 * Patterns, the first screen: the pattern you were last on with a big Continue button, then the
 * others in plain sections (on the go, not started, finished). Tapping one opens its page.
 */
@Composable
fun HomeScreen(vm: AppViewModel) {
    val projects = vm.store.active
    val stats = remember(projects) { projects.associate { p -> p.id to ProjectSummary(p, History.today()) } }
    val latest = projects.firstOrNull { stats.getValue(it.id).stage != Stage.FINISHED }
    // The latest pattern has its own card at the top, so the sections don't repeat it.
    val sections = projects.filter { it.id != latest?.id }.groupBy { stats.getValue(it.id).stage }

    MainScaffold(vm.nav, "Patterns") {
        if (vm.store.loaded && projects.isEmpty()) {
            EmptyHome(onAdd = vm.nav::openAdd)
            return@MainScaffold
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tiles = maxWidth >= 480.dp.roomy()
            LazyVerticalGrid(
                columns = if (tiles) GridCells.Adaptive(minSize = 200.dp.roomy()) else GridCells.Fixed(1),
                contentPadding = PaddingValues(start = Sizes.ScreenPadding, end = Sizes.ScreenPadding, bottom = Sizes.ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(Sizes.Gap),
                verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (latest != null) item(span = { GridItemSpan(maxLineSpan) }) {
                    ContinueCard(latest, stats.getValue(latest.id), wide = tiles, onOpen = { vm.nav.openProject(latest.id) }) {
                        vm.nav.openProject(latest.id)
                        vm.stitching.open(latest.id)
                    }
                }
                for (stage in Stage.entries) {
                    val list = sections[stage] ?: continue
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SectionTitle(
                            when (stage) {
                                Stage.STITCHING -> "Also on the go"
                                Stage.NOT_STARTED -> "Not started yet"
                                Stage.FINISHED -> "Finished"
                            },
                        )
                    }
                    items(list, key = { it.id }) { p ->
                        val open = { vm.nav.openProject(p.id) }
                        if (tiles) ProjectTile(p, stats.getValue(p.id), open) else ProjectRow(p, stats.getValue(p.id), open)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHome(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Sizes.Gap, Alignment.CenterVertically),
    ) {
        Text("No patterns yet", style = MaterialTheme.typography.headlineSmall)
        Text("Open a file, scan a paper pattern, or try a free one.", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        BigButton("Add a pattern", Icons.Filled.Add, onAdd, Modifier.widthIn(max = 420.dp))
    }
}

/** The pattern you were last on: its picture, how far along it is, and Continue. */
@Composable
private fun ContinueCard(p: Project, stats: ProjectSummary, wide: Boolean, onOpen: () -> Unit, onContinue: () -> Unit) {
    Panel(onClick = onOpen, modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primaryContainer) {
        val words: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(p.pattern.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                ThinProgress(stats.fraction)
                Text(toGoText(stats), style = MaterialTheme.typography.bodyLarge)
            }
        }
        val button: @Composable () -> Unit = {
            BigButton(if (stats.notStarted) "Start stitching" else "Continue stitching", Icons.Filled.PlayArrow, onContinue)
        }
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(0.45f)) { PatternThumbnail(p.pattern, key = p.id to p.updatedAt, done = p.doneCells, doneParts = p.donePartials, height = 200.dp) }
                Column(Modifier.weight(0.55f), verticalArrangement = Arrangement.spacedBy(16.dp)) { words(); button() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PatternThumbnail(p.pattern, key = p.id to p.updatedAt, done = p.doneCells, doneParts = p.donePartials, height = 180.dp)
                words()
                button()
            }
        }
    }
}

private fun toGoText(s: ProjectSummary): String {
    val nf = NumberFormat.getIntegerInstance()
    return when (s.stage) {
        Stage.FINISHED -> "Finished ✓"
        Stage.NOT_STARTED -> "${nf.format(s.total)} stitches"
        Stage.STITCHING -> "${s.percent}% · ${nf.format(s.left)} to go"
    }
}

/** A calm, rounded progress bar; with high contrast it has an edge, so the empty part shows too. */
@Composable
fun ThinProgress(fraction: Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(12.dp).clip(CircleShape)
            .then(if (LocalEase.current.contrast) Modifier.border(edge(), CircleShape) else Modifier),
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** One pattern on a wide screen: picture on top, then its name and how far along it is. */
@Composable
private fun ProjectTile(p: Project, stats: ProjectSummary, onOpen: () -> Unit) {
    Panel(onClick = onOpen, modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PatternThumbnail(p.pattern, key = p.id to p.updatedAt, done = p.doneCells, doneParts = p.donePartials, height = 130.dp)
            Text(p.pattern.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (stats.stage == Stage.STITCHING) ThinProgress(stats.fraction)
            Text(toGoText(stats), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One pattern on a phone: a row, so several fit on the screen. */
@Composable
private fun ProjectRow(p: Project, stats: ProjectSummary, onOpen: () -> Unit) {
    Panel(onClick = onOpen, modifier = Modifier.fillMaxWidth(), padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.width(104.dp)) { PatternThumbnail(p.pattern, key = p.id to p.updatedAt, done = p.doneCells, doneParts = p.donePartials, height = 84.dp) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(p.pattern.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (stats.stage == Stage.STITCHING) ThinProgress(stats.fraction)
                Text(toGoText(stats), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
