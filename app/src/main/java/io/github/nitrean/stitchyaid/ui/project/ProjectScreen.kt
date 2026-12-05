package io.github.nitrean.stitchyaid.ui.project

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.plan.StartPoint
import io.github.nitrean.stitchyaid.core.progress.ColorProgress
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.PartPlacement
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.chart.Swatch
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.ConfirmDialog
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.PatternPreview
import io.github.nitrean.stitchyaid.ui.common.PatternThumbnail
import io.github.nitrean.stitchyaid.ui.common.ProjectInfo
import io.github.nitrean.stitchyaid.ui.common.SectionTitle
import io.github.nitrean.stitchyaid.ui.common.TopBarButton
import io.github.nitrean.stitchyaid.ui.home.ThinProgress
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import java.text.NumberFormat

/** Everything about one pattern at a glance, worked out once per change. */
private class ProjectFacts(p: Project) {
    val tracker = ProgressTracker(p)
    val total = tracker.totalStitches
    val done = tracker.doneStitches
    val percent = if (total == 0) 0 else (done * 100L / total).toInt()
    val colours: List<ColorProgress> = tracker.colorProgress().filter { it.total > 0 }
    val finishedColours = colours.count { it.isFinished }
    val today = ProjectInfo.today()
    val weeks = History.weekly(p.history, today, 8)
    val thisWeek = weeks.last()
    val streak = History.streak(p.history, today)
    val days = History.daysStitched(p.history)
    val todayDone = History.doneOn(p.history, today)
    val goalStreak = History.goalStreak(p.history, today, p.dailyGoal)
    val parts = p.pattern.partials.size
    val partsDone = tracker.donePartialCount
    val lines = p.pattern.backstitches.size
    val linesDone = tracker.doneBackstitchCount
}

/**
 * The project page: how far along the pattern is, how many stitches, which colours are
 * finished and the progress over the weeks, with a big Continue stitching button.
 * On a tablet or open foldable the picture and button sit on the left and the figures on the right.
 */
@Composable
fun ProjectScreen(vm: AppViewModel, projectId: String) {
    val p = vm.projects.first { it.id == projectId }
    val facts = remember(p) { ProjectFacts(p) }
    var preview by remember { mutableStateOf(false) }
    var toBin by remember { mutableStateOf(false) }

    AppScaffold(
        title = p.pattern.title,
        onBack = vm::back,
        onHome = null,
        actions = { TopBarButton("Threads", Icons.Outlined.Checklist, { vm.openLibrary(p.id) }) },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 760.dp
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.widthIn(max = 520.dp).weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Overview(vm, p, facts, onPreview = { preview = true }, onBin = { toBin = true })
                    }
                    Column(
                        Modifier.weight(0.58f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Figures(vm, p, facts)
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Overview(vm, p, facts, onPreview = { preview = true }, onBin = { toBin = true })
                    Figures(vm, p, facts)
                }
            }
        }
    }

    if (preview) PatternPreview(p.pattern, p.id to p.updatedAt, p.doneCells) { preview = false }
    if (toBin) {
        ConfirmDialog(
            title = "Move to the Bin?",
            text = "\"${p.pattern.title}\" will go to the Bin. You can put it back from the Bin for 30 days.",
            confirmText = "Move to Bin",
            cancelText = "Keep it",
            onConfirm = { toBin = false; vm.home(); vm.moveToBin(p.id) },
            onCancel = { toBin = false },
        )
    }
}

