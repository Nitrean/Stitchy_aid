package io.github.nitrean.stitchyaid.ui.chart

import android.app.Activity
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
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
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
import io.github.nitrean.stitchyaid.ui.MarkMode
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
            val wide = maxWidth >= 600.dp
            val panelWidth = if (maxWidth >= 840.dp) 400.dp else 340.dp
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
                    BottomControls(vm, session, viewport, onViewChanged, openPlan)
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
        MarkModeButton(session, Modifier.fillMaxWidth())
        AreaButton(vm, session, Modifier.fillMaxWidth())
        TurnButton(vm, session, Modifier.fillMaxWidth())
        LockButton(session, Modifier.fillMaxWidth(), short = true)
    }
}

@Composable
private fun ChartArea(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        ChartCanvas(
            session, viewport, onTap = vm::tapChart, onViewChanged = onViewChanged, onRotate = vm::setRotation, modifier = Modifier.fillMaxSize(),
            swipe = session.markMode == MarkMode.SWIPE, onSwipe = vm::swipeCells,
        )
        if (session.pickingStart || session.selectingArea) {
            ToolBanner(vm, session, Modifier.align(Alignment.TopCenter).padding(16.dp))
        } else if (session.showWelcome) {
            WelcomeBack(session, Modifier.align(Alignment.TopCenter).padding(16.dp))
        }
        if (session.highlight >= 0) {
            val entry = session.project.pattern.palette[session.highlight]
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                shadowElevation = 4.dp,
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Stitching ${entry.thread.label} only", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(12.dp))
                    LabelButton("Show all", null, { session.highlight = -1 }, outlined = true)
                }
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
                Swatch(entry.thread.rgb, entry.symbol, 44)
                Spacer(Modifier.width(12.dp))
                Text(
                    "Last time you were stitching ${entry.thread.label} ${entry.thread.name}. Your last stitches have an orange border.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            LabelButton("OK", null, { session.showWelcome = false })
        }
    }
}

@Composable
private fun SidePanel(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, openPlan: () -> Unit, modifier: Modifier) {
    // Everything scrolls together except the colour list, which fills what's left.
    Column(modifier.background(MaterialTheme.colorScheme.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val hideIcon = if (vm.settings.panelLeft) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight
                ControlButton("Hide panel", hideIcon, Modifier.weight(1f)) { session.panelOpen = false }
                ControlButton("Full screen", Icons.Filled.Fullscreen, Modifier.weight(1f)) { session.fullScreen = true }
            }
            ProgressSummary(session)
            PlanCard(vm, session, viewport, onViewChanged, openPlan)
            WorkBy(vm, session)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UndoButton(vm, session, Modifier.weight(1f))
                MarkModeButton(session, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ControlButton("Out", Icons.Filled.ZoomOut, Modifier.weight(1f)) { viewport.zoomBy(1 / 1.5f); onViewChanged() }
                ControlButton("In", Icons.Filled.ZoomIn, Modifier.weight(1f)) { viewport.zoomBy(1.5f); onViewChanged() }
                ControlButton("All", Icons.Filled.FitScreen, Modifier.weight(1f)) { viewport.fit(); onViewChanged() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TurnButton(vm, session, Modifier.weight(1f))
                LockButton(session, Modifier.weight(1f), short = true)
                ControlButton("Threads", Icons.Filled.Inventory2, Modifier.weight(1f)) { vm.openLibrary(session.project.id) }
            }
            CurrentColour(session)
            ColourListHeader(session)
        }
        ColourList(session, Modifier.weight(1f).heightIn(min = 160.dp))
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun BottomControls(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, openPlan: () -> Unit) {
    var showColours by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ProgressSummary(session, compact = true)
        CompactPlan(session, openPlan)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UndoButton(vm, session, Modifier.weight(1.3f))
            MarkModeButton(session, Modifier.weight(1f))
            ControlButton("Colours", Icons.Filled.Palette, Modifier.weight(1f)) { showColours = true }
            AreaButton(vm, session, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlButton("Out", Icons.Filled.ZoomOut, Modifier.weight(1f)) { viewport.zoomBy(1 / 1.5f); onViewChanged() }
            ControlButton("In", Icons.Filled.ZoomIn, Modifier.weight(1f)) { viewport.zoomBy(1.5f); onViewChanged() }
            ControlButton("All", Icons.Filled.FitScreen, Modifier.weight(1f)) { viewport.fit(); onViewChanged() }
            TurnButton(vm, session, Modifier.weight(1f))
            LockButton(session, Modifier.weight(1f), short = true)
            ControlButton("Full", Icons.Filled.Fullscreen, Modifier.weight(1f)) { session.fullScreen = true }
        }
    }
    if (showColours) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { showColours = false }, sheetState = sheetState) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Colours", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    LabelButton("Close", null, { showColours = false }, outlined = true)
                }
                Spacer(Modifier.height(12.dp))
                CurrentColour(session)
                ColourListHeader(session)
                ColourList(session, Modifier.heightIn(max = 520.dp)) { showColours = false }
                Spacer(Modifier.height(12.dp))
                LabelButton("Thread list", Icons.Filled.Inventory2, { showColours = false; vm.openLibrary(session.project.id) }, outlined = true)
            }
        }
    }
}

