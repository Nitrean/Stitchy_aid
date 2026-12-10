package io.github.nitrean.stitchyaid.ui.chart

import android.app.Activity
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.EmojiEvents
import io.github.nitrean.stitchyaid.core.progress.StitchFilter
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.ViewState
import io.github.nitrean.stitchyaid.core.progress.ColorProgress
import io.github.nitrean.stitchyaid.core.threads.SkeinCalculator
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.ChartSession
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import java.text.NumberFormat
import kotlin.math.roundToInt

@Composable
fun ChartScreen(vm: AppViewModel, session: ChartSession) {
    val pattern = session.project.pattern
    val density = LocalDensity.current.density
    val viewport = remember(session) { ChartViewport(pattern.width, pattern.height, density) }

    // Keep the screen awake while stitching.
    val view = LocalView.current
    val keepOn = vm.settings.keepScreenOn
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    val onViewChanged = {
        val c = viewport.centerCell()
        vm.updateView(ViewState(c.x, c.y, viewport.cellDp))
    }

    // The plan is worked out again after every change, a moment after the last tap.
    LaunchedEffect(session, session.version, session.highlight, session.planSettings) {
        kotlinx.coroutines.delay(150)
        vm.refreshPlan(session)
    }
    // The stitching timer counts while the Stitcher is open.
    LaunchedEffect(session) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            vm.tickTimer()
        }
    }
    if (session.noteCell >= 0) NoteDialog(vm, session)
    var showPlanSheet by remember { mutableStateOf(false) }
    if (session.showStartGuide) StartGuide(vm, session)
    if (showPlanSheet) PlanSheet(vm, session, viewport, onViewChanged) { showPlanSheet = false }
    val openPlan = { showPlanSheet = true }

    // Full screen: the chart only, without the system bars. Back leaves full screen first.
    BackHandler(enabled = session.fullScreen) { session.fullScreen = false }
    DisposableEffect(session.fullScreen) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (session.fullScreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    if (session.fullScreen) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            ChartArea(vm, session, viewport, onViewChanged, Modifier.fillMaxSize())
            Row(
                Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UndoButton(vm, session, Modifier)
                Button(onClick = { session.fullScreen = false }, modifier = Modifier.heightIn(min = 72.dp)) {
                    Icon(Icons.Filled.FullscreenExit, contentDescription = null, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Exit full screen", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        return
    }

    AppScaffold(title = pattern.title, onBack = vm::back, onHome = null) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= Sizes.Medium
            val panelWidth = if (maxWidth >= Sizes.Expanded) 400.dp else 340.dp
            val controlsHeight = minOf(460.dp, maxHeight * 0.45f)
            if (wide) {
                val left = vm.settings.panelLeft
                Row(Modifier.fillMaxSize()) {
                    val panel: @Composable () -> Unit = {
                        if (session.panelOpen) {
                            SidePanel(vm, session, viewport, onViewChanged, openPlan, Modifier.width(panelWidth).fillMaxHeight())
                        } else {
                            FoldedPanel(vm, session, Modifier.width(104.dp).fillMaxHeight())
                        }
                    }
                    if (left) { panel(); VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                    ChartArea(vm, session, viewport, onViewChanged, Modifier.weight(1f).fillMaxHeight())
                    if (!left) { VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant); panel() }
                }
            } else {
                // Narrow screens, such as a folded phone: chart on top, big controls below.
                Column(Modifier.fillMaxSize()) {
                    ChartArea(vm, session, viewport, onViewChanged, Modifier.weight(1f).fillMaxWidth())
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    // The chart keeps at least 55 % of the height; the controls below scroll.
                    BottomControls(vm, session, viewport, onViewChanged, openPlan, maxHeight = controlsHeight)
                }
            }
        }
    }
}

