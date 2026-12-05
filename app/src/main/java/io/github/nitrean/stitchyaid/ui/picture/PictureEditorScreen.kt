package io.github.nitrean.stitchyaid.ui.picture

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FilterCenterFocus
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.image.BackgroundMode
import io.github.nitrean.stitchyaid.core.image.NormRect
import io.github.nitrean.stitchyaid.core.image.PatternGenerator
import io.github.nitrean.stitchyaid.core.image.PictureStyle
import io.github.nitrean.stitchyaid.core.threads.SkeinCalculator
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.BigButton
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Picture to pattern. There is no brush or drawing here on purpose: every control
 * changes the whole picture (filters, clean-up, styles, colours), so the picture
 * is never spoiled. The only thing drawn is a box around the subject.
 */
@Composable
fun PictureEditorScreen(vm: AppViewModel, session: PictureSession) {
    AppScaffold(title = "Picture to pattern", onBack = vm::back, onHome = vm::home) {
        if (session.source == null && session.pdfThumbs.isNotEmpty()) {
            PdfPagePicker(session.pdfThumbs, vm::pickPdfPage)
            return@AppScaffold
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            val previewHeight = maxHeight * 0.42f
            if (wide) {
                val panel = if (maxWidth >= 900.dp) 420.dp else 360.dp
                Row(Modifier.fillMaxSize()) {
                    PreviewArea(session, Modifier.weight(1f).fillMaxHeight())
                    VerticalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outline)
                    Controls(vm, session, Modifier.width(panel).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    PreviewArea(session, Modifier.fillMaxWidth().height(previewHeight))
                    HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outline)
                    Controls(vm, session, Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PdfPagePicker(thumbs: List<ImageBitmap>, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Which page has the chart (or the picture) you want?", style = MaterialTheme.typography.titleLarge)
        Text(
            "Needlework turns the page into a pattern. For the cleanest result, crop to the chart afterwards " +
                "and set the width to the number of stitches across.",
            style = MaterialTheme.typography.bodyMedium,
        )
        LazyVerticalGrid(columns = GridCells.Adaptive(180.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(thumbs) { i, bmp ->
                Card(onClick = { onPick(i) }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
                        Image(bmp, contentDescription = "Page ${i + 1}", modifier = Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height))
                        Text("Page ${i + 1}", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun PreviewArea(session: PictureSession, modifier: Modifier) {
    val s = session.settings
    val bitmap = when (session.preview) {
        PreviewMode.PATTERN -> session.patternBitmap
        PreviewMode.FILTERED -> session.filteredBitmap
        PreviewMode.ORIGINAL -> session.sourceBitmap
    } ?: session.sourceBitmap
    Column(modifier.background(Color(0xFFD9D4C7))) {
        FlowRow(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in PreviewMode.entries) {
                FilterChip(
                    selected = session.preview == m,
                    onClick = {
                        session.preview = m
                        // The crop box belongs to the whole picture; the subject box to the cropped one.
                        if (m == PreviewMode.ORIGINAL && session.boxTool == BoxTool.SUBJECT) session.boxTool = BoxTool.NONE
                        if (m != PreviewMode.ORIGINAL && session.boxTool == BoxTool.CROP) session.boxTool = BoxTool.NONE
                    },
                    label = { Text(m.label, style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.heightIn(min = 52.dp),
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            if (bitmap != null) {
                val aspect = bitmap.width.toFloat() / bitmap.height
                Box(Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f)) {
                    Image(
                        bitmap,
                        contentDescription = "Preview",
                        contentScale = ContentScale.FillBounds,
                        filterQuality = if (session.preview == PreviewMode.PATTERN) FilterQuality.None else FilterQuality.Low,
                        modifier = Modifier.fillMaxSize(),
                    )
                    val boxOnThisView = when (session.preview) {
                        PreviewMode.ORIGINAL -> s.crop
                        else -> s.subject
                    }
                    BoxOverlay(
                        rect = boxOnThisView,
                        active = session.boxTool != BoxTool.NONE,
                        onDrawn = { r ->
                            when (session.boxTool) {
                                BoxTool.SUBJECT -> session.update { it.copy(subject = r, background = if (it.background == BackgroundMode.KEEP) BackgroundMode.BLUR else it.background) }
                                BoxTool.CROP -> session.update { it.copy(crop = r, subject = null) }
                                BoxTool.NONE -> Unit
                            }
                        },
                    )
                }
            }
            if (session.working) {
                CircularProgressIndicator(Modifier.align(Alignment.TopEnd).size(40.dp), strokeWidth = 4.dp)
            }
            if (session.boxTool != BoxTool.NONE) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                ) {
                    Text(
                        if (session.boxTool == BoxTool.SUBJECT) "Drag a box around the subject" else "Drag a box around the part to keep",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
        session.result?.pattern?.let { p ->
            val (wCm, hCm) = SkeinCalculator.finishedSizeCm(p.width, p.height, p.fabricCount)
            Text(
                "${p.width} × ${p.height} stitches · ${p.palette.size} colours · about ${wCm.roundToInt()} × ${hCm.roundToInt()} cm on ${p.fabricCount}-count",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

/** Shows the subject or crop box, and lets the person drag a new one when a box tool is on. */
@Composable
private fun BoxOverlay(rect: NormRect?, active: Boolean, onDrawn: (NormRect) -> Unit) {
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    val color = MaterialTheme.colorScheme.secondary
    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(active) {
                if (!active) return@pointerInput
                detectDragGestures(
                    onDragStart = { dragStart = it; dragEnd = it },
                    onDrag = { change, _ -> dragEnd = change.position },
                    onDragEnd = {
                        val a = dragStart; val b = dragEnd
                        if (a != null && b != null) {
                            val r = NormRect(a.x / size.width, a.y / size.height, b.x / size.width, b.y / size.height).normalized()
                            if (r.width > 0.03f && r.height > 0.03f) onDrawn(r)
                        }
                        dragStart = null; dragEnd = null
                    },
                    onDragCancel = { dragStart = null; dragEnd = null },
                )
            },
    ) {
        val a = dragStart; val b = dragEnd
        val r: Rect? = if (a != null && b != null) {
            Rect(Offset(min(a.x, b.x), min(a.y, b.y)), Offset(max(a.x, b.x), max(a.y, b.y)))
        } else rect?.let { Rect(it.left * size.width, it.top * size.height, it.right * size.width, it.bottom * size.height) }
        if (r != null) {
            // Dim everything outside the box a little so the box is easy to see.
            val dim = Color(0x66000000)
            drawRect(dim, Offset.Zero, Size(size.width, r.top))
            drawRect(dim, Offset(0f, r.bottom), Size(size.width, size.height - r.bottom))
            drawRect(dim, Offset(0f, r.top), Size(r.left, r.height))
            drawRect(dim, Offset(r.right, r.top), Size(size.width - r.right, r.height))
            drawRect(Color.White, r.topLeft, r.size, style = Stroke(6f))
            drawRect(color, r.topLeft, r.size, style = Stroke(3f))
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun Controls(vm: AppViewModel, session: PictureSession, modifier: Modifier) {
    val s = session.settings
    val set = session::update
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BigButton("Create pattern", Icons.Filled.Check, vm::createFromPicture, subtitle = "Save it and start stitching")

        Section("Size") {
            NumberSlider("Width", "${s.widthStitches} stitches", s.widthStitches.toFloat(), PatternGenerator.MIN_WIDTH.toFloat()..300f) {
                set { st -> st.copy(widthStitches = it.roundToInt()) }
            }
            session.source?.let { src -> Text("Height follows the picture: ${s.heightFor(src.width, src.height)} stitches", style = MaterialTheme.typography.bodyMedium) }
            Text("Fabric", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (count in listOf(11, 14, 16, 18, 22, 28)) Chip("$count-count", s.fabricCount == count) { set { it.copy(fabricCount = count) } }
            }
        }

        Section("Style") {
            Text("A ready-made look. Real photos have lots of tiny detail; these make it easier to stitch.", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (style in PictureStyle.entries) Chip(style.label, s.style == style) { set { it.copy(style = style) } }
            }
            Text(s.style.description, style = MaterialTheme.typography.bodyMedium)
        }

        Section("Subject and background") {
            Text("Draw a box around the subject. Needlework works out the subject's outline and treats the rest as background.", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelButton(
                    if (session.boxTool == BoxTool.SUBJECT) "Drawing box…" else "Box around subject",
                    Icons.Filled.FilterCenterFocus,
                    {
                        session.boxTool = if (session.boxTool == BoxTool.SUBJECT) BoxTool.NONE else BoxTool.SUBJECT
                        if (session.preview == PreviewMode.ORIGINAL) session.preview = PreviewMode.FILTERED
                    },
                    outlined = session.boxTool != BoxTool.SUBJECT,
                )
                if (s.subject != null) LabelButton("No subject", null, { set { it.copy(subject = null, background = BackgroundMode.KEEP) } }, outlined = true)
            }
            if (s.subject != null) {
                Text("Background", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (mode in BackgroundMode.entries) Chip(mode.label, s.background == mode) { set { it.copy(background = mode) } }
                }
            }
            Text("Crop", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelButton(
                    if (session.boxTool == BoxTool.CROP) "Drawing crop…" else "Crop picture",
                    Icons.Filled.Crop,
                    {
                        session.boxTool = if (session.boxTool == BoxTool.CROP) BoxTool.NONE else BoxTool.CROP
                        session.preview = PreviewMode.ORIGINAL
                    },
                    outlined = session.boxTool != BoxTool.CROP,
                )
                if (s.crop != null) LabelButton("Whole picture", null, { set { it.copy(crop = null, subject = null) } }, outlined = true)
            }
        }

        Section("Picture") {
            PercentSlider("Brightness", s.brightness, -1f..1f) { v -> set { it.copy(brightness = v) } }
            PercentSlider("Contrast", s.contrast, -1f..1f) { v -> set { it.copy(contrast = v) } }
            PercentSlider("Colour strength", s.saturation, -1f..1f) { v -> set { it.copy(saturation = v) } }
        }

        Section("Clean up") {
            PercentSlider("Remove noise and speckles", s.noiseCleanup, 0f..1f) { v -> set { it.copy(noiseCleanup = v) } }
            PercentSlider("Smooth areas (keeps edges)", s.smoothAreas, 0f..1f) { v -> set { it.copy(smoothAreas = v) } }
            PercentSlider("Strengthen edges", s.edgeStrength, 0f..1f) { v -> set { it.copy(edgeStrength = v) } }
        }

        Section("Colours") {
            NumberSlider("Most colours", "${s.maxColors}", s.maxColors.toFloat(), 2f..60f) { v -> set { it.copy(maxColors = v.roundToInt()) } }
            PercentSlider("Colour precision", s.colorPrecision, 0f..1f, low = "merge similar", high = "keep every shade") { v -> set { it.copy(colorPrecision = v) } }
            PercentSlider("Colour depth", 1f - s.colorDepth, 0f..1f, low = "few shades", high = "full") { v -> set { it.copy(colorDepth = 1f - v) } }
            SwitchRow("Blend colours (dithering)", "Smoother shading, but more scattered stitches", s.dithering) { v -> set { it.copy(dithering = v) } }
        }

        Section("Detail and lines") {
            PercentSlider("Detail", 1f - s.detailCleanup, 0f..1f, low = "easy to stitch", high = "every stitch") { v -> set { it.copy(detailCleanup = 1f - v) } }
            SwitchRow("Backstitch outlines", "Dark lines along strong edges", s.outline) { v -> set { it.copy(outline = v) } }
            if (s.outline) PercentSlider("Outline amount", s.outlineAmount, 0f..1f, low = "main edges", high = "many lines") { v -> set { it.copy(outlineAmount = v) } }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LabelButton("Reset all", Icons.Filled.Refresh, session::reset, outlined = true)
        }
        BigButton("Create pattern", Icons.Filled.Check, vm::createFromPicture, subtitle = "Save it and start stitching")
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, style = MaterialTheme.typography.labelLarge) },
        modifier = Modifier.heightIn(min = 52.dp),
    )
}

@Composable
private fun NumberSlider(label: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.titleSmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton("−") { onChange((value - 1f).coerceIn(range)) }
            Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            StepButton("+") { onChange((value + 1f).coerceIn(range)) }
        }
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.size(52.dp).clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) { Text(text, style = MaterialTheme.typography.titleLarge) }
    }
}

@Composable
private fun PercentSlider(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>,
    low: String? = null, high: String? = null, onChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            val shown = if (range.start < 0f) (value * 100).roundToInt().let { if (it > 0) "+$it" else "$it" } else "${(value * 100).roundToInt()}%"
            Text(shown, style = MaterialTheme.typography.titleSmall)
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range)
        if (low != null && high != null) {
            Row {
                Text(low, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Text(high, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
