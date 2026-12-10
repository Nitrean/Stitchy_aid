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
import io.github.nitrean.stitchyaid.ui.common.Fold
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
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
    val knots = p.pattern.knots.size
    val knotsDone = tracker.doneKnotCount
    val minutes = History.totalMinutes(p.history)
    val minutesToday = History.minutesOn(p.history, today)
    val perHour = History.stitchesPerHour(p.history)
    val firstDay = History.firstDay(p.history)
    val finishBy = History.estimatedFinish(p.history, today, total - done)
    /** Every stitch of every kind ticked (rule D2). */
    val finished = tracker.everythingDone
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
            val wide = maxWidth >= Sizes.Expanded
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
    val finished = facts.finished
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
    Fold("Pattern", Icons.Filled.Info, value = ProjectInfo.sizeText(p)) {
        Text("${p.pattern.fabricCount}-count fabric", style = MaterialTheme.typography.bodyMedium)
        if (p.pattern.designer.isNotBlank()) Text(p.pattern.designer, style = MaterialTheme.typography.bodyMedium)
        if (p.pattern.notes.isNotBlank()) Text(p.pattern.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onPreview, modifier = Modifier.weight(1f).heightIn(min = Sizes.TouchTarget)) {
                Icon(Icons.Filled.Fullscreen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Full screen", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            OutlinedButton(onClick = onBin, modifier = Modifier.weight(1f).heightIn(min = Sizes.TouchTarget)) {
                Icon(Icons.Filled.Delete, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Delete", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        OutlinedButton(onClick = { vm.openEditor(p.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.TouchTarget)) {
            Icon(Icons.Filled.Brush, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Fix or recolour", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        val context = androidx.compose.ui.platform.LocalContext.current
        OutlinedButton(onClick = { vm.shareProject(context, p.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.TouchTarget)) {
            Icon(Icons.Filled.Share, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Send to another phone or tablet", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/**
 * Stitches done this day, week or month against the stitcher's own goal. The goal is set
 * here with big buttons, ready-made numbers, or by typing any number.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun DailyGoal(vm: AppViewModel, p: Project, facts: ProjectFacts) {
    val nf = NumberFormat.getIntegerInstance()
    val goal = p.dailyGoal
    val period = p.goalPeriod
    val unit = when (period) { GoalPeriod.DAY -> "day"; GoalPeriod.WEEK -> "week"; GoalPeriod.MONTH -> "month" }
    val summary = if (goal > 0) "${period.now}: ${nf.format(facts.periodDone)} / ${nf.format(goal)}" + (if (facts.periodDone >= goal) " ✓" else "") else "Not set"
    Fold("Goal", Icons.Filled.Flag, value = summary) {
        if (goal > 0) {
            ThinProgress((facts.periodDone.toFloat() / goal).coerceAtMost(1f))
            if (facts.goalStreak > 0) Text("${facts.goalStreak} ${unit}${if (facts.goalStreak == 1) "" else "s"} in a row ✓", style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (pd in GoalPeriod.entries) {
                FilterChip(
                    selected = period == pd,
                    onClick = { vm.setGoalPeriod(p.id, pd) },
                    label = { Text(pd.label, style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.heightIn(min = 56.dp),
                )
            }
        }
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
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in listOf(25, 50, 100, 200, 500, 1000, 5000)) {
                FilterChip(
                    selected = goal == n,
                    onClick = { vm.setDailyGoal(p.id, n) },
                    label = { Text(nf.format(n), style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.heightIn(min = 56.dp),
                )
            }
            if (goal > 0) {
                FilterChip(
                    selected = false, onClick = { vm.setDailyGoal(p.id, 0) },
                    label = { Text("No goal", style = MaterialTheme.typography.labelLarge) },
                    leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                    modifier = Modifier.heightIn(min = 56.dp),
                )
            }
        }
    }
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
            "${nf.format(facts.done)} / ${nf.format(facts.total)} stitches",
            style = MaterialTheme.typography.bodyLarge,
        )
        if (facts.parts > 0 || facts.lines > 0 || facts.knots > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                listOfNotNull(
                    if (facts.parts > 0) "Part stitches ${nf.format(facts.partsDone)} / ${nf.format(facts.parts)}" else null,
                    if (facts.lines > 0) "Backstitch ${nf.format(facts.linesDone)} / ${nf.format(facts.lines)}" else null,
                    if (facts.knots > 0) "Knots & beads ${nf.format(facts.knotsDone)} / ${nf.format(facts.knots)}" else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    DailyGoal(vm, p, facts)
    TimeAndFinish(p, facts)
    if (facts.firstDay != null) StitchingCalendar(p, facts)
    Photos(vm, p)
    ThreadsShort(vm, p)
    FabricSize(p)
    Fold("Numbers", Icons.Filled.Insights, value = "${nf.format(facts.days)} days stitched · ${nf.format(facts.streak)} in a row") {
      FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = 3) {
        val m = Modifier.weight(1f).widthIn(min = 140.dp)
        Figure("Colours finished", "${facts.finishedColours} of ${facts.colours.size}", m)
        Figure("This week", nf.format(facts.thisWeek), m)
        Figure("Days stitched", nf.format(facts.days), m)
        Figure("Days in a row", nf.format(facts.streak), m)
        Figure("Last 8 weeks", nf.format(facts.weeks.sum()), m)
        Figure("Best week", nf.format(facts.weeks.maxOrNull() ?: 0), m)
      }
    }

    // The weeks only mean something once there are a few days of stitching to show.
    if (facts.days >= MIN_DAYS_FOR_WEEKS) {
        Fold("Weeks", Icons.Filled.BarChart, value = "This week: ${nf.format(facts.thisWeek)}") { WeekBars(facts.weeks) }
    }

    val todo = facts.colours.filter { !it.isFinished }
    val done = facts.colours.filter { it.isFinished }
    if (todo.isNotEmpty()) {
        Fold("Colours to go", Icons.Filled.Palette, value = "${todo.size}") {
            for (cp in todo.sortedBy { it.remaining }) ColourLine(p, cp)
        }
    }
    if (done.isNotEmpty()) {
        Fold("Finished colours", Icons.Filled.CheckCircle, value = "${done.size}") {
            for (cp in done) ColourLine(p, cp)
        }
    }
}

/** Time spent, stitches an hour, when it was started and when it should be (or was) finished. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun TimeAndFinish(p: Project, facts: ProjectFacts) {
    val nf = NumberFormat.getIntegerInstance()
    val finishedOn = p.finishedAt?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
    val summary = when {
        finishedOn != null -> "Finished ${dateText(finishedOn)}"
        facts.finishBy != null -> "${hoursText(facts.minutes)} · should finish about ${dateText(java.time.LocalDate.ofEpochDay(facts.finishBy))}"
        else -> hoursText(facts.minutes)
    }
    Fold("Time", Icons.Filled.Timer, value = summary) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = 3) {
            val m = Modifier.weight(1f).widthIn(min = 140.dp)
            Figure("Time stitching", hoursText(facts.minutes), m)
            Figure("Today", hoursText(facts.minutesToday), m)
            if (facts.perHour > 0) Figure("Stitches an hour", nf.format(facts.perHour), m)
            facts.firstDay?.let { Figure("Started", dateText(java.time.LocalDate.ofEpochDay(it)), m) }
            when {
                finishedOn != null -> Figure("Finished", dateText(finishedOn), m)
                facts.finishBy != null -> Figure("Finished about", dateText(java.time.LocalDate.ofEpochDay(facts.finishBy)), m)
            }
        }
        if (finishedOn == null && facts.finishBy == null) {
            Text("The finish date shows once you've stitched for a day or two.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (finishedOn == null) {
            Text("At your pace over the last four weeks.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun hoursText(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

private fun dateText(d: java.time.LocalDate): String =
    d.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))

/** A month at a time: every day with stitching is coloured, darker for more stitches. */
@Composable
private fun StitchingCalendar(p: Project, facts: ProjectFacts) {
    var monthStart by remember(p.id) { mutableStateOf(java.time.LocalDate.ofEpochDay(facts.today).withDayOfMonth(1)) }
    val days = remember(p.history, monthStart) { History.month(p.history, monthStart.toEpochDay()) }
    val stitchedDays = days.count { it > 0 }
    val title = monthStart.format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy"))
    Fold("Calendar", Icons.Filled.CalendarMonth, value = "$title: $stitchedDays days") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { monthStart = monthStart.minusMonths(1) }, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) { Text("‹ Earlier", style = MaterialTheme.typography.labelLarge) }
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = { monthStart = monthStart.plusMonths(1) },
                enabled = monthStart.plusMonths(1).toEpochDay() <= facts.today,
                modifier = Modifier.heightIn(min = Sizes.TouchTarget),
            ) { Text("Later ›", style = MaterialTheme.typography.labelLarge) }
        }
        val max = (days.maxOrNull() ?: 0).coerceAtLeast(1)
        val lead = monthStart.dayOfWeek.value - 1 // Weeks start on Monday.
        val cells = lead + days.size
        val primary = MaterialTheme.colorScheme.primary
        Row(Modifier.fillMaxWidth()) {
            for (d in listOf("M", "T", "W", "T", "F", "S", "S")) Text(d, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        }
        for (week in 0 until (cells + 6) / 7) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (dow in 0 until 7) {
                    val i = week * 7 + dow - lead
                    Box(Modifier.weight(1f).height(44.dp), contentAlignment = Alignment.Center) {
                        if (i in days.indices) {
                            val n = days[i]
                            val isToday = monthStart.toEpochDay() + i == facts.today
                            val bg = if (n > 0) primary.copy(alpha = 0.25f + 0.75f * n / max) else MaterialTheme.colorScheme.surfaceContainerHigh
                            Box(
                                Modifier.fillMaxSize().background(bg, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                    .then(if (isToday) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)) else Modifier)
                                    .semantics { contentDescription = "${i + 1}: $n stitches" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = if (n > 0 && n * 2 > max) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A warning when the sewing box is short of a thread this pattern still needs. */
@Composable
private fun ThreadsShort(vm: AppViewModel, p: Project) {
    val owned = vm.owned
    // Only for people who keep their sewing box in Threads: with nothing entered there, every
    // thread would show as short, which says nothing.
    if (owned.isEmpty()) return
    val short = remember(p, owned) { io.github.nitrean.stitchyaid.core.threads.ThreadUsage.library(listOf(p), owned).filter { it.projects.isNotEmpty() && it.missing > 0 } }
    if (short.isEmpty()) return
    Panel(modifier = Modifier.fillMaxWidth(), onClick = { vm.openLibrary(p.id) }, color = MaterialTheme.colorScheme.errorContainer) {
        Text("Short of ${short.size} ${if (short.size == 1) "thread" else "threads"}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        Text(
            short.take(6).joinToString(", ") { "${it.thread.label} × ${it.missing}" } + if (short.size > 6) "…" else "",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer,
        )
        Text("Tap to see your threads.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

/** How big the finished piece is and how much fabric to cut, for any fabric. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun FabricSize(p: Project) {
    var count by remember(p.id) { mutableStateOf(p.pattern.fabricCount) }
    var overTwo by remember(p.id) { mutableStateOf(false) }
    var inches by remember { mutableStateOf(java.util.Locale.getDefault().country in setOf("US", "LR", "MM")) }
    // Starts on the first margin offered (5 cm or 2 in), so one of the margin buttons is always picked.
    var margin by remember(p.id) { mutableStateOf(if (inches) 2 * 2.54 else 5.0) }
    val s = io.github.nitrean.stitchyaid.core.threads.FabricCalculator.size(p.pattern.width, p.pattern.height, count, overTwo, margin)
    fun f(cm: Double, inch: Double) = if (inches) "%.1f in".format(inch) else "%.1f cm".format(cm)
    val fabricText = "${f(s.fabricCmW, s.fabricInW)} × ${f(s.fabricCmH, s.fabricInH)}"
    Fold("Fabric", Icons.Filled.Straighten, value = "Cut $fabricText") {
        Text("Finished size ${f(s.designCmW, s.designInW)} × ${f(s.designCmH, s.designInH)}", style = MaterialTheme.typography.titleMedium)
        Text("Fabric to cut $fabricText", style = MaterialTheme.typography.titleMedium)
        Text("Count", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in listOf(11, 14, 16, 18, 22, 25, 28, 32, 36)) FilterChip(
                selected = count == n, onClick = { count = n },
                label = { Text("$n", style = MaterialTheme.typography.labelLarge) }, modifier = Modifier.heightIn(min = 56.dp),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !overTwo, onClick = { overTwo = false }, label = { Text("Aida, over one", style = MaterialTheme.typography.labelLarge) }, modifier = Modifier.heightIn(min = 56.dp))
            FilterChip(selected = overTwo, onClick = { overTwo = true }, label = { Text("Linen or evenweave, over two", style = MaterialTheme.typography.labelLarge) }, modifier = Modifier.heightIn(min = 56.dp))
        }
        Text("Margin on each side", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val options = if (inches) listOf(2.0, 3.0, 4.0).map { it * 2.54 to "${it.toInt()} in" } else listOf(5.0, 7.5, 10.0).map { it to "${if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()} cm" }
            for ((cm, label) in options) FilterChip(
                selected = kotlin.math.abs(margin - cm) < 0.01, onClick = { margin = cm },
                label = { Text(label, style = MaterialTheme.typography.labelLarge) }, modifier = Modifier.heightIn(min = 56.dp),
            )
            FilterChip(selected = inches, onClick = { inches = !inches; margin = if (inches) 2 * 2.54 else 5.0 }, label = { Text("Inches", style = MaterialTheme.typography.labelLarge) }, modifier = Modifier.heightIn(min = 56.dp))
        }
    }
}

/** Progress photos: take one or pick one, see them all, newest first. */
@Composable
private fun Photos(vm: AppViewModel, p: Project) {
    val camera = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok -> vm.progressPhotoTaken(ok) }
    val gallery = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents()) { uris -> if (uris.isNotEmpty()) vm.addProgressPhotos(p.id, uris) }
    var shown by remember { mutableStateOf<io.github.nitrean.stitchyaid.core.model.ProgressPhoto?>(null) }
    Fold("Photos", Icons.Filled.PhotoLibrary, value = if (p.photos.isEmpty()) "None yet" else "${p.photos.size}") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { try { camera.launch(vm.newProgressPhotoUri(p.id)) } catch (e: android.content.ActivityNotFoundException) { vm.noCamera() } },
                modifier = Modifier.weight(1f).heightIn(min = Sizes.TouchTarget),
            ) {
                Icon(Icons.Filled.PhotoCamera, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Take a photo", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            OutlinedButton(onClick = { gallery.launch("image/*") }, modifier = Modifier.weight(1f).heightIn(min = Sizes.TouchTarget)) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add a picture", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(p.photos.reversed().size) { k ->
                val ph = p.photos.reversed()[k]
                PhotoThumb(vm, p.id, ph) { shown = ph }
            }
        }
    }
    shown?.let { ph ->
        PhotoViewer(vm, p.id, ph, onDelete = { vm.deletePhoto(p.id, ph); shown = null }) { shown = null }
    }
}

@Composable
private fun PhotoThumb(vm: AppViewModel, projectId: String, photo: io.github.nitrean.stitchyaid.core.model.ProgressPhoto, onClick: () -> Unit) {
    val image by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, projectId, photo.file) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vm.photos.thumbnail(projectId, photo.file, 400)?.asImageBitmap() }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(140.dp).clickable(onClickLabel = "Show the photo", onClick = onClick)) {
        Box(Modifier.size(140.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            image?.let {
                androidx.compose.foundation.Image(it, contentDescription = "Progress photo", contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)))
            }
        }
        Text(photoDate(photo.takenAt), style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
}

private fun photoDate(ms: Long): String = dateText(java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate())

@Composable
private fun PhotoViewer(vm: AppViewModel, projectId: String, photo: io.github.nitrean.stitchyaid.core.model.ProgressPhoto, onDelete: () -> Unit, onClose: () -> Unit) {
    val image by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, projectId, photo.file) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vm.photos.thumbnail(projectId, photo.file, 2000)?.asImageBitmap() }
    }
    var confirm by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(photoDate(photo.takenAt), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { confirm = true }, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Delete", style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onClose, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                        Icon(Icons.Filled.Close, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Close", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    image?.let { androidx.compose.foundation.Image(it, contentDescription = "Progress photo", contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                }
            }
        }
    }
    if (confirm) {
        ConfirmDialog(
            title = "Delete this photo?",
            text = "The photo will be removed from Needlework for good.",
            confirmText = "Delete",
            cancelText = "Keep it",
            onConfirm = { confirm = false; onDelete() },
            onCancel = { confirm = false },
            dangerous = true,
        )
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
