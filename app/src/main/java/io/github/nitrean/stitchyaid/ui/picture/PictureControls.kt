package io.github.nitrean.stitchyaid.ui.picture

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Portrait
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.image.BackgroundMode
import io.github.nitrean.stitchyaid.core.image.BrushKind
import io.github.nitrean.stitchyaid.core.image.ColourRange
import io.github.nitrean.stitchyaid.core.image.CropShape
import io.github.nitrean.stitchyaid.core.image.DotStitch
import io.github.nitrean.stitchyaid.core.image.FloatImage
import io.github.nitrean.stitchyaid.core.image.HueShift
import io.github.nitrean.stitchyaid.core.image.ImageFilters
import io.github.nitrean.stitchyaid.core.image.LevelChannel
import io.github.nitrean.stitchyaid.core.image.LevelSet
import io.github.nitrean.stitchyaid.core.image.NormRect
import io.github.nitrean.stitchyaid.core.image.PatternGenerator
import io.github.nitrean.stitchyaid.core.image.PictureSettings
import io.github.nitrean.stitchyaid.core.image.PictureStyle
import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.threads.FabricCalculator
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.chart.Swatch
import io.github.nitrean.stitchyaid.ui.common.ControlButton
import io.github.nitrean.stitchyaid.ui.common.FactRow
import io.github.nitrean.stitchyaid.ui.common.Fold
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.LabelSlider
import io.github.nitrean.stitchyaid.ui.common.PickRow
import io.github.nitrean.stitchyaid.ui.common.SectionTitle
import io.github.nitrean.stitchyaid.ui.common.SwitchRow
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge)

internal fun percent(v: Float) = "${(v * 100).roundToInt()}%"

/** For sliders with nothing in the middle: +20, 0, −20. */
internal fun signed(v: Float) = (v * 100).roundToInt().let { if (it > 0) "+$it" else if (it < 0) "−${-it}" else "0" }

internal fun degrees(v: Float) = v.roundToInt().let { if (it > 0) "+$it°" else if (it < 0) "−${-it}°" else "0°" }

// ---- Crop ----------------------------------------------------------------------

/** Ready-made shapes for the crop box: width divided by height. */
private enum class CropPreset(val label: String, val ratio: Float?) { WHOLE("Whole picture", null), SQUARE("Square", 1f), UPRIGHT("Upright", 3f / 4f), WIDE("Wide", 4f / 3f) }

@Composable
internal fun CropControls(session: PictureSession) {
    val s = session.settings
    val (w, h) = session.pictureSize.let { if (s.quarterTurns % 2 != 0) it.second to it.first else it }
    val aspect = w.toFloat() / h.coerceAtLeast(1)
    val box = s.crop
    val now = if (box == null) CropPreset.WHOLE else CropPreset.entries.firstOrNull { it.ratio != null && abs(box.width * aspect / box.height / it.ratio - 1f) < 0.01f }
    Hint("Drag the round handles to keep the part you want.")
    PickRow(CropPreset.entries, now, { it.label }, { p -> session.update { it.copy(crop = p.ratio?.let { r -> middleBox(r, aspect) }, subject = null) } })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ControlButton("Turn", Icons.AutoMirrored.Filled.RotateRight, Modifier.weight(1f)) { session.update { it.turned() } }
        ControlButton("Mirror", Icons.Filled.Flip, Modifier.weight(1f), on = s.mirrored) { session.update { it.flipped() } }
    }
    Text("Shape", style = MaterialTheme.typography.titleSmall)
    PickRow(CropShape.entries, s.shape, { it.label }, { v -> session.update { it.copy(shape = v) } })
}

/** The biggest box of this shape in the middle of the picture. */
private fun middleBox(ratio: Float, aspect: Float): NormRect =
    if (ratio >= aspect) (aspect / ratio).let { NormRect(0f, (1 - it) / 2, 1f, (1 + it) / 2) } else (ratio / aspect).let { NormRect((1 - it) / 2, 0f, (1 + it) / 2, 1f) }