@Composable
private fun ProgressSummary(session: ChartSession, compact: Boolean = false) {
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
        val thisSession = t.doneStitches - session.startDone
        val coloursLeft = t.colorProgress().count { it.total > 0 && !it.isFinished }
        Text(
            if (compact) "${if (thisSession > 0) "+$thisSession today · " else ""}$coloursLeft colours to go"
            else "${nf.format(t.totalStitches - t.doneStitches)} to go · $coloursLeft colours left" + if (thisSession != 0) " · ${if (thisSession > 0) "+" else ""}$thisSession this time" else "",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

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
internal fun ControlButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, highlighted: Boolean = false, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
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
    val rows = session.tracker.colorProgress().filter { it.total > 0 && !(session.hideFinished && it.isFinished) }
        // Colours still to do first, the one being stitched at the top.
        .sortedWith(compareByDescending<ColorProgress> { it.color == session.highlight }.thenBy { it.isFinished })
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(rows, key = { it.color }) { cp ->
            ColourRow(session, cp, selected = session.highlight == cp.color) {
                session.highlight = if (session.highlight == cp.color) -1 else cp.color
                onPicked()
            }
        }
        if (rows.isEmpty() && pattern.palette.isNotEmpty()) {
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
        Swatch(entry.thread.rgb, entry.symbol, 48)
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
fun Swatch(rgb: Int, symbol: String, sizeDp: Int) {
    val dark = ColorMath.luminance(rgb) < 0.35
    Box(
        Modifier
            .size(sizeDp.dp)
            .background(Color(0xFF000000.toInt() or rgb), RoundedCornerShape(8.dp))
            .border(1.5.dp, Color(0xFF333333), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, color = if (dark) Color.White else Color.Black, fontSize = (sizeDp * 0.5f).sp, fontWeight = FontWeight.Bold)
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
                Swatch(entry.thread.rgb, entry.symbol, 52)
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
                    "Pick a colour below to work with it alone. The others fade, and only it can be marked.",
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

/** Cycles how marking works: one stitch per tap, swipe along a row, or a whole same-colour patch per tap. */
@Composable
private fun MarkModeButton(session: ChartSession, modifier: Modifier) {
    val mode = session.markMode
    ControlButton(
        text = when (mode) { MarkMode.ONE -> "One"; MarkMode.SWIPE -> "Swipe"; MarkMode.AREA -> "Patch" },
        icon = when (mode) { MarkMode.ONE -> Icons.Filled.TouchApp; MarkMode.SWIPE -> Icons.Filled.Swipe; MarkMode.AREA -> Icons.Filled.FormatColorFill },
        modifier = modifier.semantics {
            contentDescription = when (mode) {
                MarkMode.ONE -> "Each tap marks one stitch. Tap to swipe along rows instead."
                MarkMode.SWIPE -> "Swipe with one finger to mark stitches; move the chart with two fingers. Tap to mark whole patches instead."
                MarkMode.AREA -> "Each tap marks a whole patch of one colour. Tap to mark one stitch at a time."
            }
        },
        highlighted = mode != MarkMode.ONE,
    ) {
        session.markMode = when (mode) { MarkMode.ONE -> MarkMode.SWIPE; MarkMode.SWIPE -> MarkMode.AREA; MarkMode.AREA -> MarkMode.ONE }
    }
}

/** Turns the chart a quarter turn; a long twist with two fingers turns it freely. */
@Composable
private fun TurnButton(vm: AppViewModel, session: ChartSession, modifier: Modifier) {
    val r = session.rotation
    val straight = r == 0f
    ControlButton(
        text = if (straight) "Turn" else "${r.roundToInt()}°",
        icon = Icons.Filled.RotateRight,
        modifier = modifier.semantics { contentDescription = "Turn the chart a quarter turn" },
        highlighted = !straight,
    ) {
        val next = if (r % 90f != 0f) 0f else r + 90f
        vm.setRotation(if (next >= 360f) 0f else next)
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
