package io.github.nitrean.stitchyaid.ui.project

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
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
import io.github.nitrean.stitchyaid.core.model.GoalPeriod
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.plan.StartPoint
import io.github.nitrean.stitchyaid.core.progress.ColorProgress
import io.github.nitrean.stitchyaid.core.progress.History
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
    val periodDone = History.doneInPeriod(p.history, today, p.goalPeriod)
    val goalStreak = History.goalStreak(p.history, today, p.dailyGoal, p.goalPeriod)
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
            title = "Delete this pattern?",
            text = "\"${p.pattern.title}\" and all your progress on it will be deleted for good. This can't be undone.",
            confirmText = "Delete",
            cancelText = "Keep it",
            onConfirm = { toBin = false; vm.deletePattern(p.id) },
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
            Text("Delete pattern", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
    Text(planText(p), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(ProjectInfo.sizeText(p) + " · ${p.pattern.fabricCount}-count fabric", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (p.pattern.designer.isNotBlank()) Text("Designed by ${p.pattern.designer}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (p.pattern.notes.isNotBlank()) Text(p.pattern.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Stitches done this day, week or month against the stitcher's own goal. The goal is set
 * here with big buttons, ready-made numbers, or by typing any number.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun DailyGoal(vm: AppViewModel, p: Project, facts: ProjectFacts) {
    val nf = NumberFormat.getIntegerInstance()
    var editing by remember { mutableStateOf(false) }
    val goal = p.dailyGoal
    val period = p.goalPeriod
    val unit = when (period) { GoalPeriod.DAY -> "day"; GoalPeriod.WEEK -> "week"; GoalPeriod.MONTH -> "month" }
    Panel(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(10.dp))
            Text("Stitching goal", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { editing = !editing }, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                Text(if (editing) "Done" else if (goal > 0) "Change" else "Set a goal", style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (goal > 0) {
            val met = facts.periodDone >= goal
            Text(
                if (met) "Goal met: ${nf.format(facts.periodDone)} stitches ${period.now.lowercase()}. Well done!"
                else "${period.now}: ${nf.format(facts.periodDone)} of ${nf.format(goal)} stitches",
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(8.dp))
            ThinProgress((facts.periodDone.toFloat() / goal).coerceAtMost(1f))
            if (facts.goalStreak > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Goal met ${facts.goalStreak} ${unit}${if (facts.goalStreak == 1) "" else "s"} in a row",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (!editing) {
            Text(
                "Pick how many stitches you'd like to do each day, week or month, and see how it's going.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (editing) {
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (pd in GoalPeriod.entries) {
                    FilterChip(
                        selected = period == pd,
                        onClick = { vm.setGoalPeriod(p.id, pd) },
                        label = { Text(pd.label, style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.heightIn(min = 52.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            // Type any number.
            var typed by remember(p.id) { mutableStateOf(if (goal > 0) goal.toString() else "") }
            androidx.compose.runtime.LaunchedEffect(goal) { if ((typed.toIntOrNull() ?: 0) != goal) typed = if (goal > 0) goal.toString() else "" }
            OutlinedTextField(
                value = typed,
                onValueChange = { text ->
                    val digits = text.filter { it.isDigit() }.take(6)
                    typed = digits
                    vm.setDailyGoal(p.id, digits.toIntOrNull() ?: 0)
                },
                label = { Text("Stitches ${period.each}") },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (step in listOf(-100, -10, 10, 100)) {
                    OutlinedButton(
                        onClick = { vm.setDailyGoal(p.id, (goal + step).coerceAtLeast(0)) },
                        modifier = Modifier.weight(1f).heightIn(min = Sizes.TouchTarget),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                    ) {
                        Text(if (step > 0) "+ $step" else "− ${-step}", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in listOf(25, 50, 100, 200, 500, 1000, 5000)) {
                    FilterChip(
                        selected = goal == n,
                        onClick = { vm.setDailyGoal(p.id, n) },
                        label = { Text(nf.format(n), style = MaterialTheme.typography.labelLarge) },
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

    // The weeks only mean something once there are a few days of stitching to show.
    if (facts.days >= MIN_DAYS_FOR_WEEKS) {
        SectionTitle("Your progress over the weeks")
        Panel(modifier = Modifier.fillMaxWidth()) { WeekBars(facts.weeks) }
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

/** Progress over the weeks shows from this many days of stitching on. */
private const val MIN_DAYS_FOR_WEEKS = 3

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