// ---- Picture -------------------------------------------------------------------

@Composable
internal fun LightControls(session: PictureSession) {
    val s = session.settings
    LabelButton("Fix the light for me", Icons.Filled.AutoFixHigh, session::fixLight, Modifier.fillMaxWidth(), enabled = session.histogram != null)
    LabelButton("Change a part with a brush", Icons.Filled.Brush, { session.paint() }, Modifier.fillMaxWidth(), outlined = true)
    LabelSlider("Brightness", s.brightness, -1f..1f, { v -> session.update { it.copy(brightness = v) } }, valueText = signed(s.brightness))
    LabelSlider("Contrast", s.contrast, -1f..1f, { v -> session.update { it.copy(contrast = v) } }, valueText = signed(s.contrast))
    LabelSlider("Saturation", s.saturation, -1f..1f, { v -> session.update { it.copy(saturation = v) } }, help = "How strong the colours are.", valueText = signed(s.saturation))
    LabelSlider("Hue", s.hue, -180f..180f, { v -> session.update { it.copy(hue = v) } }, help = "Turns every colour into another.", step = 10f, valueText = degrees(s.hue))
    if (s.hue != 0f) HueStrip { ImageFilters.colourShift(it, 0f, 0f, s.hue) }
    OneColour(session)

    Fold("Look", Icons.Filled.Style, value = s.style.label) { close ->
        PickRow(PictureStyle.entries, s.style, { it.label }, { v -> session.update { it.copy(style = v) }; close() })
    }
    Fold("Background", Icons.Filled.Portrait, value = s.background.label) {
        Hint("What happens to everything round the main subject.")
        PickRow(BackgroundMode.entries, s.background, { it.label }, { v ->
            val first = !s.usesSubject && s.subject == null && v != BackgroundMode.KEEP
            session.update { it.copy(background = v) }
            if (first) session.placeSubject(true)
        })
        if (s.background != BackgroundMode.KEEP) SubjectButton(session)
    }
    Fold("Soften and clean", Icons.Filled.BlurOn, value = "Blur ${percent(s.blur)}, speckles ${percent(s.speckles)}") {
        LabelSlider("Blur", s.blur, 0f..1f, { v -> session.update { it.copy(blur = v) } }, valueText = percent(s.blur))
        LabelSlider("Remove speckles", s.speckles, 0f..1f, { v -> session.update { it.copy(speckles = v) } }, help = "Dust, noise and tiny dots.", step = 1f / 3, valueText = percent(s.speckles))
        LabelSlider("Smooth patches", s.smoothAreas, 0f..1f, { v -> session.update { it.copy(smoothAreas = v) } }, help = "Evens out colours but keeps the edges.", valueText = percent(s.smoothAreas))
        LabelSlider("Sharpen edges", s.edgeStrength, 0f..1f, { v -> session.update { it.copy(edgeStrength = v) } }, valueText = percent(s.edgeStrength))
    }
    Fold("Tone of the colours", Icons.Filled.Palette, value = if (s.warmth == 0f && s.tint == 0f) "As in the photo" else "Changed") {
        LabelSlider("Warmth", s.warmth, -1f..1f, { v -> session.update { it.copy(warmth = v) } }, help = "Left: cooler and bluer. Right: warmer and golden.", valueText = signed(s.warmth))
        LabelSlider("Green to pink", s.tint, -1f..1f, { v -> session.update { it.copy(tint = v) } }, valueText = signed(s.tint))
    }
    Levels(session)
    LabelButton("Undo all picture changes", Icons.Filled.Restore, {
        session.update { now ->
            val fresh = PictureSettings()
            now.copy(
                brightness = 0f, contrast = 0f, saturation = 0f, warmth = 0f, tint = 0f, hue = 0f, levels = emptyMap(),
                ranges = emptyMap(), strokes = emptyList(), blur = 0f,
                speckles = fresh.speckles, smoothAreas = fresh.smoothAreas, edgeStrength = fresh.edgeStrength, style = fresh.style, background = fresh.background,
            )
        }
    }, Modifier.fillMaxWidth(), outlined = true)
}

