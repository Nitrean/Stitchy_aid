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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
 * how many are already in the sewing box, and what to buy. Codes only, no shops.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun LibraryScreen(vm: AppViewModel, startProjectId: String?) {
    var projectId by rememberSaveable { mutableStateOf(startProjectId) }
    var onlyToBuy by rememberSaveable { mutableStateOf(false) }
    val projects = vm.active
    val selected = projects.firstOrNull { it.id == projectId }
    val owned = vm.owned
    val lines = remember(projects, selected, owned) {
        ThreadUsage.library(if (selected != null) listOf(selected) else projects, owned)
            .let { all -> if (selected != null) all.filter { it.skeinsNeeded > 0 } else all }
    }
    val shown = if (onlyToBuy) lines.filter { it.toBuy > 0 } else lines
    val clipboard = LocalClipboardManager.current

    AppScaffold(title = if (selected != null) "Threads: ${selected.pattern.title}" else "Thread library", onBack = vm::back, onHome = vm::home) {
        LazyColumn(
            contentPadding = PaddingValues(Sizes.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigChip("All projects", selected == null) { projectId = null }
                    for (p in projects) BigChip(p.pattern.title, p.id == selected?.id) { projectId = p.id }
                }
            }
            item {
                val needed = lines.sumOf { it.skeinsLeft }
                val toBuy = lines.sumOf { it.toBuy }
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "${lines.count { it.skeinsNeeded > 0 }} colours · $needed skeins still needed · $toBuy to buy",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Skeins are estimated for 2 strands on the pattern's fabric, with a little extra. " +
                                "Use + and − to record what you already have.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BigChip("Everything", !onlyToBuy) { onlyToBuy = false }
                            BigChip("Only what to buy", onlyToBuy) { onlyToBuy = true }
                            LabelButton("Copy shopping list", Icons.Filled.ContentCopy, {
                                clipboard.setText(AnnotatedString(shoppingList(lines)))
                                vm.notice = Notice("Shopping list copied", "The list of colour codes to buy is copied. Paste it into a note or message.")
                            }, outlined = true, enabled = toBuy > 0)
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        when {
                            projects.isEmpty() -> "Add a pattern and its threads will show here."
                            onlyToBuy -> "Nothing to buy. You have every thread you still need."
                            else -> "No threads to show."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            items(shown, key = { it.key }) { line ->
                ThreadRow(line, showProjects = selected == null) { vm.setOwned(line.key, it) }
            }
        }
    }
}

private fun shoppingList(lines: List<LibraryLine>): String = buildString {
    appendLine("Threads to buy:")
    for (l in lines.filter { it.toBuy > 0 }) {
        appendLine("${l.thread.label} ${l.thread.name}: ${l.toBuy} ${if (l.toBuy == 1) "skein" else "skeins"}")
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

@Composable
private fun ThreadRow(line: LibraryLine, showProjects: Boolean, onOwned: (Int) -> Unit) {
    val border = if (line.toBuy > 0) BorderStroke(3.dp, MaterialTheme.colorScheme.secondary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    Row(
        Modifier
            .fillMaxWidth()
            .border(border, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Swatch(line.thread.rgb, "", 56)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(line.thread.label, style = MaterialTheme.typography.titleMedium)
            Text(line.thread.name, style = MaterialTheme.typography.bodyMedium)
            Text(
                when {
                    line.skeinsNeeded == 0 -> "Not used by any pattern"
                    line.skeinsLeft == 0 -> "All stitched (${line.skeinsNeeded} used)"
                    else -> "Needs ${line.skeinsLeft} of ${line.skeinsNeeded} ${if (line.skeinsNeeded == 1) "skein" else "skeins"}"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (showProjects && line.projects.isNotEmpty()) {
                Text("In: ${line.projects.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Have", style = MaterialTheme.typography.labelMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = { onOwned(line.owned - 1) }, enabled = line.owned > 0, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.Remove, contentDescription = "One less ${line.thread.label}")
                }
                Text("${line.owned}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(52.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                FilledTonalIconButton(onClick = { onOwned(line.owned + 1) }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = "One more ${line.thread.label}")
                }
            }
            if (line.toBuy > 0) {
                Text("Buy ${line.toBuy}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}
