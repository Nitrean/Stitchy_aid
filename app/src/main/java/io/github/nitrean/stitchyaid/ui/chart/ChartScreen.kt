package io.github.nitrean.stitchyaid.ui.chart

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.nitrean.stitchyaid.core.model.ViewState
import io.github.nitrean.stitchyaid.core.progress.StitchFilter
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.app.SettingsSection
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.ControlButton
import io.github.nitrean.stitchyaid.ui.common.Fold
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.PageTabs
import io.github.nitrean.stitchyaid.ui.common.PickChip
import io.github.nitrean.stitchyaid.ui.common.TopBarButton
import io.github.nitrean.stitchyaid.ui.settings.ChartSeeingControls
import io.github.nitrean.stitchyaid.ui.theme.fitsTwoPanes
import io.github.nitrean.stitchyaid.ui.theme.fitsWidePanes
import io.github.nitrean.stitchyaid.ui.theme.roomy
import io.github.nitrean.stitchyaid.ui.theme.textRoom
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** What the stitching panel shows: on a phone each opens over the chart, on a wide screen they are tabs beside it. */
private enum class Pane(val label: String, val icon: ImageVector) {
    COLOURS("Colours", Icons.Filled.Palette),
    PLAN("Plan", Icons.Filled.Route),
    TOOLS("Tools", Icons.Filled.Tune),
}

/**
 * The Stitcher. The chart gets the screen. On a phone there are three thin rows under it: what to
 * stitch now, the colours, and Undo, Colours, Plan and Tools. On an open foldable or a tablet the
 * same three panes sit beside the chart as tabs, with Undo always at the bottom.
 */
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
        delay(150)
        vm.stitching.refreshPlan(session)
    }
    // The stitching timer counts while the Stitcher is open.
    LaunchedEffect(session) {
        while (true) {
            delay(1000)
            vm.stitching.tickTimer()
        }
    }
    if (session.noteCell >= 0) NoteDialog(vm, session)
    if (session.showStartGuide) StartGuide(vm, session)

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
            ChartArea(vm, session, viewport, onViewChanged, Modifier.fillMaxSize(), sayColour = true, sayLocked = true)
            Row(
                Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UndoButton(vm, session, Modifier)
                LabelButton("Close", Icons.Filled.FullscreenExit, { session.fullScreen = false })
            }
        }
        return
    }

    var sheet by remember { mutableStateOf<Pane?>(null) }
    var tab by rememberSaveable { mutableStateOf(Pane.COLOURS) }
    AppScaffold(title = pattern.title, onBack = vm.nav::back, subtitle = progressLine(session)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (fitsTwoPanes(maxWidth)) {
                val left = vm.settings.panelLeft
                val panelWidth = minOf(maxWidth / 2, (if (fitsWidePanes(maxWidth)) 390.dp else 320.dp).roomy())
                Row(Modifier.fillMaxSize()) {
                    val panel: @Composable () -> Unit = {
                        if (session.panelOpen) SidePanel(vm, session, viewport, onViewChanged, tab, { tab = it }, Modifier.width(panelWidth).fillMaxHeight())
                        else FoldedPanel(vm, session, Modifier.width(92.dp.roomy()).fillMaxHeight()) { tab = it }
                    }
                    if (left) { panel(); VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                    ChartArea(vm, session, viewport, onViewChanged, Modifier.weight(1f).fillMaxHeight(), sayColour = !session.panelOpen || tab != Pane.COLOURS)
                    if (!left) { VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant); panel() }
                }
            } else {
                // The chart keeps about half the height: on a small phone, a phone held sideways or with
                // very big words, first the Now line and then the colours give up their row. Both are
                // still one tap away under Plan and Colours.
                val room = maxHeight / textRoom()
                val nowFits = room > 460.dp
                val coloursFit = room > 400.dp
                Column(Modifier.fillMaxSize()) {
                    ChartArea(vm, session, viewport, onViewChanged, Modifier.weight(1f).fillMaxWidth(), sayColour = !coloursFit, sayLocked = true)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (nowFits && vm.settings.showNowCard) NowLine(session, viewport, onViewChanged)
                        if (coloursFit) ColourStrip(session)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            UndoTile(vm, session, Modifier.weight(1f))
                            for (p in Pane.entries) ControlButton(p.label, p.icon, Modifier.weight(1f)) { sheet = p }
                        }
                    }
                }
                sheet?.let { p -> PaneSheet(vm, session, viewport, onViewChanged, p) { sheet = null } }
            }
        }
    }
}