/** Hue, saturation and brightness of only the reds, only the blues… */
@Composable
private fun OneColour(session: PictureSession) {
    val s = session.settings
    var range by remember { mutableStateOf(ColourRange.RED) }
    val now = s.shift(range)
    fun set(to: HueShift) = session.update { it.withShift(range, to) }
    Fold("One colour at a time", Icons.Filled.Tune, value = if (s.ranges.isEmpty()) "Only the reds, only the blues…" else s.ranges.keys.sorted().joinToString { it.label } + " changed") {
        PickRow(ColourRange.entries, range, { it.label }, { range = it })
        val which = range.label.lowercase()
        LabelSlider("Hue of $which", now.hue, -180f..180f, { set(now.copy(hue = it)) }, step = 10f, valueText = degrees(now.hue))
        LabelSlider("Saturation of $which", now.saturation, -1f..1f, { set(now.copy(saturation = it)) }, valueText = signed(now.saturation))
        LabelSlider("Brightness of $which", now.brightness, -1f..1f, { set(now.copy(brightness = it)) }, valueText = signed(now.brightness))
        HueStrip { ImageFilters.colourRanges(it, s.ranges) }
        if (!now.isPlain) LabelButton("Put back", Icons.Filled.Restore, { set(HueShift()) }, outlined = true)
    }
}

/** All colours in a row, and under them what [change] makes of each. */
@Composable
internal fun HueStrip(change: (FloatImage) -> Unit) {
    val n = 72
    val before = remember { IntArray(n) { android.graphics.Color.HSVToColor(floatArrayOf(it * 360f / n, 0.75f, 0.85f)) } }
    val after = RgbImage(n, 1, before.copyOf()).toFloat().also(change).toRgb().pixels
    // The slider says the same in words.
    Canvas(Modifier.fillMaxWidth().height(48.dp).border(1.dp, MaterialTheme.colorScheme.outline).padding(1.dp).clearAndSetSemantics {}) {
        val step = size.width / n
        for (i in 0 until n) {
            drawRect(Color(before[i]), Offset(i * step, 0f), Size(step + 1, size.height / 2))
            drawRect(Color(after[i]), Offset(i * step, size.height / 2), Size(step + 1, size.height / 2))
        }
    }
}

@Composable
private fun SubjectButton(session: PictureSession) {
    if (session.placingSubject) Hint("Drag the box so it fits round the subject.")
    LabelButton(if (session.placingSubject) "The box is right" else "Move the box round the subject", Icons.Filled.CropFree,
        { session.placeSubject(!session.placingSubject) }, Modifier.fillMaxWidth(), outlined = !session.placingSubject)
}

/** Levels, with a picture of how much of the photo is dark, middling and light. */
@Composable
private fun Levels(session: PictureSession) {
    val s = session.settings
    var channel by remember { mutableStateOf(LevelChannel.ALL) }
    val level = s.level(channel)
    fun set(l: LevelSet) = session.update { it.copy(levels = if (l.isPlain) it.levels - channel else it.levels + (channel to l)) }
    Fold("Levels", Icons.Filled.Equalizer, value = if (s.levels.isEmpty()) "Dark, middle and light" else "Changed") {
        PickRow(LevelChannel.entries, channel, { it.label }, { channel = it })
        session.histogram?.let { Histogram(it, level) }
        LabelSlider("Darkest", level.dark, 0f..0.9f, { set(level.copy(dark = it.coerceAtMost(level.light - 0.05f))) }, help = "Right: more becomes black.", valueText = percent(level.dark))
        LabelSlider("Middle", level.middle, -1f..1f, { set(level.copy(middle = it)) }, help = "Left: darker. Right: lighter.", valueText = signed(level.middle))
        LabelSlider("Lightest", level.light, 0.1f..1f, { set(level.copy(light = it.coerceAtLeast(level.dark + 0.05f))) }, help = "Left: more becomes white.", valueText = percent(level.light))
        if (!level.isPlain) LabelButton("Put back", Icons.Filled.Restore, { set(LevelSet()) }, outlined = true)
    }
}

