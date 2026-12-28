package io.github.nitrean.stitchyaid.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.nitrean.stitchyaid.ui.app.MainPlace
import io.github.nitrean.stitchyaid.ui.app.Navigator
import io.github.nitrean.stitchyaid.ui.theme.LocalEase
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import io.github.nitrean.stitchyaid.ui.theme.edge
import io.github.nitrean.stitchyaid.ui.theme.fitsTwoPanes
import io.github.nitrean.stitchyaid.ui.theme.fitsWidePanes
import io.github.nitrean.stitchyaid.ui.theme.roomy
import io.github.nitrean.stitchyaid.ui.theme.textRoom
import kotlin.math.max
import kotlin.math.min

private val NoActions: @Composable RowScope.() -> Unit = {}

/**
 * The frame of every page opened from another one: Back in the same corner every time, with its
 * word, then the page's name (and a line under it), then at most a couple of labelled actions.
 */
@Composable
fun AppScaffold(
    title: String,
    onBack: (() -> Unit)?,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = NoActions,
    content: @Composable () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    TopBarButton("Back", Icons.AutoMirrored.Filled.ArrowBack, onBack)
                    Spacer(Modifier.width(4.dp))
                } else {
                    Spacer(Modifier.width(8.dp))
                }
                Column(Modifier.weight(1f)) {
                    TitleText(
                        title, maxLines = if (subtitle == null) 2 else 1,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (subtitle != null) Text(
                        subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                actions()
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

/** A title that gets a little smaller when its longest word is wider than the room there is, so no word is broken in two. */
@Composable
private fun TitleText(title: String, maxLines: Int, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleLarge
    BoxWithConstraints {
        val fitted = remember(title, style, constraints.maxWidth) {
            val words = title.split(' ')
            var s = style
            while (s.fontSize.value > 16f && words.any { measurer.measure(it, s, maxLines = 1, softWrap = false).size.width > constraints.maxWidth }) {
                s = s.copy(fontSize = (s.fontSize.value - 1f).sp)
            }
            s
        }
        Text(title, style = fitted, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
    }
}

private val MainPlace.icon: ImageVector
    get() = when (this) {
        MainPlace.PATTERNS -> Icons.Filled.GridView
        MainPlace.ADD -> Icons.Filled.AddCircle
        MainPlace.THREADS -> Icons.Filled.Inventory2
        MainPlace.SETTINGS -> Icons.Filled.Settings
    }

/**
 * The frame of the four main places (Patterns, Add, Threads, Settings). They are always one tap
 * apart: in a bar at the bottom on a phone, down the left side on an open foldable or a tablet.
 */
@Composable
fun MainScaffold(nav: Navigator, title: String, actions: @Composable RowScope.() -> Unit = NoActions, content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            // The side bar needs the width, and the height for its four buttons, or it falls back to the bottom.
            val side = maxWidth >= Sizes.Medium
            val page: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Sizes.ScreenPadding, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f).semantics { heading() })
                        actions()
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                }
            }
            if (side) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.width(112.dp.roomy()).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainer)
                            .verticalScroll(rememberScrollState()).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) { for (place in MainPlace.entries) PlaceButton(nav, place, Modifier.fillMaxWidth()) }
                    page(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    page(Modifier.weight(1f).fillMaxWidth())
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) { for (place in MainPlace.entries) PlaceButton(nav, place, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun PlaceButton(nav: Navigator, place: MainPlace, modifier: Modifier) {
    val here = nav.place == place
    Surface(
        onClick = { if (!here || nav.backStack.size > 2) nav.go(place) },
        shape = MaterialTheme.shapes.medium,
        color = if (here) MaterialTheme.colorScheme.primary else Color.Transparent,
        contentColor = if (here) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.semantics { role = Role.Tab; selected = here },
    ) {
        Column(
            Modifier.heightIn(min = 68.dp).padding(horizontal = 2.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(place.icon, contentDescription = null, modifier = Modifier.size(28.dp))
            FitText(place.label, MaterialTheme.typography.labelMedium)
        }
    }
}

/** One line that shrinks (down to 14 sp) rather than being cut off, for words in narrow buttons. */
@Composable
fun FitText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val measurer = rememberTextMeasurer()
    // Shrunk words keep the height of full-size ones, so buttons in a row stay the same height.
    val height = with(LocalDensity.current) { remember(style, this) { measurer.measure("A", style, maxLines = 1).size.height.toDp() } }
    BoxWithConstraints(modifier.heightIn(min = height), contentAlignment = Alignment.Center) {
        val fitted = remember(text, style, constraints.maxWidth) {
            var s = style
            while (s.fontSize.value > 14f && measurer.measure(text, s, maxLines = 1, softWrap = false).size.width > constraints.maxWidth) {
                s = s.copy(fontSize = (s.fontSize.value - 1f).sp)
            }
            s
        }
        Text(text, style = fitted, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** A quiet top-bar button: icon and word, no box around it. */
@Composable
fun TopBarButton(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/**
 * Tabs across a page: the picked one is filled, so it shows without relying on colour alone.
 * With big text or many tabs they go on two rows, so no tab is ever hidden off the side.
 */
@Composable
fun PageTabs(labels: List<String>, picked: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val longest = labels.maxOf { it.length }
        val need = (longest * 9.5f * textRoom() + 14f).dp
        val perRow = if (need * labels.size <= maxWidth || labels.size < 3) labels.size else (labels.size + 1) / 2
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh, border = if (LocalEase.current.contrast) edge() else null) {
            Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                labels.withIndex().chunked(perRow).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for ((i, label) in row) {
                            val on = i == picked
                            Surface(
                                onClick = { onPick(i) },
                                shape = MaterialTheme.shapes.small,
                                color = if (on) MaterialTheme.colorScheme.primary else Color.Transparent,
                                contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f).semantics { role = Role.Tab; selected = on },
                            ) {
                                Box(Modifier.heightIn(min = 56.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                                    FitText(label, MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One choice out of several: filled and ticked when picked. */
@Composable
fun PickChip(text: String, picked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (picked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(if (LocalEase.current.contrast) 2.dp else 1.dp, if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
        modifier = modifier.semantics { role = Role.RadioButton; selected = picked },
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val mark = if (picked) Icons.Filled.Check else icon
            if (mark != null) {
                Icon(mark, contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** A row of [PickChip]s that wraps onto more lines when it has to. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun <T> PickRow(options: List<T>, picked: T?, label: (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier, icon: (T) -> ImageVector? = { null }) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (o in options) PickChip(label(o), o == picked, { onPick(o) }, icon = icon(o))
    }
}

/** An on/off setting: the whole row can be tapped. */
@Composable
fun SwitchRow(title: String, icon: ImageVector?, checked: Boolean, onChange: (Boolean) -> Unit, help: String? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        // The row handles the tap, so the switch only shows the state.
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** A name on the left and its figure on the right, or under it when the words are big. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun FactRow(name: String, value: String) {
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp))
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

/** A slider with its name above and − / + buttons at the ends, for hands that can't drag precisely. */
@Composable
fun LabelSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
    step: Float = (range.endInclusive - range.start) / 20f,
    valueText: String? = null,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (valueText != null) Text(valueText, style = MaterialTheme.typography.titleSmall)
        }
        if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallStep("−", "Less: $label", value > range.start) { onChange((value - step).coerceIn(range)) }
            Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f).heightIn(min = 56.dp).semantics { contentDescription = label })
            SmallStep("+", "More: $label", value < range.endInclusive) { onChange((value + step).coerceIn(range)) }
        }
    }
}

/** A square − or + button. [says] is read out by a screen reader. */
@Composable
fun SmallStep(text: String, says: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(0.dp),
        border = BorderStroke(1.5.dp, if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(56.dp).semantics { contentDescription = says },
    ) { Text(text, style = MaterialTheme.typography.titleLarge) }
}

/**
 * A big picture or chart with its controls: beside it (on the side picked) when the width allows,
 * below it on a phone. The picture always keeps at least half of the screen.
 */
@Composable
fun PictureAndPanel(
    picture: @Composable (Modifier) -> Unit,
    panel: @Composable (Modifier) -> Unit,
    panelLeft: Boolean = false,
    /** The most of the height the panel may take on a phone; it is only as tall as it needs. */
    panelShare: Float = 0.45f,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (fitsTwoPanes(maxWidth)) {
            val width = minOf(maxWidth / 2, (if (fitsWidePanes(maxWidth)) 400.dp else 330.dp).roomy())
            Row(Modifier.fillMaxSize()) {
                if (panelLeft) { panel(Modifier.width(width).fillMaxHeight()); VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                picture(Modifier.weight(1f).fillMaxHeight())
                if (!panelLeft) { VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant); panel(Modifier.width(width).fillMaxHeight()) }
            }
        } else {
            val most = maxHeight * panelShare
            Column(Modifier.fillMaxSize()) {
                picture(Modifier.weight(1f).fillMaxWidth())
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                panel(Modifier.fillMaxWidth().heightIn(max = most))
            }
        }
    }
}

/** A tall button with the icon above its word, for rows of tools. [on] means it is in use now. */
@Composable
fun ControlButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        color = if (on) colours.primary else colours.surface,
        contentColor = if (on) colours.onPrimary else if (enabled) colours.onSurface else colours.onSurface.copy(alpha = 0.45f),
        border = if (on) null else edge(),
        modifier = modifier.semantics { role = Role.Button; if (on) selected = true },
    ) {
        Column(
            Modifier.heightIn(min = 68.dp).padding(horizontal = 2.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            FitText(text, MaterialTheme.typography.labelMedium)
        }
    }
}

/** A white panel with a hairline edge: the one container used throughout the app. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surface,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val border = edge()
    if (onClick != null) {
        Surface(onClick = onClick, shape = shape, color = color, border = border, modifier = modifier) {
            Column(Modifier.padding(padding), content = content)
        }
    } else {
        Surface(shape = shape, color = color, border = border, modifier = modifier) {
            Column(Modifier.padding(padding), content = content)
        }
    }
}

/** A small heading above a group of things. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.padding(top = 8.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** A button with an icon and a word on it. Icons are never shown without a label. */
@Composable
fun LabelButton(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    outlined: Boolean = false,
    enabled: Boolean = true,
) {
    val inner: @Composable () -> Unit = {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
    val padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    if (outlined) {
        OutlinedButton(onClick, modifier.heightIn(min = Sizes.TouchTarget), enabled = enabled, shape = MaterialTheme.shapes.medium, contentPadding = padding,
            border = BorderStroke(1.5.dp, if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant)) { inner() }
    } else {
        Button(onClick, modifier.heightIn(min = Sizes.TouchTarget), enabled = enabled, shape = MaterialTheme.shapes.medium, contentPadding = padding) { inner() }
    }
}

/** A large, full-width main action. */
@Composable
fun BigButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, subtitle: String? = null) {
    Button(
        onClick,
        modifier.fillMaxWidth().heightIn(min = Sizes.BigButtonHeight),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Asks before anything permanent, in plain words. The safe choice is always offered. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String,
    cancelText: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    dangerous: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(
                onConfirm,
                modifier = Modifier.heightIn(min = Sizes.TouchTarget),
                colors = if (dangerous) ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ) else ButtonDefaults.buttonColors(),
            ) { Text(confirmText, style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = {
            OutlinedButton(onCancel, modifier = Modifier.heightIn(min = Sizes.TouchTarget)) {
                Text(cancelText, style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

@Composable
fun NoticeDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(onDismiss, modifier = Modifier.heightIn(min = Sizes.TouchTarget).widthIn(min = 120.dp)) {
                Text("OK", style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

@Composable
fun BusyDialog(text: String) {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Row(Modifier.padding(32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                CircularProgressIndicator(Modifier.size(48.dp), strokeWidth = 5.dp)
                Text(text, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/**
 * A fold: one row with an icon, a short name and (optionally) the current choice. Tap it and
 * its buttons unfold underneath; tap again and they fold away. Used everywhere in the app so
 * screens show only what's needed until a fold is opened.
 */
@Composable
fun Fold(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    value: String? = null,
    startOpen: Boolean = false,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    val shape = MaterialTheme.shapes.large
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = if (open) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else edge(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Surface(onClick = { open = !open }, color = Color.Transparent, shape = shape) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(
                        if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (open) "Fold away" else "Open",
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            AnimatedVisibility(open) {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    content { open = false }
                }
            }
        }
    }
}
