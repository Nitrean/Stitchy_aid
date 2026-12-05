package io.github.nitrean.stitchyaid.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.PatternThumbnail
import io.github.nitrean.stitchyaid.ui.common.TopBarButton
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import java.text.NumberFormat
import java.util.Calendar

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
 * The home screen: the pattern you were last working on, every pattern as a picture,
 * and one big "Add new" button. Tapping a pattern opens its project page.
 * On a tablet or open foldable the last pattern sits on the left and the rest fill the width.
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun HomeScreen(vm: AppViewModel) {
    val projects = vm.active
    val stats = remember(projects) { projects.associate { p -> p.id to ProjectStats(p) } }
    var showFinished by rememberSaveable { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    val current = projects.filter { stats[it.id]?.finished != true }
    val finished = projects.filter { stats[it.id]?.finished == true }
    val shown = if (showFinished) finished else current
    val latest = current.firstOrNull()

    AppScaffold(
        title = "Needlework",
        onBack = null,
        onHome = null,
        actions = {
            TopBarButton("Threads", Icons.Outlined.Checklist, { vm.openLibrary() })
            TopBarButton("Settings", Icons.Filled.Settings, vm::openSettings)
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 840.dp
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = if (wide) 260.dp else 220.dp),
                contentPadding = PaddingValues(start = Sizes.ScreenPadding, end = Sizes.ScreenPadding, top = Sizes.ScreenPadding, bottom = 140.dp),
                horizontalArrangement = Arrangement.spacedBy(Sizes.Gap),
                verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(greeting(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (latest != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        ContinueCard(latest, stats.getValue(latest.id), wide, onOpen = { vm.openProject(latest.id) }, onContinue = {
                            vm.openProject(latest.id); vm.openChart(latest.id)
                        })
                    }
                }
                if (projects.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                            Text("Your patterns", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                            if (finished.isNotEmpty()) {
                                SingleChoiceSegmentedButtonRow {
                                    SegmentedButton(
                                        selected = !showFinished, onClick = { showFinished = false },
                                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                                        modifier = Modifier.heightIn(min = 56.dp),
                                    ) { Text("Stitching (${current.size})", style = MaterialTheme.typography.labelMedium) }
                                    SegmentedButton(
                                        selected = showFinished, onClick = { showFinished = true },
                                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                                        modifier = Modifier.heightIn(min = 56.dp),
                                    ) { Text("Finished (${finished.size})", style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                    }
                }
                if (vm.loaded && projects.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { EmptyHome(onAdd = { addMenu = true }, onDemos = vm::openDemos) }
                } else if (vm.loaded && shown.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            if (showFinished) "No finished patterns yet. You'll get there!" else "Everything is finished. Well done! Tap \"Add new\" for your next pattern.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                items(shown, key = { it.id }) { p -> ProjectTile(p, stats.getValue(p.id)) { vm.openProject(p.id) } }
            }

            ExtendedFloatingActionButton(
                onClick = { addMenu = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(32.dp)) },
                text = { Text("Add new", style = MaterialTheme.typography.titleMedium) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(24.dp)
                    .heightIn(min = 72.dp),
            )
        }
    }

    if (addMenu) AddNewSheet(vm) { addMenu = false }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning. Ready to stitch?"
    in 12..17 -> "Good afternoon. Ready to stitch?"
    else -> "Good evening. Ready to stitch?"
}

/** The Add new menu: a pattern file, or scanning a paper pattern. Needlework works out what kind of file it is. */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun AddNewSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        onDismiss()
        if (uri != null) vm.importFile(uri)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Add new", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            AddOption(
                "File",
                "A pattern you downloaded or were sent, or a PDF. Needlework works out the rest.",
                Icons.Filled.FileOpen,
            ) { picker.launch(arrayOf("*/*")) }
            AddOption(
                "Scan",
                "Take photos of a paper pattern, or use pictures you already have.",
                Icons.Filled.DocumentScanner,
            ) { onDismiss(); vm.openScanner() }
            TextButton(onClick = { onDismiss(); vm.openDemos() }, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                Text("Or try one of our free patterns", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun AddOption(title: String, text: String, icon: ImageVector, onClick: () -> Unit) {
    Panel(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 104.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, contentDescription = null, modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EmptyHome(onAdd: () -> Unit, onDemos: () -> Unit) {
    Panel(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.Spa, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
            Text("No patterns yet", style = MaterialTheme.typography.titleLarge)
            Text(
                "Add a pattern file or PDF, scan a paper pattern, or start with one of ours.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onAdd, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add new", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = onDemos, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                Text("Try a free pattern", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** The pattern you were last on: a big picture, how far along it is, and Continue. */
@Composable
private fun ContinueCard(p: Project, stats: ProjectStats, wide: Boolean, onOpen: () -> Unit, onContinue: () -> Unit) {
    val nf = NumberFormat.getIntegerInstance()
    Panel(onClick = onOpen, modifier = Modifier.fillMaxWidth(), padding = 16.dp) {
        val details: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Last worked on", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(p.pattern.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                ThinProgress(stats.percent / 100f)
                Text(
                    "${stats.percent}% done · ${nf.format(stats.total - stats.done)} stitches to go",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Button(onClick = onContinue, modifier = Modifier.heightIn(min = 68.dp).padding(top = 4.dp)) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (stats.done == 0) "Start stitching" else "Continue stitching", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.widthIn(max = 360.dp).weight(1f)) { PatternThumbnail(p.pattern, key = p.id to p.updatedAt, done = p.doneCells, height = 220.dp) }
                Box(Modifier.weight(1f)) { details() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PatternThumbnail(p.pattern, key = p.id to p.updatedAt, done = p.doneCells, height = 190.dp)
                details()
            }
        }
    }
}

/** A calm, rounded progress bar. */
@Composable
fun ThinProgress(fraction: Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** One pattern: its picture (stitched parts in full colour), its name and how far along it is. */
@Composable
fun ProjectTile(p: Project, stats: ProjectStats, onOpen: () -> Unit) {
    Panel(onClick = onOpen, modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PatternThumbnail(p.pattern, key = p.id to p.updatedAt, done = p.doneCells, height = 160.dp)
            Text(p.pattern.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ThinProgress(stats.percent / 100f)
            Text(
                if (stats.finished) "Finished" else "${stats.percent}% · ${stats.coloursFinished} of ${stats.colourCount} colours done",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