/** The side panel folded away: a slim strip with the few buttons needed while stitching. */
@Composable
private fun FoldedPanel(vm: AppViewModel, session: ChartSession, modifier: Modifier) {
    Column(modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ControlButton("Panel", if (vm.settings.panelLeft) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Filled.KeyboardArrowLeft, Modifier.fillMaxWidth()) { session.panelOpen = true }
        ControlButton("Undo", Icons.AutoMirrored.Filled.Undo, Modifier.fillMaxWidth()) { vm.undo() }
        ControlButton("Full", Icons.Filled.Fullscreen, Modifier.fillMaxWidth()) { session.fullScreen = true }
        AreaButton(vm, session, Modifier.fillMaxWidth())
        LockButton(session, Modifier.fillMaxWidth(), short = true)
    }
}

@Composable
private fun ChartArea(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, modifier: Modifier) {
    // A short buzz when a mark takes, as with a real click; a longer one for a long press.
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val buzz: (Boolean) -> Unit = { long ->
        if (vm.settings.vibrate) haptics.performHapticFeedback(
            if (long) androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress else androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
        )
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        ChartCanvas(
            session, viewport, onTap = { x, y, r -> if (vm.tapChart(x, y, r)) buzz(false) }, onViewChanged = onViewChanged, onRotate = vm::setRotation, modifier = Modifier.fillMaxSize(),
            swipe = true, onSwipe = { cells -> if (vm.swipeCells(cells)) buzz(false) },
            paperLook = vm.settings.paperLook,
            types = session.visibleTypes,
            showRecent = vm.settings.showRecent,
            showTens = vm.settings.showTens,
            showRulers = vm.settings.showRulers,
            showCentre = vm.settings.showCentre,
            lineColor = vm.settings.lineColor,
            onLongPress = { x, y -> if (vm.longPressChart(x, y)) buzz(true) },
        )
        if (session.rotation != 0f && !session.usingTool) {
            // Turned with two fingers: one tap puts it straight again.
            LabelButton(
                "Turned ${session.rotation.roundToInt()}° · Straighten", null, { vm.setRotation(0f) }, outlined = false,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 12.dp),
            )
        }
        if (session.usingTool) {
            ToolBanner(vm, session, Modifier.align(Alignment.TopCenter).padding(16.dp))
        } else if (session.showWelcome) {
            WelcomeBack(session, Modifier.align(Alignment.TopCenter).padding(16.dp))
        }
        if (hidesSome(session) && session.highlight < 0) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                shadowElevation = 4.dp,
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Tune, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(typesLabel(session), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.width(12.dp))
                    LabelButton("All", null, { session.visibleTypes = StitchFilter.EVERY }, outlined = true)
                }
            }
        }
        CheerView(session, Modifier.align(Alignment.TopCenter).padding(top = 48.dp))
        if (session.highlight >= 0) {
            val entry = session.project.pattern.palette[session.highlight]
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                shadowElevation = 4.dp,
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    @Suppress("UNUSED_VARIABLE") val v = session.version
                    val left = session.tracker.colorProgress(session.highlight).remaining
                    Text("${entry.thread.label} only · $left left", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(12.dp))
                    LabelButton("Show all", null, { session.highlight = -1 }, outlined = true)
                }
            }
        }
    }
}

