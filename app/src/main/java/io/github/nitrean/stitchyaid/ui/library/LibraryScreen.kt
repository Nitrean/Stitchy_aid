package io.github.nitrean.stitchyaid.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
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
 * The thread reminder: every colour the patterns use, for one pattern or all of them,
 * with a tick box to mark the colours you still need. Colour codes only.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun LibraryScreen(vm: AppViewModel, startProjectId: String?) {
    var projectId by rememberSaveable { mutableStateOf(startProjectId) }
    var onlyTicked by rememberSaveable { mutableStateOf(false) }
    val projects = vm.active
    val selected = projects.firstOrNull { it.id == projectId }
    val needed = vm.needed
    val lines = remember(projects, selected) {
        ThreadUsage.library(if (selected != null) listOf(selected) else projects, emptyMap())
    }
    val shown = if (onlyTicked) lines.filter { it.key in needed } else lines
    val tickedHere = lines.filter { it.key in needed }
    val clipboard = LocalClipboardManager.current

    AppScaffold(title = "Thread reminder", onBack = vm::back, onHome = null) {
        LazyColumn(
            contentPadding = PaddingValues(Sizes.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigChip("All patterns", selected == null) { projectId = null }
                    for (p in projects) BigChip(p.pattern.title, p.id == selected?.id) { projectId = p.id }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Tick the colours you still need, so you remember them next time you're at the shop. Untick a colour once you have it.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${tickedHere.size} of ${lines.size} colours still needed",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BigChip("All colours", !onlyTicked) { onlyTicked = false }
                        BigChip("Still needed", onlyTicked) { onlyTicked = true }
                        LabelButton("Copy ticked colours", Icons.Filled.ContentCopy, {
                            clipboard.setText(AnnotatedString(tickedList(tickedHere)))
                            vm.notice = Notice("Copied", "The ticked colour codes are copied. Paste them into a note or a message.")
                        }, outlined = true, enabled = tickedHere.isNotEmpty())
                    }
                }
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        when {
                            projects.isEmpty() -> "Add a pattern and its colours will show here."
                            onlyTicked -> "Nothing ticked: you have every colour you need."
                            else -> "No colours to show."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            items(shown, key = { it.key }) { line ->
                ThreadRow(line, ticked = line.key in needed, showProjects = selected == null) { vm.toggleNeeded(line.key) }
            }
        }
    }
}

private fun tickedList(lines: List<LibraryLine>): String = buildString {
    appendLine("Threads I still need:")
    for (l in lines) appendLine("${l.thread.label} ${l.thread.name}")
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

/** One colour: swatch, code and name, and a big tick box. The whole row can be tapped. */
@Composable
private fun ThreadRow(line: LibraryLine, ticked: Boolean, showProjects: Boolean, onToggle: () -> Unit) {
    val border = if (ticked) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .background(if (ticked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface, shape)
            .border(border, shape)
            .toggleable(value = ticked, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Swatch(line.thread.rgb, "", 56)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(line.thread.label, style = MaterialTheme.typography.titleMedium)
            Text(line.thread.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showProjects && line.projects.isNotEmpty()) {
                Text(line.projects.joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (ticked) Text("Need it", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        // The row handles the tap, so the box itself only shows the state.
        Checkbox(checked = ticked, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp, end = 8.dp).scale(1.5f))
    }
}
