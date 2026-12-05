package io.github.nitrean.stitchyaid.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.progress.ColorProgress
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.chart.Swatch
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.BigButton
import io.github.nitrean.stitchyaid.ui.common.ConfirmDialog
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.PatternThumbnail
import io.github.nitrean.stitchyaid.ui.common.ProjectInfo
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import java.text.NumberFormat

/** Progress figures for one project, worked out once per change. */
private class ProjectStats(p: Project) {
    private val tracker = ProgressTracker(p)
    val total = tracker.totalStitches
    val done = tracker.doneStitches
    val percent = if (total == 0) 0 else (done * 100L / total).toInt()
    val colours: List<ColorProgress> = tracker.colorProgress().filter { it.total > 0 }
    val coloursFinished = colours.count { it.isFinished }

    /** Colours worth showing on the card: the one last worked on, then those started, then the biggest. */
    val highlights: List<ColorProgress> = run {
        val last = p.lastColor
        colours.filter { !it.isFinished }
            .sortedWith(compareByDescending<ColorProgress> { it.color == last }.thenByDescending { it.done > 0 }.thenByDescending { it.total })
            .take(4)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun HomeScreen(vm: AppViewModel) {
    val picturePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFile(uri)
    }
    var toBin by remember { mutableStateOf<Project?>(null) }
    val projects = vm.active
    val latest = projects.firstOrNull()
    val stats = remember(projects) { projects.associate { p -> p.id to ProjectStats(p) } }
    val nf = NumberFormat.getIntegerInstance()

    AppScaffold(title = "Needlework", onBack = null, onHome = null) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 260.dp),
            contentPadding = PaddingValues(Sizes.ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(Sizes.Gap),
            verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
        ) {
            // Overall progress across every pattern.
            if (projects.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val doneAll = stats.values.sumOf { it.done }
                    val finished = stats.values.count { it.total > 0 && it.done >= it.total }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatTile("${projects.size}", if (projects.size == 1) "pattern" else "patterns")
                        StatTile(nf.format(doneAll), "stitches done")
                        StatTile("$finished", "finished")
                    }
                }
            }
            if (latest != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ContinueCard(latest, stats.getValue(latest.id)) { vm.openChart(latest.id) }
                }
            }
            // The three ways in: new work, threads, and pictures.
            item {
                ActionTile("Add new", "A pattern, a PDF, a photo or a free demo", Icons.Filled.Add, vm::openAdd)
            }
            item {
                ActionTile("Thread library", "Every colour and how much you need", Icons.Filled.Inventory2) { vm.openLibrary() }
            }
            item {
                ActionTile("Picture to pattern", "Turn a photo into a pattern", Icons.Filled.AddPhotoAlternate) { picturePicker.launch(arrayOf("image/*")) }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "My patterns",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(top = 16.dp).semantics { heading() },
                )
            }
            if (vm.loaded && projects.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "You haven't added any patterns yet. Tap \"Add new\" to add one, or to try a free demo pattern.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            items(projects, key = { it.id }) { p ->
                ProjectCard(
                    p, stats.getValue(p.id),
                    onOpen = { vm.openChart(p.id) },
                    onThreads = { vm.openLibrary(p.id) },
                    onBin = { toBin = p },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                val count = vm.binned.size
                Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.Start) {
                    LabelButton(
                        text = if (count == 0) "Bin (empty)" else "Bin ($count)",
                        icon = Icons.Filled.Delete,
                        onClick = vm::openBin,
                        outlined = true,
                    )
                }
            }
        }
    }

    toBin?.let { p ->
        ConfirmDialog(
            title = "Move to the Bin?",
            text = "\"${p.pattern.title}\" will go to the Bin. You can put it back from the Bin for 30 days.",
            confirmText = "Move to Bin",
            cancelText = "Keep it",
            onConfirm = { vm.moveToBin(p.id); toBin = null },
            onCancel = { toBin = null },
        )
    }
}

@Composable
private fun StatTile(value: String, label: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.widthIn(min = 150.dp).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ActionTile(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ContinueCard(p: Project, stats: ProjectStats, onContinue: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Continue where you left off", style = MaterialTheme.typography.titleMedium)
            Text(p.pattern.title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            ProgressLine(stats)
            ColourProgressRows(p, stats.highlights.take(2))
            Spacer(Modifier.height(4.dp))
            BigButton("Continue stitching", Icons.Filled.PlayArrow, onContinue)
        }
    }
}

/** A clean tile per pattern: a picture of it (stitched parts in full colour), its name and progress. */
@Composable
private fun ProjectCard(p: Project, stats: ProjectStats, onOpen: () -> Unit, onThreads: () -> Unit, onBin: () -> Unit) {
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PatternThumbnail(p.pattern, key = p.id to p.updatedAt, done = p.doneCells, height = 170.dp)
            Text(p.pattern.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LinearProgressIndicator(
                progress = { stats.percent / 100f },
                modifier = Modifier.fillMaxWidth().height(12.dp),
            )
            Text(
                "${stats.percent}% · ${stats.coloursFinished} of ${stats.colours.size} colours done",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LabelButton("Threads", null, onThreads, outlined = true, modifier = Modifier.weight(1f))
                IconButton(onClick = onBin, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = "Move ${p.pattern.title} to the Bin")
                }
            }
        }
    }
}

/** How far along each of a few colours is: "how far you are with certain stitches". */
@Composable
private fun ColourProgressRows(p: Project, rows: List<ColorProgress>) {
    if (rows.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (cp in rows) {
            val entry = p.pattern.palette[cp.color]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Swatch(entry.thread.rgb, entry.symbol, 36)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${entry.thread.label} · ${cp.done} of ${cp.total}",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    LinearProgressIndicator(
                        progress = { if (cp.total == 0) 0f else cp.done.toFloat() / cp.total },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgressLine(stats: ProjectStats) {
    val nf = NumberFormat.getIntegerInstance()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LinearProgressIndicator(
            progress = { stats.percent / 100f },
            modifier = Modifier.fillMaxWidth().height(14.dp),
        )
        Text("${stats.percent}% done · ${nf.format(stats.total - stats.done)} stitches to go", style = MaterialTheme.typography.bodyMedium)
    }
}