/** "Well done!" A big card when the pattern is finished; a short note that fades when a colour is. */
@Composable
private fun CheerView(session: ChartSession, modifier: Modifier) {
    val cheer = session.cheer ?: return
    if (cheer.whole) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { session.cheer = null }) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.widthIn(max = 480.dp)) {
                Column(Modifier.padding(28.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(96.dp))
                    Text("Well done!", style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                    Text("${cheer.text} is finished.", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Button(onClick = { session.cheer = null }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                        Text("Thank you", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    } else {
        LaunchedEffect(cheer) {
            kotlinx.coroutines.delay(2500)
            if (session.cheer == cheer) session.cheer = null
        }
        Surface(
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(24.dp),
            shadowElevation = 6.dp,
            modifier = modifier,
        ) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.EmojiEvents, contentDescription = null, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text(cheer.text, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** "Welcome back" card that reminds people which colour they were on. */
@Composable
private fun WelcomeBack(session: ChartSession, modifier: Modifier) {
    val pattern = session.project.pattern
    val color = session.project.lastColor.takeIf { it in pattern.palette.indices } ?: return
    val entry = pattern.palette[color]
    Card(modifier.widthIn(max = 560.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Welcome back!", style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Swatch(entry.thread.rgb, entry.symbol, 44, entry.symbolMask)
                Spacer(Modifier.width(12.dp))
                Text(
                    "Last colour: ${entry.thread.label} ${entry.thread.name}. Last stitches: orange border.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            LabelButton("OK", null, { session.showWelcome = false })
        }
    }
}

@Composable
private fun SidePanel(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, openPlan: () -> Unit, modifier: Modifier) {
    Column(
        modifier.background(MaterialTheme.colorScheme.surface).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val hideIcon = if (vm.settings.panelLeft) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight
            ControlButton("Hide panel", hideIcon, Modifier.weight(1f)) { session.panelOpen = false }
            ControlButton("Full screen", Icons.Filled.Fullscreen, Modifier.weight(1f)) { session.fullScreen = true }
        }
        ProgressSummary(vm, session)
        if (vm.settings.showNowCard || session.pickingStart || session.selectingArea) PlanCard(vm, session, viewport, onViewChanged, openPlan)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Same shape as its neighbours (icon over word): a wide Undo with its word beside the icon
            // doesn't fit four across on a phone and the word broke into letters.
            @Suppress("UNUSED_VARIABLE") val v = session.version
            ControlButton("Undo", Icons.AutoMirrored.Filled.Undo, Modifier.weight(1f), highlighted = true, enabled = session.tracker.canUndo) { vm.undo() }
            AreaButton(vm, session, Modifier.weight(1f))
            LockButton(session, Modifier.weight(1f), short = true)
        }
        FoldOutTabs(vm, session, viewport, onViewChanged)
    }
}

/**
 * Fold-out tabs: "Work by" and "Colour" are one button each. Tapping one unfolds its choices
 * underneath; picking a choice folds it away again, so the panel stays short.
 */
@Composable
private fun FoldOutTabs(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, listHeight: androidx.compose.ui.unit.Dp = 420.dp) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    var open by remember { mutableStateOf<String?>(null) }
    val pattern = session.project.pattern
    val colourText = if (session.highlight >= 0) pattern.palette[session.highlight].thread.label else "All colours"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FoldTab("Work by", session.planSettings.strategy.short, session.planSettings.strategy.icon, open == "work", Modifier.weight(1f)) {
                open = if (open == "work") null else "work"
            }
            FoldTab("Filter by colour", colourText, Icons.Filled.Palette, open == "colour" || session.highlight >= 0, Modifier.weight(1f)) {
                open = if (open == "colour") null else "colour"
            }
        }
        val pattern2 = session.project.pattern
        val notes = session.project.chartNotes
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (pattern2.partials.isNotEmpty() || pattern2.backstitches.isNotEmpty() || pattern2.knots.isNotEmpty()) {
                FoldTab("Show stitches", typesLabel(session), Icons.Filled.Tune, open == "type" || hidesSome(session), Modifier.weight(1f)) {
                    open = if (open == "type") null else "type"
                }
            }
            FoldTab("Notes", if (notes.isEmpty()) "None" else "${notes.size}", Icons.Filled.EditNote, open == "notes", Modifier.weight(1f)) {
                open = if (open == "notes") null else "notes"
            }
        }
        androidx.compose.animation.AnimatedVisibility(open == "notes") {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                NotesList(vm, session, viewport, onViewChanged, Modifier.padding(12.dp)) { open = null }
            }
        }
        androidx.compose.animation.AnimatedVisibility(open == "type") {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                StitchTypes(session, Modifier.padding(12.dp)) { open = null }
            }
        }
        androidx.compose.animation.AnimatedVisibility(open == "work") {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.padding(12.dp)) { WorkBy(vm, session, showTitle = false, onChosen = { open = null }) }
            }
        }
        androidx.compose.animation.AnimatedVisibility(open == "colour") {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (session.highlight >= 0) {
                        LabelButton("Show all colours", null, { session.highlight = -1; open = null }, outlined = true)
                    }
                    ColourListHeader(session)
                    ColourList(session, Modifier.heightIn(max = listHeight)) { open = null }
                    LabelButton("Thread list", Icons.Filled.Inventory2, { open = null; vm.openLibrary(session.project.id) }, outlined = true)
                }
            }
        }
        if (open == null && session.highlight >= 0) CurrentColour(session)
    }
}