/** On a phone: one pane over the chart, which closes by itself when something on the chart was picked. */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun PaneSheet(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, pane: Pane, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(pane.label, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).semantics { heading() })
            TopBarButton("Close", Icons.Filled.Close, onDismiss)
        }
        PaneContent(vm, session, viewport, onViewChanged, pane, Modifier.padding(horizontal = 16.dp), onDismiss)
    }
}

@Composable
private fun PaneContent(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, pane: Pane, modifier: Modifier, onDone: () -> Unit) {
    when (pane) {
        Pane.COLOURS -> ColourPane(vm, session, modifier, onDone)
        Pane.PLAN -> PlanPane(vm, session, viewport, onViewChanged, modifier, onDone)
        Pane.TOOLS -> ToolsPane(vm, session, viewport, onViewChanged, modifier, onDone)
    }
}

/** On a wide screen: the panes as tabs, what to stitch now above them, and the buttons used most below. */
@Composable
private fun SidePanel(
    vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit,
    tab: Pane, onTab: (Pane) -> Unit, modifier: Modifier,
) {
    Column(modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The plan tab starts with the same line, so it isn't said twice.
        if (vm.settings.showNowCard && tab != Pane.PLAN) NowLine(session, viewport, onViewChanged, Modifier.padding(top = 8.dp)) else Spacer(Modifier.height(2.dp))
        PageTabs(Pane.entries.map { it.label }, tab.ordinal, { onTab(Pane.entries[it]) })
        PaneContent(vm, session, viewport, onViewChanged, tab, Modifier.weight(1f)) {}
        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            UndoTile(vm, session, Modifier.weight(1f))
            ControlButton("Lock", if (session.locked) Icons.Filled.Lock else Icons.Filled.LockOpen, Modifier.weight(1f), on = session.locked) { session.locked = !session.locked }
            ControlButton("Hide", if (vm.settings.panelLeft) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight, Modifier.weight(1f)) { session.panelOpen = false }
        }
    }
}

/** The side panel folded away: a slim strip; each pane is still one tap away. */
@Composable
private fun FoldedPanel(vm: AppViewModel, session: ChartSession, modifier: Modifier, onTab: (Pane) -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        UndoTile(vm, session, Modifier.fillMaxWidth())
        for (p in Pane.entries) ControlButton(p.label, p.icon, Modifier.fillMaxWidth()) { onTab(p); session.panelOpen = true }
        ControlButton("Lock", if (session.locked) Icons.Filled.Lock else Icons.Filled.LockOpen, Modifier.fillMaxWidth(), on = session.locked) { session.locked = !session.locked }
    }
}

/** Everything that isn't needed for every stitch: the view, the timer, notes, stitch types, and what makes the chart easier to see. */
@Composable
private fun ToolsPane(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, modifier: Modifier, onDone: () -> Unit) {
    val notes = session.project.chartNotes
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TimerRow(vm, session)
        val row = Arrangement.spacedBy(8.dp)
        Row(horizontalArrangement = row) {
            ControlButton("See it all", Icons.Filled.FitScreen, Modifier.weight(1f)) { viewport.fit(); onViewChanged(); onDone() }
            ControlButton("Full screen", Icons.Filled.Fullscreen, Modifier.weight(1f)) { onDone(); session.fullScreen = true }
        }
        Row(horizontalArrangement = row) {
            ControlButton("Mark an area", Icons.Filled.CropFree, Modifier.weight(1f), on = session.planSettings.hasArea) { vm.stitching.startAreaSelection(); onDone() }
            ControlButton(if (session.locked) "Locked" else "Lock chart", if (session.locked) Icons.Filled.Lock else Icons.Filled.LockOpen, Modifier.weight(1f), on = session.locked) { session.locked = !session.locked }
        }
        if (session.planSettings.hasArea) LabelButton("Back to the whole pattern", null, vm.stitching::clearArea, outlined = true, modifier = Modifier.fillMaxWidth())
        Fold("Easier to see", Icons.Filled.Visibility) {
            ChartSeeingControls(vm.settings)
            LabelButton("Size of the words", Icons.Filled.FormatSize, { vm.nav.openSettings(SettingsSection.SEEING) }, outlined = true, modifier = Modifier.fillMaxWidth())
        }
        Fold("Notes", Icons.Filled.EditNote, value = if (notes.isEmpty()) "None" else "${notes.size}") {
            NotesList(vm, session, viewport, onViewChanged, Modifier, onDone)
        }
        if (StitchFilter.presentIn(session.project.pattern).size > 1) {
            Fold("Stitches shown", Icons.Filled.Tune, value = typesLabel(session)) { StitchTypes(session) }
        }
    }
}

