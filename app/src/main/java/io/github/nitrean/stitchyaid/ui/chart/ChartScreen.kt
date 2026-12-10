package io.github.nitrean.stitchyaid.ui.chart

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.nitrean.stitchyaid.core.model.ViewState
import io.github.nitrean.stitchyaid.core.progress.StitchFilter
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.chart.ChartSession
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.theme.Sizes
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
        vm.stitching.updateView(ViewState(c.x, c.y, viewport.cellDp))
    }

    // The plan is worked out again after every change, a moment after the last tap.
    LaunchedEffect(session, session.version, session.highlight, session.planSettings) {
        kotlinx.coroutines.delay(150)
        vm.stitching.refreshPlan(session)
    }
    // The stitching timer counts while the Stitcher is open.
    LaunchedEffect(session) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            vm.stitching.tickTimer()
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

    AppScaffold(title = pattern.title, onBack = vm.nav::back, onHome = null) {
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
        ControlButton("Undo", Icons.AutoMirrored.Filled.Undo, Modifier.fillMaxWidth()) { vm.stitching.undo() }
        ControlButton("Full", Icons.Filled.Fullscreen, Modifier.fillMaxWidth()) { session.fullScreen = true }
        AreaButton(vm, session, Modifier.fillMaxWidth())
        LockButton(session, Modifier.fillMaxWidth(), short = true)
    }
}

@Composable
private fun ChartArea(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, modifier: Modifier) {
    // A short buzz when a mark takes, as with a real click; a longer one for a long press.
    val haptics = LocalHapticFeedback.current
    val buzz: (Boolean) -> Unit = { long ->
        if (vm.settings.vibrate) haptics.performHapticFeedback(
            if (long) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
        )
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        ChartCanvas(
            session, viewport, onTap = { x, y, r -> if (vm.stitching.tap(x, y, r)) buzz(false) }, onViewChanged = onViewChanged, onRotate = vm.stitching::setRotation, modifier = Modifier.fillMaxSize(),
            swipe = true, onSwipe = { cells -> if (vm.stitching.swipeCells(cells)) buzz(false) },
            paperLook = vm.settings.paperLook,
            types = session.visibleTypes,
            showRecent = vm.settings.showRecent,
            showTens = vm.settings.showTens,
            showRulers = vm.settings.showRulers,
            showCentre = vm.settings.showCentre,
            lineColor = vm.settings.lineColor,
            onLongPress = { x, y -> if (vm.stitching.longPress(x, y)) buzz(true) },
        )
        if (session.rotation != 0f && !session.usingTool) {
            // Turned with two fingers: one tap puts it straight again.
            LabelButton(
                "Turned ${session.rotation.roundToInt()}° · Straighten", null, { vm.stitching.setRotation(0f) }, outlined = false,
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
        Dialog(onDismissRequest = { session.cheer = null }) {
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
            ControlButton("Undo", Icons.AutoMirrored.Filled.Undo, Modifier.weight(1f), highlighted = true, enabled = session.tracker.canUndo) { vm.stitching.undo() }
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
private fun FoldOutTabs(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, listHeight: Dp = 420.dp) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    var open by remember { mutableStateOf<String?>(null) }
    val pattern = session.project.pattern
    val colourText = if (session.highlight >= 0) pattern.palette[session.highlight].thread.label else "All"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FoldTab("Work by", session.planSettings.strategy.short, session.planSettings.strategy.icon, open == "work", Modifier.weight(1f)) {
                open = if (open == "work") null else "work"
            }
            FoldTab("Colour", colourText, Icons.Filled.Palette, open == "colour" || session.highlight >= 0, Modifier.weight(1f)) {
                open = if (open == "colour") null else "colour"
            }
        }
        val pattern2 = session.project.pattern
        val notes = session.project.chartNotes
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (pattern2.partials.isNotEmpty() || pattern2.backstitches.isNotEmpty() || pattern2.knots.isNotEmpty()) {
                FoldTab("Stitches", typesLabel(session), Icons.Filled.Tune, open == "type" || hidesSome(session), Modifier.weight(1f)) {
                    open = if (open == "type") null else "type"
                }
            }
            FoldTab("Notes", if (notes.isEmpty()) "None" else "${notes.size}", Icons.Filled.EditNote, open == "notes", Modifier.weight(1f)) {
                open = if (open == "notes") null else "notes"
            }
        }
        AnimatedVisibility(open == "notes") {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                NotesList(vm, session, viewport, onViewChanged, Modifier.padding(12.dp)) { open = null }
            }
        }
        AnimatedVisibility(open == "type") {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                StitchTypes(session, Modifier.padding(12.dp)) { open = null }
            }
        }
        AnimatedVisibility(open == "work") {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.padding(12.dp)) { WorkBy(vm, session, showTitle = false, onChosen = { open = null }) }
            }
        }
        AnimatedVisibility(open == "colour") {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (session.highlight >= 0) {
                        LabelButton("Show all colours", null, { session.highlight = -1; open = null }, outlined = true)
                    }
                    ColourListHeader(session)
                    ColourList(session, Modifier.heightIn(max = listHeight)) { open = null }
                    LabelButton("Thread list", Icons.Filled.Inventory2, { open = null; vm.nav.openLibrary(session.project.id) }, outlined = true)
                }
            }
        }
        if (open == null && session.highlight >= 0) CurrentColour(session)
    }
}

/** True when some stitch type in this pattern is hidden from the chart. */
private fun hidesSome(session: ChartSession): Boolean = StitchFilter.presentIn(session.project.pattern).any { it !in session.visibleTypes }

/** "All", or the shown types, such as "Half + Backstitch". */
private fun typesLabel(session: ChartSession): String {
    val shown = StitchFilter.presentIn(session.project.pattern).filter { it in session.visibleTypes }
    return if (!hidesSome(session)) "All" else shown.joinToString(" + ") { it.label }
}

/**
 * The stitch types in this pattern, each with how many are left. Tap a type to show or hide it
 * on the chart; one or more can be shown. With full stitches hidden, the small ones are easy to
 * tap: anywhere in the square, or near a line, is enough. Good for shaky hands.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun StitchTypes(session: ChartSession, modifier: Modifier, onDone: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val p = session.project.pattern
    val t = session.tracker
    fun left(f: StitchFilter): Int = t.left(f)
    val present = StitchFilter.presentIn(p)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in present) {
                val on = f in session.visibleTypes
                FilterChip(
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
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        colors = if (open) ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        else ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentColor = MaterialTheme.colorScheme.onSurface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
    }
}

@Composable
private fun BottomControls(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, openPlan: () -> Unit, maxHeight: Dp) {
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
            ControlButton("Undo", Icons.AutoMirrored.Filled.Undo, Modifier.weight(1f), highlighted = true, enabled = session.tracker.canUndo) { vm.stitching.undo() }
            AreaButton(vm, session, Modifier.weight(1f))
            LockButton(session, Modifier.weight(1f), short = true)
            ControlButton("Full", Icons.Filled.Fullscreen, Modifier.weight(1f)) { session.fullScreen = true }
        }
        FoldOutTabs(vm, session, viewport, onViewChanged, listHeight = 300.dp)
    }
}

@Composable
private fun UndoButton(vm: AppViewModel, session: ChartSession, modifier: Modifier) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    Button(
        onClick = vm.stitching::undo,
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
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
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
            overflow = TextOverflow.Ellipsis,
        )
    }
}
