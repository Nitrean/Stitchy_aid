package io.github.nitrean.stitchyaid.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.threads.LibraryLine
import io.github.nitrean.stitchyaid.core.threads.ThreadUsage
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.app.Notice
import io.github.nitrean.stitchyaid.ui.chart.Swatch
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.Fold
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.edit.ThreadPicker
import io.github.nitrean.stitchyaid.ui.theme.Sizes

/**
 * Threads: every colour the patterns use, for one pattern or all of them, with how many skeins
 * are needed, how many are in the sewing box, and a tick box for the shopping list.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun LibraryScreen(vm: AppViewModel, startProjectId: String?) {
    var projectId by rememberSaveable { mutableStateOf(startProjectId) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var adding by remember { mutableStateOf(false) }
    val projects = vm.store.active
    val selected = projects.firstOrNull { it.id == projectId }
    val needed = vm.threads.needed
    val owned = vm.threads.owned
    val lines = remember(projects, selected, owned) {
        val all = ThreadUsage.library(if (selected != null) listOf(selected) else projects, owned)
        if (selected != null) all.filter { it.used } else all
    }
    val short = lines.filter { it.short }
    val shown = when (filter) {
        "need" -> lines.filter { it.key in needed }
        "short" -> short
        else -> lines
    }
    val toBuy = ThreadUsage.toBuy(lines, needed)
    val clipboard = LocalClipboardManager.current

    AppScaffold(title = "Threads", onBack = vm.nav::back, onHome = null) {
        LazyColumn(
            contentPadding = PaddingValues(Sizes.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Fold("Pattern", Icons.Filled.Inventory2, value = selected?.pattern?.title ?: "All patterns") { close ->
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BigChip("All patterns", selected == null) { projectId = null; close() }
                        for (p in projects) BigChip(p.pattern.title, p.id == selected?.id) { projectId = p.id; close() }
                    }
                }
            }
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BigChip("All (${lines.size})", filter == "all") { filter = "all" }
                    if (owned.isNotEmpty()) BigChip("Short (${short.size})", filter == "short") { filter = "short" }
                    BigChip("Ticked (${lines.count { it.key in needed }})", filter == "need") { filter = "need" }
                    LabelButton("Copy list", Icons.Filled.ContentCopy, {
                        clipboard.setText(AnnotatedString(shoppingList(toBuy)))
                        vm.messages.notice = Notice("Copied", "Paste it into a note or message.")
                    }, outlined = true, enabled = toBuy.isNotEmpty())
                    LabelButton("Add a thread I have", Icons.Filled.Add, { adding = true }, outlined = true)
                }
            }
            if (owned.isEmpty() && lines.any { it.used } && filter == "all") {
                item {
                    Text(
                        "Add the threads you already have, and Needlework will show which ones you're short of.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            if (short.isNotEmpty() && filter == "all") {
                item {
                    Text(
                        "You're short of ${short.size} ${if (short.size == 1) "thread" else "threads"} for what's left to stitch.",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        when {
                            projects.isEmpty() -> "No patterns yet."
                            filter == "short" -> "You have enough of everything ✓"
                            filter == "need" -> "Nothing ticked."
                            else -> "No colours."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            items(shown, key = { it.key }) { line ->
                ThreadRow(
                    line, ticked = line.key in needed, showProjects = selected == null,
                    onToggle = { vm.threads.toggleNeeded(line.key) },
                    onOwned = { n -> vm.threads.setOwned(line.key, n) },
                )
            }
        }
    }
    if (adding) {
        ThreadPicker("Add a thread I have", onPick = { t ->
            val key = ThreadUsage.key(t)
            vm.threads.setOwned(key, (owned[key] ?: 0) + 1)
            adding = false
        }) { adding = false }
    }
}

private fun shoppingList(lines: List<LibraryLine>): String = buildString {
    appendLine("Threads to buy:")
    for (l in lines) {
        val n = l.missing
        appendLine("${l.thread.label} ${l.thread.name}" + if (n > 0) " × $n" else "")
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

/** One colour: swatch, code and name, skeins needed and in the box, and a big tick box. */
@Composable
private fun ThreadRow(line: LibraryLine, ticked: Boolean, showProjects: Boolean, onToggle: () -> Unit, onOwned: (Int) -> Unit) {
    val border = if (ticked) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (ticked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface, shape)
            .border(border, shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp)
                .toggleable(value = ticked, role = Role.Checkbox, onValueChange = { onToggle() })
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Swatch(line.thread.rgb, "", 56)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(line.thread.label, style = MaterialTheme.typography.titleMedium)
                Text(line.thread.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (showProjects && line.used) {
                    Text(line.projects.joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // The row handles the tap, so the box itself only shows the state.
            Checkbox(checked = ticked, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp, end = 8.dp).scale(1.5f))
        }
        // What's needed on its own line, then the box count with its buttons: side by side they
        // didn't fit a phone and the words broke into single letters.
        if (line.used) {
            Text(
                "Needed: ${line.skeinsLeft} of ${line.skeinsNeeded} ${if (line.skeinsNeeded == 1) "skein" else "skeins"}" +
                    if (line.short) " · short by ${line.missing}" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = if (line.short) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("In my box", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { onOwned(line.owned - 1) }, enabled = line.owned > 0, modifier = Modifier.heightIn(min = 56.dp)) { Text("−", style = MaterialTheme.typography.titleMedium) }
            Text("${line.owned}", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 40.dp))
            OutlinedButton(onClick = { onOwned(line.owned + 1) }, modifier = Modifier.heightIn(min = 56.dp)) { Text("+", style = MaterialTheme.typography.titleMedium) }
        }
    }
}