/** The stitch types this pattern actually has, in a fixed order. */
private fun typesIn(p: io.github.nitrean.stitchyaid.core.model.Pattern): List<StitchFilter> = buildList {
    if (p.cells.any { it >= 0 }) add(StitchFilter.FULL)
    if (p.partials.any { StitchFilter.HALF.allows(io.github.nitrean.stitchyaid.core.progress.StitchKind.PARTIAL, it.kind) }) add(StitchFilter.HALF)
    if (p.partials.any { StitchFilter.QUARTER.allows(io.github.nitrean.stitchyaid.core.progress.StitchKind.PARTIAL, it.kind) }) add(StitchFilter.QUARTER)
    if (p.backstitches.isNotEmpty()) add(StitchFilter.BACKSTITCH)
    if (p.knots.isNotEmpty()) add(StitchFilter.KNOT)
}

/** True when some stitch type in this pattern is hidden from the chart. */
private fun hidesSome(session: ChartSession): Boolean = typesIn(session.project.pattern).any { it !in session.visibleTypes }

/** "All", or the shown types, such as "Half + Backstitch". */
private fun typesLabel(session: ChartSession): String {
    val shown = typesIn(session.project.pattern).filter { it in session.visibleTypes }
    return if (!hidesSome(session)) "All" else shown.joinToString(" + ") { it.label }
}

/**
 * The stitch types in this pattern, each with how many are left. Tap a type to show or hide it
 * on the chart; one or more can be shown. With full stitches hidden, the small ones are easy to
 * tap: anywhere in the square, or near a line, is enough. Good for shaky hands.
 */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun StitchTypes(session: ChartSession, modifier: Modifier, onDone: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val p = session.project.pattern
    val t = session.tracker
    fun left(f: StitchFilter): Int = when (f) {
        StitchFilter.FULL -> t.totalStitches - t.doneStitches
        StitchFilter.BACKSTITCH -> p.backstitches.size - t.doneBackstitchCount
        StitchFilter.KNOT -> p.knots.size - t.doneKnotCount
        else -> p.partials.indices.count { f.allows(io.github.nitrean.stitchyaid.core.progress.StitchKind.PARTIAL, p.partials[it].kind) && !t.isPartialDone(it) }
    }
    val present = typesIn(p)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in present) {
                val on = f in session.visibleTypes
                androidx.compose.material3.FilterChip(
                    selected = on,
                    onClick = {
                        val next = if (on) session.visibleTypes - f else session.visibleTypes + f
                        // At least one type stays on the chart.
                        if (present.any { it in next }) session.visibleTypes = next
                    },
                    leadingIcon = {
                        Icon(
                            if (on) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = if (on) "Shown" else "Hidden",
                        )
                    },
                    label = { Text("${f.label} · ${left(f)}", style = MaterialTheme.typography.titleSmall) },
                    modifier = Modifier.heightIn(min = 60.dp),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hidesSome(session)) LabelButton("Show all", null, { session.visibleTypes = StitchFilter.EVERY; onDone() }, outlined = true, modifier = Modifier.weight(1f))
            LabelButton("Done", Icons.Filled.Check, onDone, outlined = false, modifier = Modifier.weight(1f))
        }
    }
}

/** One fold-out tab button: what it is, the current choice in big letters, and an arrow. */
@Composable
private fun FoldTab(title: String, value: String, icon: ImageVector, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val open = active
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 72.dp),
        shape = MaterialTheme.shapes.medium,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        colors = if (open) ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        else ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentColor = MaterialTheme.colorScheme.onSurface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
    }
}

