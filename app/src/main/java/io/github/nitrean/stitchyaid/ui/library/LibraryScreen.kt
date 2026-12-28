package io.github.nitrean.stitchyaid.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GridView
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.threads.LibraryLine
import io.github.nitrean.stitchyaid.core.threads.ThreadUsage
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.chart.Swatch
import io.github.nitrean.stitchyaid.ui.chart.icon
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.Fold
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.MainScaffold
import io.github.nitrean.stitchyaid.ui.common.PageTabs
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.PickChip
import io.github.nitrean.stitchyaid.ui.common.PickRow
import io.github.nitrean.stitchyaid.ui.common.SmallStep
import io.github.nitrean.stitchyaid.ui.edit.ThreadPicker
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import io.github.nitrean.stitchyaid.ui.theme.roomy
import kotlin.math.min

/** The three lists on the Threads screen. */
private enum class ThreadTab(val label: String) { ALL("All"), BUY("To buy"), BOX("My box") }

/**
 * Threads: every colour the patterns use, for one pattern or all of them. Three lists: all of them,
 * the ones to buy, and the ones in the sewing box. Each row has the count in the box with − and +.
 */
@Composable
fun LibraryScreen(vm: AppViewModel, startProjectId: String?) {
    if (startProjectId == null) MainScaffold(vm.nav, "Threads") { Threads(vm, null) }
    else AppScaffold("Threads", onBack = vm.nav::back, subtitle = vm.store[startProjectId]?.pattern?.title) { Threads(vm, startProjectId) }
}

@Composable
private fun Threads(vm: AppViewModel, startProjectId: String?) {
    var projectId by rememberSaveable { mutableStateOf(startProjectId) }
    var tab by rememberSaveable { mutableStateOf(ThreadTab.ALL) }
    var adding by remember { mutableStateOf(false) }
    val projects = vm.store.active
    val selected = projects.firstOrNull { it.id == projectId }
    val needed = vm.threads.needed
    val owned = vm.threads.owned
    val lines = remember(projects, selected, owned) { ThreadUsage.library(if (selected != null) listOf(selected) else projects, owned) }
    val used = lines.filter { it.used }
    val toBuy = ThreadUsage.toBuy(lines, needed)
    val shown = when (tab) {
        ThreadTab.ALL -> if (selected != null) used else lines
        ThreadTab.BUY -> toBuy
        ThreadTab.BOX -> lines.filter { it.owned > 0 }
    }
    val clipboard = LocalClipboardManager.current

    LazyVerticalGrid(
        columns = GridCells.Adaptive(330.dp.roomy()),
        contentPadding = PaddingValues(start = Sizes.ScreenPadding, end = Sizes.ScreenPadding, top = 4.dp, bottom = Sizes.ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(Sizes.Gap),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        fun wide(content: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }) { content() }
        wide {
            PageTabs(listOf("All", if (toBuy.isEmpty()) "To buy" else "To buy (${toBuy.size})", "My box"), tab.ordinal, { tab = ThreadTab.entries[it] })
        }
        if (projects.size > 1 && tab != ThreadTab.BOX) wide {
            Fold("Pattern", Icons.Filled.GridView, value = selected?.pattern?.title ?: "All patterns") { close ->
                PickRow(listOf(null) + projects, selected, { it?.pattern?.title ?: "All patterns" }, { projectId = it?.id; close() })
            }
        }
        when (tab) {
            ThreadTab.ALL -> if (owned.isEmpty() && used.isNotEmpty()) wide {
                Text("Use + to count the skeins you have. Needlework then shows what you're short of.", style = MaterialTheme.typography.bodyLarge)
            }
            ThreadTab.BUY -> if (toBuy.isNotEmpty()) wide {
                LabelButton("Copy the shopping list", Icons.Filled.ContentCopy, {
                    clipboard.setText(AnnotatedString(shoppingList(toBuy)))
                    vm.messages.tell("Copied", "Paste it into a note or message.")
                }, modifier = Modifier.fillMaxWidth())
            }
            ThreadTab.BOX -> wide { LabelButton("Add a thread I have", Icons.Filled.Add, { adding = true }, modifier = Modifier.fillMaxWidth()) }
        }
        if (shown.isEmpty()) wide {
            Text(
                when (tab) {
                    ThreadTab.ALL -> "The threads your patterns use will show here."
                    ThreadTab.BUY -> "Nothing to buy. Tap Buy on a thread to put it on this list."
                    ThreadTab.BOX -> "Your sewing box is empty."
                },
                style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 12.dp),
            )
        }
        items(shown, key = { it.key }) { line ->
            ThreadRow(
                line, ticked = line.key in needed, showProjects = selected == null,
                onToggle = { vm.threads.toggleNeeded(line.key) },
                onOwned = { n -> vm.threads.setOwned(line.key, n) },
            )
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

/** One colour: swatch, number and name, what's needed, the count in the box, and Buy. */
@Composable
private fun ThreadRow(line: LibraryLine, ticked: Boolean, showProjects: Boolean, onToggle: () -> Unit, onOwned: (Int) -> Unit) {
    Panel(Modifier.fillMaxWidth(), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Swatch(line.thread.rgb, "", 52)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(line.thread.label, style = MaterialTheme.typography.titleMedium)
                Text(line.thread.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            PickChip("Buy", ticked, onToggle, icon = Icons.Filled.AddShoppingCart)
        }
        if (line.used) {
            Text(
                when {
                    line.short -> "Short by ${line.missing}: needs ${skeins(line.skeinsLeft)}"
                    line.skeinsLeft == 0 -> "All stitched ✓"
                    else -> "Needs ${skeins(line.skeinsLeft)}"
                },
                style = MaterialTheme.typography.titleSmall,
                color = if (line.short) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (showProjects) Text(line.projects.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("In my box", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            SmallStep("−", "One less ${line.thread.label}", line.owned > 0) { onOwned(line.owned - 1) }
            Text("${line.owned}", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 48.dp))
            SmallStep("+", "One more ${line.thread.label}") { onOwned(line.owned + 1) }
        }
    }
}

private fun skeins(n: Int) = "$n ${if (n == 1) "skein" else "skeins"}"