@Composable
private fun Histogram(counts: IntArray, level: LevelSet) {
    val bars = MaterialTheme.colorScheme.onSurfaceVariant
    val marks = MaterialTheme.colorScheme.primary
    val most = remember(counts) { counts.sorted()[250].coerceAtLeast(1) }
    // The sliders below say the same in words.
    Canvas(Modifier.fillMaxWidth().height(90.dp).border(1.dp, MaterialTheme.colorScheme.outline).padding(2.dp).clearAndSetSemantics {}) {
        val step = size.width / 64
        for (i in 0 until 64) {
            val n = (0 until 4).sumOf { counts[i * 4 + it] } / 4f
            val tall = (n / most).coerceAtMost(1f) * size.height
            drawRect(bars, Offset(i * step, size.height - tall), Size(step * 0.85f, tall))
        }
        for (x in listOf(level.dark, level.light)) drawLine(marks, Offset(x * size.width, 0f), Offset(x * size.width, size.height), 4.dp.toPx())
    }
}

// ---- Colours -------------------------------------------------------------------

@Composable
internal fun ColourControls(vm: AppViewModel, session: PictureSession) {
    val s = session.settings
    val pattern = session.pattern
    LabelSlider(
        "Most colours", s.maxColors.toFloat(), 2f..60f, { v -> session.update { it.copy(maxColors = v.roundToInt()) } },
        help = "Fewer is easier to stitch, more looks more like the photo.", step = 1f, valueText = "${s.maxColors}",
    )
    val box = remember(vm.threads.owned) { vm.pictures.boxCodes(vm.threads.owned) }
    if (box.isNotEmpty() || session.onlyThreads != null) {
        SwitchRow("Only threads in my box", null, session.onlyThreads != null, { session.useOnly(if (it) box else null) }, help = "${box.size} colours")
    }
    SwitchRow("Soft shading", null, s.blend, { v -> session.update { it.copy(blend = v) } }, help = "Mixes stitches of two colours. More work to stitch.")
    LabelSlider("Join similar colours", s.mergeSimilar, 0f..1f, { v -> session.update { it.copy(mergeSimilar = v) } }, valueText = percent(s.mergeSimilar))
    LabelButton("Merge colours with a brush", Icons.Filled.Brush, { session.paint(BrushKind.MERGE) }, Modifier.fillMaxWidth(), outlined = true)
    if (pattern == null) return
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    SectionTitle("${pattern.palette.size} DMC threads")
    Hint("Tap a colour in the pattern, or Change, to use another thread.")
    val counts = remember(pattern) { pattern.stitchCounts() }
    pattern.palette.forEachIndexed { i, e ->
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            Swatch(e.thread.rgb, e.symbol, 44)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${e.thread.label}  ${e.thread.name}", style = MaterialTheme.typography.titleSmall)
                Text(if (counts[i] > 0) "${counts[i]} stitches" else "Special stitches only", style = MaterialTheme.typography.bodyMedium)
            }
            LabelButton("Change", null, { session.changing = i }, outlined = true)
        }
    }
    if (s.edits.isNotEmpty()) LabelButton("Put all threads back", Icons.Filled.Restore, { session.update { it.copy(edits = emptyList()) } }, Modifier.fillMaxWidth(), outlined = true)
    val changing = session.changing
    if (changing in pattern.palette.indices) ThreadChangeDialog(session, pattern, changing) { session.changing = -1 }
}

// ---- Stitches ------------------------------------------------------------------

private enum class SizePreset(val label: String, val width: Int) { SMALL("Small", 60), MEDIUM("Medium", 100), LARGE("Large", 150), VERY_LARGE("Very large", 220) }

