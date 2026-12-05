package io.github.nitrean.stitchyaid.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import io.github.nitrean.stitchyaid.core.color.ColorMath
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.threads.LibraryLine
import io.github.nitrean.stitchyaid.core.threads.ThreadUsage
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.Notice
import io.github.nitrean.stitchyaid.ui.chart.Swatch
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.theme.Sizes

/**
 * The thread library: every colour the patterns use, how many skeins each needs,
 * how many are already in the sewing box, and which colours are still needed. Codes only.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun LibraryScreen(vm: AppViewModel, startProjectId: String?) {
    var projectId by rememberSaveable { mutableStateOf(startProjectId) }
    var onlyMissing by rememberSaveable { mutableStateOf(false) }
    val projects = vm.active
    val selected = projects.firstOrNull { it.id == projectId }
    val owned = vm.owned
    val lines = remember(projects, selected, owned) {
        ThreadUsage.library(if (selected != null) listOf(selected) else projects, owned)
            .let { all -> if (selected != null) all.filter { it.skeinsNeeded > 0 } else all }
    }
    val shown = if (onlyMissing) lines.filter { it.missing > 0 } else lines
    val clipboard = LocalClipboardManager.current

    AppScaffold(title = if (selected != null) "Threads: ${selected.pattern.title}" else "Thread library", onBack = vm::back, onHome = vm::home) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 230.dp),
            contentPadding = PaddingValues(Sizes.ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigChip("All projects", selected == null) { projectId = null }
                    for (p in projects) BigChip(p.pattern.title, p.id == selected?.id) { projectId = p.id }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                val needed = lines.sumOf { it.skeinsLeft }
                val missing = lines.sumOf { it.missing }
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "${lines.count { it.skeinsNeeded > 0 }} colours · $needed skeins still to stitch · $missing more needed",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Skeins are estimated for 2 strands on the pattern's fabric, with a little extra. " +
                                "Use + and − to record what you already have.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BigChip("Everything", !onlyMissing) { onlyMissing = false }
                            BigChip("Only colours still needed", onlyMissing) { onlyMissing = true }
                            LabelButton("Copy colour list", Icons.Filled.ContentCopy, {
                                clipboard.setText(AnnotatedString(neededList(lines)))
                                vm.notice = Notice("Colour list copied", "The colour codes you still need are copied. Paste it into a note or message.")
                            }, outlined = true, enabled = missing > 0)
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        when {
                            projects.isEmpty() -> "Add a pattern and its threads will show here."
                            onlyMissing -> "You have every thread you still need."
                            else -> "No threads to show."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            items(shown, key = { it.key }) { line ->
                ThreadTile(line, showProjects = selected == null) { vm.setOwned(line.key, it) }
            }
        }
    }
}

private fun neededList(lines: List<LibraryLine>): String = buildString {
    appendLine("Colours still needed:")
    for (l in lines.filter { it.missing > 0 }) {
        appendLine("${l.thread.label} ${l.thread.name}: ${l.missing} ${if (l.missing == 1) "skein" else "skeins"}")
    }
}

@Composable
private fun BigChip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1) },
        modifier = Modifier.heightIn(min = 56.dp),
    )
}

/** One thread as a tile: a big colour swatch with its code and how much is still needed. */
@Composable
private fun ThreadTile(line: LibraryLine, showProjects: Boolean, onOwned: (Int) -> Unit) {
    val border = if (line.missing > 0) BorderStroke(3.dp, MaterialTheme.colorScheme.secondary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    val swatch = Color(0xFF000000.toInt() or line.thread.rgb)
    val onSwatch = if (ColorMath.luminance(line.thread.rgb) < 0.35) Color.White else Color.Black
    Column(
        Modifier
            .fillMaxWidth()
            .border(border, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp)),
    ) {
        Box(Modifier.fillMaxWidth().height(96.dp).background(swatch).padding(12.dp)) {
            Text(line.thread.label, style = MaterialTheme.typography.headlineSmall, color = onSwatch, modifier = Modifier.align(Alignment.BottomStart))
            if (line.missing > 0) {
                Surface(color = MaterialTheme.colorScheme.secondary, shape = RoundedCornerShape(8.dp), modifier = Modifier.align(Alignment.TopEnd)) {
                    Text(
                        "Need ${line.missing} more",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(line.thread.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                when {
                    line.skeinsNeeded == 0 -> "Not in any pattern"
                    line.skeinsLeft == 0 -> "All stitched"
                    else -> "Need ${line.skeinsLeft} ${if (line.skeinsLeft == 1) "skein" else "skeins"}"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (showProjects && line.projects.isNotEmpty()) {
                Text(line.projects.joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Have", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                FilledTonalIconButton(onClick = { onOwned(line.owned - 1) }, enabled = line.owned > 0, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Filled.Remove, contentDescription = "One less ${line.thread.label}")
                }
                Text("${line.owned}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(44.dp), textAlign = TextAlign.Center)
                FilledTonalIconButton(onClick = { onOwned(line.owned + 1) }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = "One more ${line.thread.label}")
                }
            }
        }
    }
}