/** The picture, the big Continue button, and the quieter actions. */
@Composable
private fun Overview(vm: AppViewModel, p: Project, facts: ProjectFacts, onPreview: () -> Unit, onBin: () -> Unit) {
    Box(Modifier.fillMaxWidth().clickable(onClickLabel = "Show the pattern full screen", onClick = onPreview)) {
        PatternThumbnail(p.pattern, key = p.id to p.updatedAt, done = p.doneCells, height = 300.dp)
    }
    val finished = facts.total > 0 && facts.done >= facts.total
    Button(onClick = { vm.openChart(p.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp)) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            when {
                finished -> "Open the pattern"
                facts.done == 0 -> "Start stitching"
                else -> "Continue stitching"
            },
            style = MaterialTheme.typography.titleLarge,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onPreview, modifier = Modifier.weight(1f).heightIn(min = Sizes.TouchTarget)) {
            Icon(Icons.Filled.Fullscreen, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Full screen", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        TextButton(onClick = onBin, modifier = Modifier.weight(1f).heightIn(min = Sizes.TouchTarget)) {
            Icon(Icons.Filled.Delete, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Move to Bin", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
    Text(planText(p), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(ProjectInfo.sizeText(p) + " · ${p.pattern.fabricCount}-count fabric", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (p.pattern.designer.isNotBlank()) Text("Designed by ${p.pattern.designer}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (p.pattern.notes.isNotBlank()) Text(p.pattern.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    StitchAlong(vm, p)
}

/** Today's stitches against the stitcher's own daily goal, which they set here with big buttons. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun DailyGoal(vm: AppViewModel, p: Project, facts: ProjectFacts) {
    val nf = NumberFormat.getIntegerInstance()
    var editing by remember { mutableStateOf(false) }
    val goal = p.dailyGoal
    Panel(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(10.dp))
            Text("Daily goal", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { editing = !editing }, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                Text(if (editing) "Done" else if (goal > 0) "Change" else "Set a goal", style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (goal > 0) {
            val met = facts.todayDone >= goal
            Text(
                if (met) "Goal met today: ${nf.format(facts.todayDone)} stitches. Well done!"
                else "Today: ${nf.format(facts.todayDone)} of ${nf.format(goal)} stitches",
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(8.dp))
            ThinProgress((facts.todayDone.toFloat() / goal).coerceAtMost(1f))
            if (facts.goalStreak > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Goal met ${facts.goalStreak} day${if (facts.goalStreak == 1) "" else "s"} in a row",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (!editing) {
            Text(
                "Pick how many stitches you'd like to do each day, and see how today is going.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (editing) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { vm.setDailyGoal(p.id, (goal - 10).coerceAtLeast(0)) }, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                    Text("− 10", style = MaterialTheme.typography.titleMedium)
                }
                Text(if (goal == 0) "No goal" else "${nf.format(goal)} a day", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { vm.setDailyGoal(p.id, goal + 10) }, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                    Text("+ 10", style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in listOf(25, 50, 100, 200, 500)) {
                    FilterChip(
                        selected = goal == n,
                        onClick = { vm.setDailyGoal(p.id, n) },
                        label = { Text(n.toString(), style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.heightIn(min = 52.dp),
                    )
                }
                if (goal > 0) {
                    FilterChip(selected = false, onClick = { vm.setDailyGoal(p.id, 0) }, label = { Text("No goal", style = MaterialTheme.typography.labelLarge) }, modifier = Modifier.heightIn(min = 52.dp))
                }
            }
        }
    }
}

/**
 * Stitch-alongs: the designer sends the pattern in parts. Each new part is added to this
 * project, so the chart grows and finished stitches stay finished.
 */
@Composable
private fun StitchAlong(vm: AppViewModel, p: Project) {
    var choosing by remember { mutableStateOf(false) }
    var placement by remember { mutableStateOf(PartPlacement.AUTO) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.addPart(p.id, uri, placement)
    }
    SectionTitle("Stitch-along")
    Panel(modifier = Modifier.fillMaxWidth()) {
        if (p.parts.isEmpty()) {
            Text(
                "Stitching a pattern that comes out in parts? Add each new part here. The chart grows, and everything you've stitched stays marked.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text("Part 1: ${p.sourceFileName.ifBlank { "the first part" }}", style = MaterialTheme.typography.bodyLarge)
            p.parts.forEachIndexed { i, part ->
                Spacer(Modifier.height(6.dp))
                Text("Part ${i + 2}: ${part.name}", style = MaterialTheme.typography.bodyLarge)
                Text(part.how, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.TouchTarget)) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Add the next part", style = MaterialTheme.typography.labelLarge)
        }
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("Where does the new part go?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (pl in PartPlacement.entries) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { placement = pl }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = placement == pl, onClick = { placement = pl })
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(pl.label, style = MaterialTheme.typography.bodyLarge)
                                Text(pl.help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { choosing = false; picker.launch(arrayOf("*/*")) }, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                    Text("Choose the file")
                }
            },
            dismissButton = {
                TextButton(onClick = { choosing = false }, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) { Text("Cancel") }
            },
        )
    }
}

private fun planText(p: Project): String {
    val s = p.plan
    if (!s.confirmed && CountHelper.isNew(p)) return "You'll choose how to stitch it when you start."
    val start = when (s.start) {
        StartPoint.CHOSEN -> "from the square you picked"
        StartPoint.CENTRE -> "from the centre"
        else -> "from the ${s.start.label.lowercase()}"
    }
    val area = if (s.hasArea) {
        val a = s.area!!
        ", in your working area (rows ${a[1] + 1}–${a[3] + 1}, columns ${a[0] + 1}–${a[2] + 1})"
    } else ""
    return "Stitching ${s.strategy.label.lowercase()}, $start$area."
}

private object CountHelper {
    fun isNew(p: Project): Boolean = p.doneCells.all { it == 0L }
}

/** Completion, counts, the weeks, and the colours. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun Figures(vm: AppViewModel, p: Project, facts: ProjectFacts) {
    val nf = NumberFormat.getIntegerInstance()
    Panel(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${facts.percent}%", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text("done", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
        }
        Spacer(Modifier.height(10.dp))
        ThinProgress(facts.percent / 100f)
        Spacer(Modifier.height(10.dp))
        Text(
            "${nf.format(facts.done)} of ${nf.format(facts.total)} stitches · ${nf.format(facts.total - facts.done)} to go",
            style = MaterialTheme.typography.bodyLarge,
        )
        if (facts.parts > 0 || facts.lines > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                listOfNotNull(
                    if (facts.parts > 0) "Part stitches ${nf.format(facts.partsDone)} of ${nf.format(facts.parts)}" else null,
                    if (facts.lines > 0) "Backstitch ${nf.format(facts.linesDone)} of ${nf.format(facts.lines)} lines" else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    DailyGoal(vm, p, facts)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = 3) {
        val m = Modifier.weight(1f).widthIn(min = 150.dp)
        Figure("Colours finished", "${facts.finishedColours} of ${facts.colours.size}", m)
        Figure("This week", nf.format(facts.thisWeek), m)
        Figure("Days stitched", nf.format(facts.days), m)
        Figure("Days in a row", nf.format(facts.streak), m)
        Figure("Last 8 weeks", nf.format(facts.weeks.sum()), m)
        Figure("Best week", nf.format(facts.weeks.maxOrNull() ?: 0), m)
    }

    SectionTitle("Your progress over the weeks")
    Panel(modifier = Modifier.fillMaxWidth()) {
        if (facts.weeks.all { it == 0 }) {
            Text(
                "Each week's stitches will show here as you stitch.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            WeekBars(facts.weeks)
        }
    }

    val todo = facts.colours.filter { !it.isFinished }
    val done = facts.colours.filter { it.isFinished }
    SectionTitle("Colours still to stitch (${todo.size})")
    Panel(modifier = Modifier.fillMaxWidth(), padding = 8.dp) {
        if (todo.isEmpty()) Text("All colours are finished.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(12.dp))
        for (cp in todo.sortedBy { it.remaining }) ColourLine(p, cp)
    }
    if (done.isNotEmpty()) {
        SectionTitle("Finished colours (${done.size})")
        Panel(modifier = Modifier.fillMaxWidth(), padding = 8.dp) {
            for (cp in done) ColourLine(p, cp)
        }
    }
}

@Composable
private fun Figure(label: String, value: String, modifier: Modifier) {
    Panel(modifier = modifier, padding = 16.dp) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Stitches per week for the last eight weeks, with the number above each bar. */
@Composable
private fun WeekBars(weeks: List<Int>) {
    val max = (weeks.maxOrNull() ?: 0).coerceAtLeast(1)
    val bar = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val description = weeks.mapIndexed { i, n -> "${weekLabel(i, weeks.size)}: $n stitches" }.joinToString(", ")
    Column(Modifier.semantics { contentDescription = description }) {
        Row(Modifier.fillMaxWidth().height(200.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            weeks.forEachIndexed { i, n ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    Text(if (n == 0) "" else compact(n), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    Canvas(Modifier.fillMaxWidth().weight(1f)) {
                        val r = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        drawRoundRect(track, Offset.Zero, size, r)
                        val h = size.height * n / max
                        if (n > 0) drawRoundRect(if (i == weeks.lastIndex) bar else bar.copy(alpha = 0.55f), Offset(0f, size.height - h), Size(size.width, h), r)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            Text("8 weeks ago", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("This week", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

private fun weekLabel(i: Int, n: Int): String = when (val ago = n - 1 - i) {
    0 -> "This week"
    1 -> "Last week"
    else -> "$ago weeks ago"
}

private fun compact(n: Int): String = if (n >= 10_000) "${n / 1000}k" else n.toString()

@Composable
private fun ColourLine(p: Project, cp: ColorProgress) {
    val entry = p.pattern.palette[cp.color]
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Swatch(entry.thread.rgb, entry.symbol, 44, entry.symbolMask)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${entry.thread.label}  ${entry.thread.name}", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!cp.isFinished) {
                ThinProgress(cp.done.toFloat() / cp.total)
                Text("${cp.remaining} of ${cp.total} left", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (cp.isFinished) {
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Filled.CheckCircle, contentDescription = "Finished", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        }
    }
}
