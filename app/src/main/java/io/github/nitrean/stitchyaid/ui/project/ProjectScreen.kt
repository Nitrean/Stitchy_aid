package io.github.nitrean.stitchyaid.ui.project

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.GoalPeriod
import io.github.nitrean.stitchyaid.core.model.ProgressPhoto
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.progress.ColorProgress
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.ProjectSummary
import io.github.nitrean.stitchyaid.core.threads.FabricCalculator
import io.github.nitrean.stitchyaid.core.threads.ThreadUsage
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.chart.Swatch
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.BigButton
import io.github.nitrean.stitchyaid.ui.common.ConfirmDialog
import io.github.nitrean.stitchyaid.ui.common.FactRow
import io.github.nitrean.stitchyaid.ui.common.FitText
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.PageTabs
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.PatternPreview
import io.github.nitrean.stitchyaid.ui.common.PatternThumbnail
import io.github.nitrean.stitchyaid.ui.common.PickRow
import io.github.nitrean.stitchyaid.ui.common.SmallStep
import io.github.nitrean.stitchyaid.ui.home.ThinProgress
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import io.github.nitrean.stitchyaid.ui.theme.fitsTwoPanes
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The pages of a pattern, one tap apart. */
private enum class ProjectTab(val label: String) { PROGRESS("Progress"), COLOURS("Colours"), DIARY("Diary"), DETAILS("Details") }

/**
 * A pattern's page. Its picture, how far along it is and Continue stitching always show; the rest
 * is on four tabs, so nothing is far down a long page. On an open foldable or tablet the picture
 * and button stay on the left and the tabs fill the right.
 */
@Composable
fun ProjectScreen(vm: AppViewModel, projectId: String) {
    val p = vm.store.all.first { it.id == projectId }
    val facts = remember(p) { ProjectSummary(p, History.today()) }
    var tab by rememberSaveable(projectId) { mutableStateOf(ProjectTab.PROGRESS) }
    var preview by remember { mutableStateOf(false) }
    val tabs: @Composable () -> Unit = {
        PageTabs(ProjectTab.entries.map { it.label }, tab.ordinal, { tab = ProjectTab.entries[it] })
    }
    val page: @Composable () -> Unit = {
        when (tab) {
            ProjectTab.PROGRESS -> ProgressPage(vm, p, facts)
            ProjectTab.COLOURS -> ColoursPage(vm, p, facts)
            ProjectTab.DIARY -> { StitchingCalendar(p, facts); Photos(vm, p) }
            ProjectTab.DETAILS -> DetailsPage(vm, p)
        }
    }

    AppScaffold(title = p.pattern.title, onBack = vm.nav::back) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val column = Arrangement.spacedBy(Sizes.Gap)
            if (fitsTwoPanes(maxWidth)) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding),
                        verticalArrangement = column,
                    ) {
                        Picture(p, 280.dp) { preview = true }
                        HowFar(facts)
                        ContinueButton(facts) { vm.stitching.open(p.id) }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(Modifier.weight(0.58f).fillMaxHeight()) {
                        Box(Modifier.padding(start = Sizes.ScreenPadding, end = Sizes.ScreenPadding, top = Sizes.ScreenPadding)) { tabs() }
                        // Each tab starts at its top.
                        key(tab) {
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding), verticalArrangement = column) { page() }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding), verticalArrangement = column) {
                        Picture(p, 190.dp) { preview = true }
                        HowFar(facts)
                        tabs()
                        page()
                    }
                    // Always on screen, however far down the page is scrolled.
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Box(Modifier.padding(horizontal = Sizes.ScreenPadding, vertical = 10.dp)) { ContinueButton(facts) { vm.stitching.open(p.id) } }
                }
            }
        }
    }
    if (preview) PatternPreview(p.pattern, p.id to p.updatedAt, p.doneCells, p.donePartials) { preview = false }
}

@Composable
private fun Picture(p: Project, height: Dp, onPreview: () -> Unit) {
    Box(Modifier.fillMaxWidth().clickable(onClickLabel = "Show the pattern full screen", onClick = onPreview)) {
        PatternThumbnail(p.pattern, key = p.id to p.updatedAt, done = p.doneCells, doneParts = p.donePartials, height = height)
    }
}

