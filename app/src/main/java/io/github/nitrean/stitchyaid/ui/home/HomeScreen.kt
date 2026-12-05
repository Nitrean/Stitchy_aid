package io.github.nitrean.stitchyaid.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.update.UpdateStatus
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.DocumentScanner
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
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.ConfirmDialog
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.PatternPreview
import io.github.nitrean.stitchyaid.ui.common.PatternThumbnail
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import java.text.NumberFormat

/** Progress figures for one project, worked out once per change. */
class ProjectStats(p: Project) {
    private val tracker = ProgressTracker(p)
    val total = tracker.totalStitches
    val done = tracker.doneStitches
    val percent = if (total == 0) 0 else (done * 100L / total).toInt()
    val finished: Boolean = total > 0 && done >= total
    private val colours = tracker.colorProgress().filter { it.total > 0 }
    val colourCount = colours.size
    val coloursFinished = colours.count { it.isFinished }
}

/**
 * The home page: the patterns being stitched now, and big buttons for everything
 * else. On a tablet or open foldable the buttons sit in a column on the left and
 * the patterns fill the rest of the width.
 */
@Composable
fun HomeScreen(vm: AppViewModel) {
    var toBin by remember { mutableStateOf<Project?>(null) }
    val projects = vm.active
    val stats = remember(projects) { projects.associate { p -> p.id to ProjectStats(p) } }
    val current = projects.filter { stats[it.id]?.finished != true }
    val finishedCount = projects.size - current.size
    val latest = current.firstOrNull()

    AppScaffold(title = "Needlework", onBack = null, onHome = null) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 700.dp
            val railWidth = if (maxWidth >= 1000.dp) 380.dp else 320.dp
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.width(railWidth).fillMaxHeight().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        FeatureButtons(vm, latest, finishedCount)
                    }
                    ProjectGrid(Modifier.weight(1f).fillMaxHeight()) {
                        projectSection(vm, "Stitching now", current, stats, emptyText = NOTHING_ON_THE_GO) { toBin = it }
                    }
                }
            } else {
                ProjectGrid(Modifier.fillMaxSize()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { FeatureButtons(vm, latest, finishedCount) }
                    }
                    projectSection(vm, "Stitching now", current, stats, emptyText = NOTHING_ON_THE_GO) { toBin = it }
                }
            }
        }
    }

    toBin?.let { p ->
        BinDialog(p, onConfirm = { vm.moveToBin(p.id); toBin = null }, onCancel = { toBin = null })
    }
}

private const val NOTHING_ON_THE_GO = "Nothing on the go. Tap \"Add new\" to add a pattern, or to try a free demo pattern."

/** Finished patterns, kept out of the way of the ones being stitched. */
@Composable
fun FinishedScreen(vm: AppViewModel) {
    var toBin by remember { mutableStateOf<Project?>(null) }
    val projects = vm.active
    val stats = remember(projects) { projects.associate { p -> p.id to ProjectStats(p) } }
    val finished = projects.filter { stats[it.id]?.finished == true }
    AppScaffold(title = "Finished", onBack = vm::back, onHome = vm::home) {
        ProjectGrid(Modifier.fillMaxSize()) {
            projectSection(vm, "Finished patterns", finished, stats, emptyText = "No finished patterns yet. You'll get there!") { toBin = it }
        }
    }
    toBin?.let { p ->
        BinDialog(p, onConfirm = { vm.moveToBin(p.id); toBin = null }, onCancel = { toBin = null })
    }
}

@Composable
private fun BinDialog(p: Project, onConfirm: () -> Unit, onCancel: () -> Unit) {
    ConfirmDialog(
        title = "Move to the Bin?",
        text = "\"${p.pattern.title}\" will go to the Bin. You can put it back from the Bin for 30 days.",
        confirmText = "Move to Bin",
        cancelText = "Keep it",
        onConfirm = onConfirm,
        onCancel = onCancel,
    )
}

@Composable
private fun ProjectGrid(modifier: Modifier, content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 240.dp),
        contentPadding = PaddingValues(Sizes.ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(Sizes.Gap),
        verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
        modifier = modifier,
        content = content,
    )
}