@Composable
private fun BottomControls(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, openPlan: () -> Unit, maxHeight: androidx.compose.ui.unit.Dp) {
    Column(
        Modifier.fillMaxWidth().heightIn(max = maxHeight).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ProgressSummary(vm, session, compact = true)
        if (vm.settings.showNowCard || session.pickingStart || session.selectingArea) CompactPlan(session, openPlan)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Same shape as its neighbours (icon over word): a wide Undo with its word beside the icon
            // doesn't fit four across on a phone and the word broke into letters.
            @Suppress("UNUSED_VARIABLE") val v = session.version
            ControlButton("Undo", Icons.AutoMirrored.Filled.Undo, Modifier.weight(1f), highlighted = true, enabled = session.tracker.canUndo) { vm.undo() }
            AreaButton(vm, session, Modifier.weight(1f))
            LockButton(session, Modifier.weight(1f), short = true)
            ControlButton("Full", Icons.Filled.Fullscreen, Modifier.weight(1f)) { session.fullScreen = true }
        }
        FoldOutTabs(vm, session, viewport, onViewChanged, listHeight = 300.dp)
    }
}

@Composable
private fun ProgressSummary(vm: AppViewModel, session: ChartSession, compact: Boolean = false) {
    @Suppress("UNUSED_VARIABLE") val v = session.version // redraw on change
    val t = session.tracker
    val nf = NumberFormat.getIntegerInstance()
    val percent = (t.fractionDone * 100).toInt()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        io.github.nitrean.stitchyaid.ui.home.ThinProgress(t.fractionDone)
        Text(
            if (compact) "$percent% done · ${nf.format(t.totalStitches - t.doneStitches)} stitches to go"
            else "${nf.format(t.doneStitches)} of ${nf.format(t.totalStitches)} stitches done ($percent%)",
            style = MaterialTheme.typography.bodyMedium,
        )
        // Stitches done today (since the end of yesterday), as stitchers count them.
        val thisSession = t.doneStitches - io.github.nitrean.stitchyaid.core.progress.History.doneBy(
            session.project.history, io.github.nitrean.stitchyaid.ui.common.ProjectInfo.today() - 1,
        ).let { if (session.project.history.isEmpty()) session.startDone else it }
        val coloursLeft = t.colorProgress().count { it.total > 0 && !it.isFinished }
        Text(
            if (compact) "${if (thisSession > 0) "+$thisSession today · " else ""}$coloursLeft colours to go"
            else "${nf.format(t.totalStitches - t.doneStitches)} to go · $coloursLeft colours left" + if (thisSession != 0)  " · ${if (thisSession > 0) "+" else ""}$thisSession today" else "",
            style = MaterialTheme.typography.bodyMedium,
        )
        TimerRow(vm, session)
    }
}