@Composable
internal fun StitchControls(session: PictureSession) {
    val s = session.settings
    OutlinedTextField(
        value = session.title, onValueChange = { session.title = it.take(80) }, label = { Text("Name") }, singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth(),
    )
    Text("Size", style = MaterialTheme.typography.titleMedium)
    PickRow(SizePreset.entries, SizePreset.entries.firstOrNull { it.width == s.widthStitches }, { it.label }, { p -> session.update { it.copy(widthStitches = p.width) } })
    LabelSlider(
        "Stitches across", s.widthStitches.toFloat(), PatternGenerator.MIN_WIDTH.toFloat()..PatternGenerator.MAX_WIDTH.toFloat(),
        { v -> session.update { it.copy(widthStitches = v.roundToInt()) } }, step = 5f, valueText = "${s.widthStitches}",
    )
    val high = s.heightFor(session.pictureSize.first, session.pictureSize.second)
    val size = FabricCalculator.size(s.widthStitches, high, s.fabricCount, overTwo = false, marginCm = 0.0)
    FactRow("Pattern", "${s.widthStitches} × $high stitches")
    FactRow("Finished", "%.1f × %.1f cm".format(size.designCmW, size.designCmH))
    FactRow("", "%.1f × %.1f inches".format(size.designInW, size.designInH))
    Fold("Fabric", Icons.Filled.GridOn, value = "${s.fabricCount} count") { close ->
        PickRow(FabricCalculator.COUNTS, s.fabricCount, { "$it" }, { n -> session.update { it.copy(fabricCount = n) }; close() })
    }

    SectionTitle("Easy to stitch")
    LabelSlider(
        "Remove stray stitches", s.tidy, 0f..1f, { v -> session.update { it.copy(tidy = v) } },
        help = if (s.blend) "Off while Soft shading is on." else "Tiny patches take the colour round them.", step = 1f / 8, valueText = if (s.blend) "Off" else percent(s.tidy),
    )
    LabelSlider(
        "Leave out little-used colours", s.fewestStitches.toFloat(), 1f..100f, { v -> session.update { it.copy(fewestStitches = v.roundToInt()) } },
        help = "Colours with fewer stitches than this.", step = 1f, valueText = "${s.fewestStitches}",
    )

    SectionTitle("Special stitches")
    SwitchRow("Outlines in backstitch", null, s.outline, { v -> session.update { it.copy(outline = v) } }, help = "Lines along the main edges")
    if (s.outline) {
        var picking by remember { mutableStateOf(false) }
        LabelSlider("How many lines", s.outlineAmount, 0f..1f, { v -> session.update { it.copy(outlineAmount = v) } }, valueText = percent(s.outlineAmount))
        val thread = s.outlineThread?.let { ThreadCatalog.DMC.find(it) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (thread != null) Swatch(thread.rgb, "", 44)
            Text(thread?.label ?: "The darkest thread", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            LabelButton("Change", null, { picking = true }, outlined = true)
        }
        if (picking) ThreadChooserDialog("Outline colour", thread?.rgb ?: 0, { t -> picking = false; session.update { it.copy(outlineThread = t.code) } }) { picking = false }
    }
    SwitchRow("Smooth slanting edges", null, s.roundEdges, { v -> session.update { it.copy(roundEdges = v) } }, help = "With three-quarter and quarter stitches")
    SwitchRow("Half stitches in the background", null, s.halfBackground, { v ->
        val first = v && !s.usesSubject && s.subject == null
        session.update { it.copy(halfBackground = v) }
        if (first) session.placeSubject(true)
    }, help = "Quicker, and it looks further away")
    if (s.halfBackground) SubjectButton(session)
    Text("Single bright or dark dots", style = MaterialTheme.typography.titleSmall)
    Hint("Eyes, stars and sparkles can stand out.")
    PickRow(DotStitch.entries, s.dots, { if (it == DotStitch.NONE) "Plain" else it.label }, { v -> session.update { it.copy(dots = v) } })
}