@Composable
private fun ChartArea(
    vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, modifier: Modifier,
    /** Say on the chart which colour is shown alone, when no colour list is on screen to show it. */
    sayColour: Boolean,
    /** Say that the chart is locked, when no Lock button is on screen to show it. */
    sayLocked: Boolean = false,
) {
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
            types = session.visibleTypes,
            showRecent = vm.settings.showRecent,
            showTens = vm.settings.showTens,
            showRulers = vm.settings.showRulers,
            showCentre = vm.settings.showCentre,
            lineColor = vm.settings.lineColor,
            onLongPress = { x, y -> if (vm.stitching.longPress(x, y)) buzz(true) },
        )
        if (vm.settings.zoomButtons) Column(Modifier.align(Alignment.CenterEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ZoomButton("+", "Zoom in") { viewport.zoomBy(1.4f); onViewChanged() }
            ZoomButton("−", "Zoom out") { viewport.zoomBy(1 / 1.4f); onViewChanged() }
        }
        if (session.usingTool) ToolBanner(vm, session, Modifier.align(Alignment.TopCenter).padding(12.dp))
        CheerView(session, Modifier.align(Alignment.TopCenter).padding(top = 48.dp))
        // Short notes sit along the bottom edge, so the chart stays in view.
        Column(
            Modifier.align(Alignment.BottomCenter).padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (session.usingTool) return@Column
            // Turned with two fingers: one tap puts it straight again.
            if (session.rotation != 0f) ChartNoteBar("Turned ${session.rotation.roundToInt()}°", "Straighten") { vm.stitching.setRotation(0f) }
            if (sayLocked && session.locked) ChartNoteBar("Chart is locked", "Unlock") { session.locked = false }
            if (hidesSome(session)) ChartNoteBar(typesLabel(session) + " only", "Show all") { session.visibleTypes = StitchFilter.EVERY }
            val c = session.highlight
            val palette = session.project.pattern.palette
            if (c >= 0 && sayColour) {
                @Suppress("UNUSED_VARIABLE") val v = session.version
                ChartNoteBar("${palette[c].thread.label} only · ${session.tracker.colorProgress(c).remaining} left", "Show all") { session.highlight = -1 }
            } else if (c < 0 && session.showWelcome) {
                val last = palette.getOrNull(session.project.lastColor)
                if (last != null) ChartNoteBar("Welcome back. Last time: ${last.thread.label}", "OK") { session.showWelcome = false }
            }
        }
    }
}

@Composable
private fun ZoomButton(text: String, says: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 4.dp, modifier = Modifier.size(64.dp).semantics { contentDescription = says },
    ) { Box(contentAlignment = Alignment.Center) { Text(text, style = MaterialTheme.typography.headlineMedium) } }
}

/** A short dark note at the bottom of the chart, with the one thing to do about it. */
@Composable
private fun ChartNoteBar(text: String, action: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = MaterialTheme.shapes.medium, shadowElevation = 4.dp, modifier = Modifier.widthIn(max = 560.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f, fill = false))
            TextButton(onClick, modifier = Modifier.heightIn(min = 56.dp)) {
                Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.inversePrimary)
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
                    LabelButton("Thank you", null, { session.cheer = null }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    } else {
        LaunchedEffect(cheer) {
            delay(2500)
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
private fun StitchTypes(session: ChartSession) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val p = session.project.pattern
    val t = session.tracker
    fun left(f: StitchFilter): Int = t.left(f)
    val present = StitchFilter.presentIn(p)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in present) {
                val on = f in session.visibleTypes
                PickChip("${f.label} (${left(f)} left)", on, {
                    val next = if (on) session.visibleTypes - f else session.visibleTypes + f
                    // At least one type stays on the chart.
                    if (present.any { it in next }) session.visibleTypes = next
                }, icon = Icons.Filled.VisibilityOff)
            }
        }
        if (hidesSome(session)) LabelButton("Show all", null, { session.visibleTypes = StitchFilter.EVERY }, outlined = true)
    }
}

@Composable
private fun UndoTile(vm: AppViewModel, session: ChartSession, modifier: Modifier) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    ControlButton("Undo", Icons.AutoMirrored.Filled.Undo, modifier, enabled = session.tracker.canUndo) { vm.stitching.undo() }
}

@Composable
private fun UndoButton(vm: AppViewModel, session: ChartSession, modifier: Modifier) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    LabelButton("Undo", Icons.AutoMirrored.Filled.Undo, vm.stitching::undo, modifier, enabled = session.tracker.canUndo)
}