/** The stitching timer: time spent this time, with a big Pause / Go on button. */
@Composable
private fun TimerRow(vm: AppViewModel, session: ChartSession) {
    val secs = session.seconds
    val text = if (secs < 3600) "${secs / 60} minutes" else "${secs / 3600} hours ${(secs / 60) % 60} minutes"
    val running = session.timerOn && !session.timerIdle
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            (if (secs < 3600) "${secs / 60} min" else "${secs / 3600} h ${(secs / 60) % 60} min") +
                when {
                    !session.timerOn -> " · paused"
                    session.timerIdle -> " · stopped (no touch for a while)"
                    else -> " this time"
                },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).semantics { contentDescription = "Stitching time $text" },
        )
        androidx.compose.material3.OutlinedButton(
            onClick = vm::toggleTimer,
            modifier = Modifier.heightIn(min = 56.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
        ) {
            Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (running) "Pause" else "Go on", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The notes pinned to the chart: show one, delete one, or pin a new one. */
@Composable
private fun NotesList(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, modifier: Modifier, onDone: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val notes = session.project.chartNotes
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (notes.isEmpty()) Text("Pin a reminder to a square, such as \"1 strand here\".", style = MaterialTheme.typography.bodyMedium)
        for (n in notes) {
            Surface(shape = RoundedCornerShape(12.dp), color = NOTE_YELLOW, contentColor = Color.Black, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(n.text, style = MaterialTheme.typography.bodyLarge)
                        Text("Column ${n.x + 1}, row ${n.y + 1}", style = MaterialTheme.typography.bodySmall)
                    }
                    androidx.compose.material3.TextButton(onClick = {
                        viewport.zoomToCell(n.x + 0.5f, n.y + 0.5f, COMFORTABLE_CELL_DP)
                        onViewChanged()
                        onDone()
                    }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Show", color = Color.Black) }
                    androidx.compose.material3.TextButton(onClick = { session.noteCell = session.project.pattern.index(n.x, n.y) }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Edit", color = Color.Black) }
                }
            }
        }
        LabelButton("Pin a note", Icons.Filled.EditNote, { vm.startNote(); onDone() }, outlined = false)
    }
}

/** Write (or change, or remove) the note for the square that was tapped. */
@Composable
private fun NoteDialog(vm: AppViewModel, session: ChartSession) {
    val cell = session.noteCell
    val p = session.project.pattern
    val x = cell % p.width
    val y = cell / p.width
    val existing = session.project.chartNotes.firstOrNull { it.x == x && it.y == y }
    var text by remember(cell) { mutableStateOf(existing?.text ?: "") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { session.noteCell = -1 },
        title = { Text(if (existing == null) "New note" else "Note", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Column ${x + 1}, row ${y + 1}", style = MaterialTheme.typography.bodyMedium)
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(500) },
                    textStyle = MaterialTheme.typography.titleMedium,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { vm.saveNote(cell, text) }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Save", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (existing != null) {
                    androidx.compose.material3.OutlinedButton(onClick = { vm.saveNote(cell, "") }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Delete", style = MaterialTheme.typography.labelLarge) }
                }
                androidx.compose.material3.OutlinedButton(onClick = { session.noteCell = -1 }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Cancel", style = MaterialTheme.typography.labelLarge) }
            }
        },
    )
}

/** The colour of notes on the chart and in the list, like a paper sticky note. */
internal val NOTE_YELLOW = Color(0xFFFFE680)

@Composable
private fun UndoButton(vm: AppViewModel, session: ChartSession, modifier: Modifier) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    Button(
        onClick = vm::undo,
        enabled = session.tracker.canUndo,
        modifier = modifier.heightIn(min = 72.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary),
    ) {
        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(10.dp))
        Text("Undo", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun LockButton(session: ChartSession, modifier: Modifier, short: Boolean = false) {
    val locked = session.locked
    ControlButton(
        text = when {
            short -> if (locked) "Locked" else "Lock"
            locked -> "Chart locked"
            else -> "Lock chart"
        },
        icon = if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
        modifier = modifier.semantics {
            contentDescription = if (locked) "Chart is locked. Tap to let it move again." else "Lock the chart so it can't move"
        },
        highlighted = locked,
    ) { session.locked = !locked }
}

/** A tall button with the icon above its word, for rows of controls. */
@Composable
internal fun ControlButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, highlighted: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 72.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        colors = if (highlighted) ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary,
        ) else ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = if (highlighted) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

/** Every colour in the pattern. Tap one to show only that colour on the chart. */
@Composable
private fun ColourList(session: ChartSession, modifier: Modifier, onPicked: () -> Unit = {}) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val pattern = session.project.pattern
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase().removePrefix("dmc").trim()
    val rows = session.tracker.colorProgress().filter { it.total > 0 && !(session.hideFinished && it.isFinished) }
        .filter { cp ->
            val e = pattern.palette[cp.color]
            q.isEmpty() || e.symbol.lowercase() == q || e.thread.code.lowercase().startsWith(q) || e.thread.name.lowercase().contains(q)
        }
        // Colours still to do first, the one being stitched at the top.
        .sortedWith(compareByDescending<ColorProgress> { it.color == session.highlight }.thenBy { it.isFinished })
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (pattern.palette.size > 6) item {
            androidx.compose.material3.OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(30) },
                singleLine = true,
                label = { Text("Find a number, name or symbol") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                textStyle = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        items(rows, key = { it.color }) { cp ->
            ColourRow(session, cp, selected = session.highlight == cp.color) {
                session.highlight = if (session.highlight == cp.color) -1 else cp.color
                onPicked()
            }
        }
        if (rows.isEmpty() && q.isEmpty() && pattern.palette.isNotEmpty()) {
            item { Text("This pattern only has outlines.", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun ColourRow(session: ChartSession, cp: ColorProgress, selected: Boolean, onClick: () -> Unit) {
    val entry = session.project.pattern.palette[cp.color]
    val border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .border(border, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClickLabel = if (selected) "Show all colours" else "Show only this colour", onClick = onClick)
            .semantics { this.selected = selected }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Swatch(entry.thread.rgb, entry.symbol, 48, entry.symbolMask)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${entry.thread.label}  ${entry.thread.name}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2)
            Text(
                if (cp.isFinished) "Finished!" else "${cp.remaining} of ${cp.total} left · ${skeinsText(session, cp)}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** A colour square with the chart symbol on it, as it appears on the chart. */
@Composable
fun Swatch(rgb: Int, symbol: String, sizeDp: Int, mask: String = "") {
    val dark = ColorMath.luminance(rgb) < 0.35
    val ink = if (dark) Color.White else Color.Black
    // The designer's own symbol when it was copied from the chart, so the key matches the paper.
    val picture = androidx.compose.runtime.remember(mask) {
        io.github.nitrean.stitchyaid.core.model.SymbolMask.decode(mask)?.let { bytes ->
            val n = io.github.nitrean.stitchyaid.core.model.SymbolMask.SIZE
            android.graphics.Bitmap.createBitmap(IntArray(n * n) { (bytes[it].toInt() and 0xFF) shl 24 }, n, n, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
    Box(
        Modifier
            .size(sizeDp.dp)
            .background(Color(0xFF000000.toInt() or rgb), RoundedCornerShape(8.dp))
            .border(1.5.dp, Color(0xFF333333), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) {
            androidx.compose.foundation.Image(
                picture,
                contentDescription = "Symbol $symbol",
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(ink),
                modifier = Modifier.size((sizeDp * 0.8f).dp),
            )
        } else {
            Text(symbol, color = ink, fontSize = (sizeDp * 0.5f).sp, fontWeight = FontWeight.Bold)
        }
    }
}


private fun skeinsText(session: ChartSession, cp: ColorProgress): String {
    val p = session.project.pattern
    val n = SkeinCalculator.skeins(cp.remaining, p.fabricCount, p.palette[cp.color].strands)
    return if (n == 1) "about 1 skein" else "about $n skeins"
}

/** The colour being stitched now: big and clear, with what's left of it. */
@Composable
private fun CurrentColour(session: ChartSession) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val pattern = session.project.pattern
    val c = session.highlight
    Surface(
        color = if (c >= 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (c >= 0) {
                val entry = pattern.palette[c]
                val cp = session.tracker.colorProgress(c)
                Swatch(entry.thread.rgb, entry.symbol, 52, entry.symbolMask)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Stitching ${entry.thread.label}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (cp.isFinished) "${entry.thread.name}: finished!" else "${entry.thread.name}: ${cp.remaining} left",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                LabelButton("All", null, { session.highlight = -1 }, outlined = true)
            } else {
                Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    "Tap a colour to stitch it alone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun ColourListHeader(session: ChartSession) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text("Colours", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Row(
            Modifier.clickable(role = Role.Switch) { session.hideFinished = !session.hideFinished }.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Hide finished", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(8.dp))
            Switch(checked = session.hideFinished, onCheckedChange = { session.hideFinished = it })
        }
    }
}

/** On narrow screens: one line with the current plan step; tap for the whole plan. */
@Composable
private fun CompactPlan(session: ChartSession, openPlan: () -> Unit) {
    val step = session.plan.firstOrNull()
    FilledTonalButton(onClick = openPlan, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(
            when {
                session.pickingStart -> "Tap the square to start from"
                session.selectingArea -> if (session.areaCorner < 0) "Tap one corner of the area" else "Now tap the opposite corner"
                step == null -> "Stitching plan · ${session.planSettings.strategy.short}"
                else -> "${session.planSettings.strategy.short} · Now: ${step.title} (${step.remaining} left)"
            },
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}