@Composable
private fun ContinueButton(facts: ProjectSummary, onClick: () -> Unit) = BigButton(
    when {
        facts.finished -> "Open the chart"
        facts.notStarted -> "Start stitching"
        else -> "Continue stitching"
    },
    Icons.Filled.PlayArrow, onClick,
)

/** Percent, a bar, and what's left. */
@Composable
private fun HowFar(facts: ProjectSummary) {
    val nf = NumberFormat.getIntegerInstance()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (facts.finished) "Finished ✓" else "${facts.percent}% done", style = MaterialTheme.typography.headlineSmall)
        ThinProgress(facts.fraction)
        Text("${nf.format(facts.done)} of ${nf.format(facts.total)} stitches", style = MaterialTheme.typography.bodyLarge)
    }
}

/** A titled panel: the building block of the tabs. */
@Composable
private fun Section(title: String, value: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Panel(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        if (value != null) Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

// ---- Progress ------------------------------------------------------------------

@Composable
private fun ProgressPage(vm: AppViewModel, p: Project, facts: ProjectSummary) {
    val nf = NumberFormat.getIntegerInstance()
    Goal(vm, p, facts)
    Section("How it's going") {
        val finishedOn = p.finishedAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
        val finishBy = facts.finishBy?.let { LocalDate.ofEpochDay(it) }
        Column {
            when {
                finishedOn != null -> FactRow("Finished", dateText(finishedOn))
                finishBy != null -> FactRow("Should finish about", dateText(finishBy))
            }
            FactRow("Stitches left", nf.format(facts.left))
            if (facts.parts > 0) FactRow("Part stitches", "${nf.format(facts.partsDone)} of ${nf.format(facts.parts)}")
            if (facts.lines > 0) FactRow("Backstitch", "${nf.format(facts.linesDone)} of ${nf.format(facts.lines)}")
            if (facts.knots > 0) FactRow("Knots and beads", "${nf.format(facts.knotsDone)} of ${nf.format(facts.knots)}")
            FactRow("Colours finished", "${facts.coloursFinished} of ${facts.colours.size}")
            FactRow("Time stitching", hoursText(facts.minutes))
            if (facts.minutesToday > 0) FactRow("Time today", hoursText(facts.minutesToday))
            if (facts.perHour > 0) FactRow("Stitches an hour", nf.format(facts.perHour))
            facts.firstDay?.let { FactRow("Started", dateText(LocalDate.ofEpochDay(it))) }
            FactRow("Days stitched", nf.format(facts.daysStitched))
            FactRow("Days in a row", nf.format(facts.streak))
        }
        if (finishedOn == null && finishBy == null) {
            Text("The finish date shows once you've stitched for a day or two.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    // The weeks only mean something once there are a few days of stitching to show.
    if (facts.daysStitched >= MIN_DAYS_FOR_WEEKS) {
        Section("The last 8 weeks", "This week ${nf.format(facts.thisWeek)}, best week ${nf.format(facts.weeks.maxOrNull() ?: 0)}") { WeekBars(facts.weeks) }
    }
}

/**
 * Stitches done this day, week or month against the stitcher's own goal, with the buttons to
 * change it folded away until they're asked for.
 */
@Composable
private fun Goal(vm: AppViewModel, p: Project, facts: ProjectSummary) {
    val nf = NumberFormat.getIntegerInstance()
    val goal = p.dailyGoal
    val period = p.goalPeriod
    val unit = when (period) { GoalPeriod.DAY -> "day"; GoalPeriod.WEEK -> "week"; GoalPeriod.MONTH -> "month" }
    var changing by rememberSaveable(p.id) { mutableStateOf(false) }
    val summary = if (goal > 0) "${period.now}: ${nf.format(facts.periodDone)} of ${nf.format(goal)}" + (if (facts.periodDone >= goal) " ✓" else "") else "Set how many stitches you'd like to do."
    Section("Goal", summary) {
        if (goal > 0) {
            ThinProgress((facts.periodDone.toFloat() / goal).coerceAtMost(1f))
            if (facts.goalStreak > 0) Text("${facts.goalStreak} ${unit}${if (facts.goalStreak == 1) "" else "s"} in a row ✓", style = MaterialTheme.typography.bodyLarge)
        }
        if (!changing) {
            LabelButton(if (goal > 0) "Change the goal" else "Set a goal", Icons.Filled.Flag, { changing = true }, outlined = true)
            return@Section
        }
        PickRow(GoalPeriod.entries, period, { it.label }, { vm.projectActions.setGoalPeriod(p.id, it) })
        // Type any number.
        var typed by remember(p.id) { mutableStateOf(if (goal > 0) goal.toString() else "") }
        LaunchedEffect(goal) { if ((typed.toIntOrNull() ?: 0) != goal) typed = if (goal > 0) goal.toString() else "" }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallStep("−", "10 fewer", goal > 0) { vm.projectActions.setDailyGoal(p.id, (goal - 10).coerceAtLeast(0)) }
            OutlinedTextField(
                value = typed,
                onValueChange = { text ->
                    val digits = text.filter { it.isDigit() }.take(6)
                    typed = digits
                    vm.projectActions.setDailyGoal(p.id, digits.toIntOrNull() ?: 0)
                },
                label = { Text("Stitches ${period.each}") },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            SmallStep("+", "10 more") { vm.projectActions.setDailyGoal(p.id, goal + 10) }
        }
        PickRow(listOf(25, 50, 100, 200, 500, 1000, 5000), goal, { nf.format(it) }, { vm.projectActions.setDailyGoal(p.id, it) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (goal > 0) LabelButton("No goal", null, { vm.projectActions.setDailyGoal(p.id, 0); changing = false }, outlined = true, modifier = Modifier.weight(1f))
            LabelButton("Done", Icons.Filled.Check, { changing = false }, modifier = Modifier.weight(1f))
        }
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

// ---- Colours -------------------------------------------------------------------

@Composable
private fun ColoursPage(vm: AppViewModel, p: Project, facts: ProjectSummary) {
    ThreadsShort(vm, p)
    LabelButton("Threads to buy and have", Icons.Filled.Inventory2, { vm.nav.openLibrary(p.id) }, outlined = true, modifier = Modifier.fillMaxWidth())
    val (done, todo) = facts.colours.partition { it.isFinished }
    if (todo.isNotEmpty()) Section("Still to stitch", "${todo.size} ${if (todo.size == 1) "colour" else "colours"}") {
        for (cp in todo.sortedBy { it.remaining }) ColourLine(p, cp)
    }
    if (done.isNotEmpty()) Section("Finished", "${done.size} ${if (done.size == 1) "colour" else "colours"}") {
        for (cp in done) ColourLine(p, cp)
    }
}

@Composable
private fun ColourLine(p: Project, cp: ColorProgress) {
    val entry = p.pattern.palette[cp.color]
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Swatch(entry.thread.rgb, entry.symbol, 48, entry.symbolMask)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.thread.label, style = MaterialTheme.typography.titleSmall)
            Text(entry.thread.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        if (cp.isFinished) Icon(Icons.Filled.CheckCircle, contentDescription = "Finished", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        else Text("${cp.remaining} left", style = MaterialTheme.typography.titleSmall)
    }
}

/** A warning when the sewing box is short of a thread this pattern still needs. */
@Composable
private fun ThreadsShort(vm: AppViewModel, p: Project) {
    val owned = vm.threads.owned
    // LibraryLine.short is only true for people who keep their sewing box in Threads.
    val short = remember(p, owned) { ThreadUsage.library(listOf(p), owned).filter { it.short } }
    if (short.isEmpty()) return
    Panel(modifier = Modifier.fillMaxWidth(), onClick = { vm.nav.openLibrary(p.id) }, color = MaterialTheme.colorScheme.errorContainer) {
        Text("Short of ${short.size} ${if (short.size == 1) "thread" else "threads"}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        Text(
            short.take(6).joinToString(", ") { "${it.thread.label} × ${it.missing}" } + if (short.size > 6) "…" else "",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer,
        )
        Text("Tap to see your threads.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

// ---- Diary ---------------------------------------------------------------------

/** A month at a time: every day with stitching is coloured, darker for more stitches. */
@Composable
private fun StitchingCalendar(p: Project, facts: ProjectSummary) {
    var monthStart by remember(p.id) { mutableStateOf(LocalDate.ofEpochDay(facts.today).withDayOfMonth(1)) }
    val days = remember(p.history, monthStart) { History.month(p.history, monthStart.toEpochDay()) }
    val stitchedDays = days.count { it > 0 }
    val title = monthStart.format(DateTimeFormatter.ofPattern("LLLL yyyy"))
    Section("Stitching days", if (stitchedDays == 1) "1 day in $title" else "$stitchedDays days in $title") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SmallStep("‹", "Earlier month") { monthStart = monthStart.minusMonths(1) }
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            SmallStep("›", "Later month", enabled = monthStart.plusMonths(1).toEpochDay() <= facts.today) { monthStart = monthStart.plusMonths(1) }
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
                                Modifier.fillMaxSize().background(bg, RoundedCornerShape(8.dp))
                                    .then(if (isToday) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(8.dp)) else Modifier)
                                    .semantics { contentDescription = "${i + 1}: $n stitches" },
                                contentAlignment = Alignment.Center,
                            ) {
                                FitText("${i + 1}", MaterialTheme.typography.labelLarge, color = if (n > 0 && n * 2 > max) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Progress photos: take one or pick one, see them all, newest first. */
@Composable
private fun Photos(vm: AppViewModel, p: Project) {
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> vm.projectActions.progressPhotoTaken(ok) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> if (uris.isNotEmpty()) vm.projectActions.addProgressPhotos(p.id, uris) }
    var shown by remember { mutableStateOf<ProgressPhoto?>(null) }
    Section("Photos of your work", if (p.photos.isEmpty()) "None yet" else null) {
        if (p.photos.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(p.photos.reversed()) { ph -> PhotoThumb(vm, p.id, ph) { shown = ph } }
        }
        LabelButton("Take a photo", Icons.Filled.PhotoCamera, {
            try { camera.launch(vm.projectActions.newProgressPhotoUri(p.id)) } catch (e: ActivityNotFoundException) { vm.importing.noCamera() }
        }, outlined = true, modifier = Modifier.fillMaxWidth())
        LabelButton("Add a picture", Icons.Filled.PhotoLibrary, { gallery.launch("image/*") }, outlined = true, modifier = Modifier.fillMaxWidth())
    }
    shown?.let { ph ->
        PhotoViewer(vm, p.id, ph, onDelete = { vm.projectActions.deletePhoto(p.id, ph); shown = null }) { shown = null }
    }
}

@Composable
private fun PhotoThumb(vm: AppViewModel, projectId: String, photo: ProgressPhoto, onClick: () -> Unit) {
    val image by produceState<ImageBitmap?>(null, projectId, photo.file) {
        value = withContext(Dispatchers.IO) { vm.photos.thumbnail(projectId, photo.file, 400)?.asImageBitmap() }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(140.dp).clickable(onClickLabel = "Show the photo", onClick = onClick)) {
        Box(Modifier.size(140.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            image?.let {
                Image(it, contentDescription = "Progress photo", contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))
            }
        }
        Text(photoDate(photo.takenAt), style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
}

private fun photoDate(ms: Long): String = dateText(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate())

@Composable
private fun PhotoViewer(vm: AppViewModel, projectId: String, photo: ProgressPhoto, onDelete: () -> Unit, onClose: () -> Unit) {
    val image by produceState<ImageBitmap?>(null, projectId, photo.file) {
        value = withContext(Dispatchers.IO) { vm.photos.thumbnail(projectId, photo.file, 2000)?.asImageBitmap() }
    }
    var confirm by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(photoDate(photo.takenAt), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    LabelButton("Delete", Icons.Filled.Delete, { confirm = true }, outlined = true)
                    Spacer(Modifier.width(8.dp))
                    LabelButton("Close", Icons.Filled.Close, onClose)
                }
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    image?.let { Image(it, contentDescription = "Progress photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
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

// ---- Details -------------------------------------------------------------------

@Composable
private fun DetailsPage(vm: AppViewModel, p: Project) {
    var deleting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Section("The pattern") {
        Column {
            FactRow("Size", "${p.pattern.width} × ${p.pattern.height} stitches")
            FactRow("Colours", "${p.pattern.palette.size}")
            if (p.pattern.designer.isNotBlank()) FactRow("Designer", p.pattern.designer)
        }
        if (p.pattern.notes.isNotBlank()) Text(p.pattern.notes, style = MaterialTheme.typography.bodyLarge)
        LabelButton("Fix or recolour", Icons.Filled.Brush, { vm.editing.open(p.id) }, outlined = true, modifier = Modifier.fillMaxWidth())
        LabelButton("Send to another device", Icons.Filled.Share, { vm.backups.shareProject(context, p.id) }, outlined = true, modifier = Modifier.fillMaxWidth())
    }
    FabricSize(p)
    LabelButton("Delete this pattern", Icons.Filled.Delete, { deleting = true }, outlined = true, modifier = Modifier.fillMaxWidth())
    if (deleting) {
        ConfirmDialog(
            title = "Delete this pattern?",
            text = "\"${p.pattern.title}\" and all your progress on it will be deleted for good. This can't be undone.",
            confirmText = "Delete",
            cancelText = "Keep it",
            onConfirm = { deleting = false; vm.projectActions.deletePattern(p.id) },
            onCancel = { deleting = false },
            dangerous = true,
        )
    }
}

/** How big the finished piece is and how much fabric to cut, for any fabric. */
@Composable
private fun FabricSize(p: Project) {
    var count by remember(p.id) { mutableStateOf(p.pattern.fabricCount) }
    var overTwo by remember(p.id) { mutableStateOf(false) }
    var inches by remember { mutableStateOf(Locale.getDefault().country in setOf("US", "LR", "MM")) }
    var changing by rememberSaveable(p.id) { mutableStateOf(false) }
    // Starts on the first margin offered (5 cm or 2 in), so one of the margin buttons is always picked.
    var margin by remember(p.id) { mutableStateOf(if (inches) 2 * 2.54 else 5.0) }
    val s = FabricCalculator.size(p.pattern.width, p.pattern.height, count, overTwo, margin)
    fun f(cm: Double, inch: Double) = if (inches) "%.1f in".format(inch) else "%.1f cm".format(cm)
    Section("Fabric", "$count-count" + if (overTwo) ", over two" else "") {
        Column {
            FactRow("Finished size", "${f(s.designCmW, s.designInW)} × ${f(s.designCmH, s.designInH)}")
            FactRow("Fabric to cut", "${f(s.fabricCmW, s.fabricInW)} × ${f(s.fabricCmH, s.fabricInH)}")
        }
        if (!changing) {
            LabelButton("Try another fabric", Icons.Filled.Straighten, { changing = true }, outlined = true, modifier = Modifier.fillMaxWidth())
            return@Section
        }
        Text("Count", style = MaterialTheme.typography.titleSmall)
        PickRow(FabricCalculator.COUNTS, count, { "$it" }, { count = it })
        Text("Fabric", style = MaterialTheme.typography.titleSmall)
        PickRow(listOf(false, true), overTwo, { if (it) "Linen or evenweave, over two" else "Aida, over one" }, { overTwo = it })
        Text("Margin on each side", style = MaterialTheme.typography.titleSmall)
        val margins = if (inches) listOf(2.0, 3.0, 4.0).map { it * 2.54 to "${it.toInt()} in" } else listOf(5.0 to "5 cm", 7.5 to "7.5 cm", 10.0 to "10 cm")
        PickRow(margins, margins.firstOrNull { abs(margin - it.first) < 0.01 }, { it.second }, { margin = it.first })
        Text("Measure in", style = MaterialTheme.typography.titleSmall)
        PickRow(listOf(false, true), inches, { if (it) "Inches" else "Centimetres" }, { inches = it; margin = if (it) 2 * 2.54 else 5.0 })
        LabelButton("Done", Icons.Filled.Check, { changing = false }, modifier = Modifier.fillMaxWidth())
    }
}

private fun hoursText(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

private fun dateText(d: LocalDate): String =
    d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