private fun LazyGridScope.projectSection(
    vm: AppViewModel, title: String, list: List<Project>, stats: Map<String, ProjectStats>, emptyText: String, onBin: (Project) -> Unit,
) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        val nf = NumberFormat.getIntegerInstance()
        val toGo = list.sumOf { stats[it.id]?.let { s -> s.total - s.done } ?: 0 }
        Column {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            if (list.isNotEmpty() && toGo > 0) {
                Text(
                    "${list.size} ${if (list.size == 1) "pattern" else "patterns"} · ${nf.format(toGo)} stitches to go",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    if (vm.loaded && list.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) { Text(emptyText, style = MaterialTheme.typography.bodyLarge) }
    }
    items(list, key = { it.id }) { p ->
        ProjectTile(p, stats.getValue(p.id), onOpen = { vm.openChart(p.id) }, onThreads = { vm.openLibrary(p.id) }, onBin = { onBin(p) })
    }
}

/** Continue, then one big rounded button per feature. */
@Composable
private fun FeatureButtons(vm: AppViewModel, latest: Project?, finishedCount: Int) {
    if (latest != null) {
        Card(
            onClick = { vm.openChart(latest.id) },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(48.dp))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Continue stitching", style = MaterialTheme.typography.titleLarge)
                    Text(latest.pattern.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    FeatureButton("Add new", "A pattern file, a PDF or a free demo", Icons.Filled.Add, onClick = vm::openAdd)
    if (vm.scannerAvailable) {
        FeatureButton("Scan a pattern", "From the camera, a picture or a PDF", Icons.Filled.DocumentScanner, onClick = vm::openScanner)
    }
    FeatureButton("Threads", "Tick the colours you still need", Icons.Filled.Inventory2, onClick = { vm.openLibrary() })
    FeatureButton(
        if (finishedCount == 0) "Finished" else "Finished ($finishedCount)",
        "Patterns you have completed",
        Icons.Filled.CheckCircle,
        onClick = vm::openFinished,
    )
    val binCount = vm.binned.size
    FeatureButton(if (binCount == 0) "Bin" else "Bin ($binCount)", "Removed patterns, kept for 30 days", Icons.Filled.Delete, quiet = true, onClick = vm::openBin)
    UpdateButton()
}

/** Shows which build is installed and checks GitHub for a newer one when tapped. */
@Composable
private fun UpdateButton() {
    val updater = (LocalContext.current.applicationContext as StitchyApp).updater
    val scope = rememberCoroutineScope()
    val installed = remember { runCatching { updater.installedVersion }.getOrDefault(0L) }
    val (title, subtitle) = when (val s = updater.status) {
        UpdateStatus.Idle -> "Check for updates" to "You have build $installed"
        UpdateStatus.Checking -> "Checking for updates…" to "You have build $installed"
        is UpdateStatus.Downloading -> "Downloading build ${s.build}… ${s.percent}%" to "You'll be asked to install it when it's ready"
        is UpdateStatus.UpToDate -> "You have the newest version" to "Build ${s.build}. Tap to check again."
        is UpdateStatus.Ready -> "Install update (build ${s.build})" to "Downloaded and ready. Tap to install."
        UpdateStatus.Failed -> "Couldn't check for updates" to "Check the internet connection, then tap to try again"
    }
    FeatureButton(title, subtitle, Icons.Filled.SystemUpdate, quiet = updater.status !is UpdateStatus.Ready) {
        if (updater.status is UpdateStatus.Ready) updater.askAgain() else scope.launch { updater.checkNow() }
    }
}

@Composable
private fun FeatureButton(title: String, subtitle: String, icon: ImageVector, quiet: Boolean = false, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (quiet) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer,
        ),
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A clean, rounded tile per pattern: a picture of it (stitched parts in full colour), its name and progress. */
@Composable
fun ProjectTile(p: Project, stats: ProjectStats, onOpen: () -> Unit, onThreads: () -> Unit, onBin: () -> Unit) {
    var preview by remember { mutableStateOf(false) }
    if (preview) PatternPreview(p.pattern, p.id to p.updatedAt, p.doneCells) { preview = false }
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.extraLarge,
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
                if (stats.finished) "Finished!" else "${stats.percent}% · ${stats.coloursFinished} of ${stats.colourCount} colours done",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LabelButton("Threads", null, onThreads, outlined = true, modifier = Modifier.weight(1f))
                IconButton(onClick = { preview = true }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.Fullscreen, contentDescription = "Show ${p.pattern.title} full screen")
                }
                IconButton(onClick = onBin, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = "Move ${p.pattern.title} to the Bin")
                }
            }
        }
    }
}
