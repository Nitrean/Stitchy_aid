package io.github.nitrean.stitchyaid.ui.scan

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.scan.ChartStyle
import io.github.nitrean.stitchyaid.core.scan.ColourFix
import io.github.nitrean.stitchyaid.core.scan.ColourSettings
import io.github.nitrean.stitchyaid.core.scan.Pt
import io.github.nitrean.stitchyaid.core.scan.Quad
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.BigButton
import io.github.nitrean.stitchyaid.ui.common.FullScreenPreview
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The pattern scanner: photos of a paper pattern, pictures, or a PDF go in;
 * a stitchable pattern comes out. Four steps, one per tab: crop, squares, colours, finish.
 */
@Composable
fun ScanScreen(vm: AppViewModel, session: ScanSession) {
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> vm.cameraShotTaken(ok) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> if (uris.isNotEmpty()) vm.scanAddPictures(uris) }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.scanOpenPdf(uri) }
    val actions = ScanActions(
        takePhoto = {
            try { camera.launch(vm.newCameraUri()) } catch (e: ActivityNotFoundException) { vm.noCamera() }
        },
        pickPictures = { gallery.launch("image/*") },
        pickPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
    )

    AppScaffold(title = "Scan a pattern", onBack = vm::back, onHome = vm::home) {
        if (session.shots.isEmpty()) {
            SourcePicker(actions)
            return@AppScaffold
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 700.dp
            val panelWidth = if (maxWidth >= 1000.dp) 440.dp else 380.dp
            val previewHeight = maxHeight * 0.45f
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Preview(session, Modifier.weight(1f).fillMaxHeight().padding(12.dp))
                    VerticalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outline)
                    Controls(vm, session, actions, Modifier.width(panelWidth).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Preview(session, Modifier.fillMaxWidth().height(previewHeight).padding(8.dp))
                    HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outline)
                    Controls(vm, session, actions, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

private class ScanActions(val takePhoto: () -> Unit, val pickPictures: () -> Unit, val pickPdf: () -> Unit)

@Composable
private fun SourcePicker(actions: ScanActions) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding).widthIn(max = 760.dp),
        verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
    ) {
        Text(
            "Turn a paper or PDF pattern into one you can tick off in the Stitcher.",
            style = MaterialTheme.typography.titleLarge,
        )
        BigButton("Take photos of a paper pattern", Icons.Filled.PhotoCamera, actions.takePhoto,
            subtitle = "Lay the page flat in good light. You can take more than one photo for a clearer scan.")
        BigButton("Use pictures you already have", Icons.Filled.PhotoLibrary, actions.pickPictures,
            subtitle = "Pick one or more photos or screenshots of the same chart")
        BigButton("Open a PDF pattern", Icons.Filled.PictureAsPdf, actions.pickPdf,
            subtitle = "Needlework finds the chart page and the list of thread colours")
    }
}

// ---- Preview -------------------------------------------------------------------

@Composable
private fun Preview(session: ScanSession, modifier: Modifier) {
    var fullScreen by remember { mutableStateOf(false) }
    val shot = session.shots.getOrNull(session.selected)
    val image: ImageBitmap? = when (session.step) {
        ScanStep.CROP -> shot?.bitmap
        ScanStep.GRID -> session.gridBitmap
        ScanStep.COLOUR -> session.colourBitmap
        ScanStep.FINISH -> session.resultBitmap
    }
    Box(
        modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Color(0xFFE7EFEA)),
    ) {
        if (session.step == ScanStep.CROP && shot != null) {
            CornerEditor(shot.bitmap, shot.quad, { q -> session.setQuad(session.selected, q) }, Modifier.fillMaxSize())
        } else if (image != null) {
            Image(
                image,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                filterQuality = if (session.step == ScanStep.FINISH) FilterQuality.None else FilterQuality.Medium,
                modifier = Modifier.fillMaxSize().padding(12.dp),
            )
        }
        if (session.working) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, modifier = Modifier.align(Alignment.TopStart).padding(12.dp)) {
                CircularProgressIndicator(Modifier.padding(10.dp).size(32.dp))
            }
        }
        if (image != null) {
            FilledTonalButton(
                onClick = { fullScreen = true },
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).heightIn(min = 56.dp),
            ) {
                Icon(Icons.Filled.Fullscreen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Full screen")
            }
        }
    }
    if (fullScreen && image != null) {
        val title = when (session.step) {
            ScanStep.CROP -> "Photo"
            ScanStep.GRID -> "Squares"
            ScanStep.COLOUR -> "Colours"
            ScanStep.FINISH -> session.title
        }
        FullScreenPreview(image, title, { fullScreen = false }, pixelated = session.step == ScanStep.FINISH)
    }
}

/**
 * The photo with four big round handles on the corners of the chart. Dragging one shows
 * a magnified view of the spot under the finger so the corner can be placed exactly.
 */
@Composable
private fun CornerEditor(image: ImageBitmap, quad: Quad, onQuad: (Quad) -> Unit, modifier: Modifier) {
    val currentQuad by rememberUpdatedState(quad)
    val currentOnQuad by rememberUpdatedState(onQuad)
    var active by remember { mutableIntStateOf(-1) }
    val accent = MaterialTheme.colorScheme.primary
    Canvas(
        modifier
            .padding(12.dp)
            .pointerInput(image) {
                fun frame(): Pair<Offset, Float> {
                    val scale = minOf(size.width.toFloat() / image.width, size.height.toFloat() / image.height)
                    return Offset((size.width - image.width * scale) / 2f, (size.height - image.height * scale) / 2f) to scale
                }
                detectDragGestures(
                    onDragStart = { pos ->
                        val (o, s) = frame()
                        val corners = currentQuad.corners.map { Offset(o.x + it.x * image.width * s, o.y + it.y * image.height * s) }
                        val nearest = corners.indices.minBy { (corners[it] - pos).getDistance() }
                        active = if ((corners[nearest] - pos).getDistance() < 80.dp.toPx()) nearest else -1
                    },
                    onDragEnd = { active = -1 },
                    onDragCancel = { active = -1 },
                    onDrag = { change, drag ->
                        if (active >= 0) {
                            change.consume()
                            val (_, s) = frame()
                            val p = currentQuad.corners[active]
                            val np = Pt((p.x + drag.x / (image.width * s)).coerceIn(0f, 1f), (p.y + drag.y / (image.height * s)).coerceIn(0f, 1f))
                            currentOnQuad(currentQuad.with(active, np))
                        }
                    },
                )
            },
    ) {
        val scale = minOf(size.width / image.width, size.height / image.height)
        val o = Offset((size.width - image.width * scale) / 2f, (size.height - image.height * scale) / 2f)
        drawImage(
            image,
            dstOffset = IntOffset(o.x.roundToInt(), o.y.roundToInt()),
            dstSize = IntSize((image.width * scale).roundToInt(), (image.height * scale).roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
        val pts = quad.corners.map { Offset(o.x + it.x * image.width * scale, o.y + it.y * image.height * scale) }
        val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        drawPath(path, Color.White, style = Stroke(width = 6.dp.toPx()))
        drawPath(path, accent, style = Stroke(width = 3.dp.toPx()))
        pts.forEachIndexed { i, p ->
            drawCircle(Color.White, radius = 24.dp.toPx(), center = p)
            drawCircle(accent.copy(alpha = if (i == active) 0.9f else 0.6f), radius = 20.dp.toPx(), center = p)
            drawCircle(Color.White, radius = 3.dp.toPx(), center = p)
        }
        // Magnifier in the corner away from the finger.
        if (active >= 0) {
            val p = quad.corners[active]
            val zoomSide = 160.dp.toPx()
            val srcSide = (zoomSide / scale / 4f).coerceAtLeast(16f)
            val sx = (p.x * image.width - srcSide / 2).roundToInt().coerceIn(0, (image.width - srcSide).toInt().coerceAtLeast(0))
            val sy = (p.y * image.height - srcSide / 2).roundToInt().coerceIn(0, (image.height - srcSide).toInt().coerceAtLeast(0))
            val onLeft = p.x > 0.5f
            val dst = Offset(if (onLeft) 8.dp.toPx() else size.width - zoomSide - 8.dp.toPx(), 8.dp.toPx())
            drawRect(Color.White, topLeft = dst - Offset(4f, 4f), size = Size(zoomSide + 8f, zoomSide + 8f))
            drawImage(
                image,
                srcOffset = IntOffset(sx, sy),
                srcSize = IntSize(srcSide.toInt().coerceAtMost(image.width), srcSide.toInt().coerceAtMost(image.height)),
                dstOffset = IntOffset(dst.x.roundToInt(), dst.y.roundToInt()),
                dstSize = IntSize(zoomSide.roundToInt(), zoomSide.roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
            val k = zoomSide / srcSide
            val cross = dst + Offset((p.x * image.width - sx) * k, (p.y * image.height - sy) * k)
            drawCircle(accent, radius = 10.dp.toPx(), center = cross, style = Stroke(3.dp.toPx()))
        }
    }
}

// ---- Controls ------------------------------------------------------------------

@Composable
private fun Controls(vm: AppViewModel, session: ScanSession, actions: ScanActions, modifier: Modifier) {
    Column(modifier) {
        TabRow(selectedTabIndex = session.step.ordinal) {
            ScanStep.entries.forEach { s ->
                Tab(
                    selected = session.step == s,
                    onClick = { session.step = s },
                    text = { Text(s.label, style = MaterialTheme.typography.titleSmall, maxLines = 1) },
                    modifier = Modifier.heightIn(min = 64.dp),
                )
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (session.step) {
                ScanStep.CROP -> CropControls(vm, session, actions)
                ScanStep.GRID -> GridControls(session)
                ScanStep.COLOUR -> ColourControls(session)
                ScanStep.FINISH -> FinishControls(session)
            }
        }
        HorizontalDivider()
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (session.step != ScanStep.FINISH) {
                val next = ScanStep.entries[session.step.ordinal + 1]
                LabelButton("Next: ${next.label.drop(2)}", null, { session.step = next }, Modifier.weight(1f))
            } else {
                LabelButton("Make the pattern", null, vm::createFromScan, Modifier.weight(1f), enabled = session.result != null && !session.working)
            }
        }
    }
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge)

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
private fun CropControls(vm: AppViewModel, session: ScanSession, actions: ScanActions) {
    Hint("Drag the four green circles onto the outside corners of the chart's grid, so only the chart is inside.")
    LabelButton("Find the chart for me", Icons.Filled.AutoFixHigh, { session.findChartAgain(session.selected) }, Modifier.fillMaxWidth(), outlined = true)
    if (session.isPdf) {
        Heading("Page with the chart")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(session.pdfThumbs) { i, thumb ->
                val selected = i == session.pdfPage
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        thumb,
                        contentDescription = "Page ${i + 1}",
                        modifier = Modifier
                            .height(130.dp)
                            .aspectRatio(thumb.width.toFloat() / thumb.height)
                            .clip(RoundedCornerShape(10.dp))
                            .border(if (selected) 4.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                            .clickable { vm.scanPickPage(i) },
                    )
                    Text("Page ${i + 1}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        LabelButton("Open a different PDF", Icons.Filled.PictureAsPdf, actions.pickPdf, Modifier.fillMaxWidth(), outlined = true)
    } else {
        Heading(if (session.shots.size == 1) "Your photo" else "Your photos (combined for a clearer scan)")
        session.shots.forEachIndexed { i, _ ->
            val selected = i == session.selected
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selected,
                    onClick = { session.selected = i },
                    label = { Text(if (selected) "Photo ${i + 1} (showing)" else "Photo ${i + 1}", style = MaterialTheme.typography.titleSmall) },
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                )
                OutlinedButton(onClick = { session.removeShot(i) }, modifier = Modifier.heightIn(min = 56.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Remove")
                }
            }
        }
        if (session.shots.size < ScanSession.MAX_SHOTS) {
            Hint("Glare or a shadow on one photo? Take another from a slightly different angle. Needlework combines them.")
            LabelButton("Take another photo", Icons.Filled.PhotoCamera, actions.takePhoto, Modifier.fillMaxWidth(), outlined = true)
            LabelButton("Add a picture", Icons.Filled.PhotoLibrary, actions.pickPictures, Modifier.fillMaxWidth(), outlined = true)
        }
    }
}

@Composable
private fun GridControls(session: ScanSession) {
    val s = session.settings
    Hint("The green grid should sit right on the chart's own lines. Change the number of squares until it does.")
    Stepper("Squares across", s.across) { session.setCounts(it, s.down) }
    Stepper("Squares down", s.down) { session.setCounts(s.across, it) }
    LabelButton("Count the squares for me", Icons.Filled.AutoFixHigh, session::countForMe, Modifier.fillMaxWidth(), outlined = true)
    HorizontalDivider()
    LabeledSlider(
        "Ignore the edges of each square",
        "More ignores more of the grid lines and symbols when reading each square's colour.",
        s.cellInset, 0f..0.45f,
    ) { session.update(s.copy(cellInset = it)) }
}

@Composable
private fun Stepper(label: String, value: Int, onChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Heading(label)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StepButton("−10") { onChange(value - 10) }
            StepButton("−1") { onChange(value - 1) }
            Text(
                if (value > 0) "$value" else "…",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            StepButton("+1") { onChange(value + 1) }
            StepButton("+10") { onChange(value + 10) }
        }
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 56.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
    ) { Text(text, style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun LabeledSlider(label: String, help: String?, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Heading(label)
        if (help != null) Text(help, style = MaterialTheme.typography.bodyMedium)
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.heightIn(min = 48.dp))
    }
}

@Composable
private fun ColourControls(session: ScanSession) {
    val c = session.colour
    Hint("Make the colours look like the paper pattern. Cameras often make paper look yellow or blue.")
    LabeledSlider("Clean up the paper", "Makes the paper white and takes away most of the tint.", c.cleanPaper, 0f..1f) { session.updateColour(c.copy(cleanPaper = it)) }
    LabeledSlider("Brightness", null, c.brightness, -1f..1f) { session.updateColour(c.copy(brightness = it)) }
    LabeledSlider("Colour strength (saturation)", null, c.saturation, -1f..1f) { session.updateColour(c.copy(saturation = it)) }
    LabeledSlider("Shift all colours (hue)", null, c.hue, -180f..180f) { session.updateColour(c.copy(hue = it)) }
    HorizontalDivider()
    Heading("Take out a tint")
    Text("Drag the dot towards the colour the photo has too much of. The middle means no change.", style = MaterialTheme.typography.bodyMedium)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        ColourWheel(c.castHue, c.castAmount, { h, a -> session.updateColour(c.copy(castHue = h, castAmount = a)) }, Modifier.size(220.dp))
    }
    LabelButton("Undo all colour changes", Icons.Filled.Restore, { session.updateColour(ColourSettings()) }, Modifier.fillMaxWidth(), outlined = true)
}

/** A colour wheel with one dot: its direction is the tint to take out, its distance from the middle how much. */
@Composable
private fun ColourWheel(hue: Float, amount: Float, onChange: (Float, Float) -> Unit, modifier: Modifier) {
    val currentOnChange by rememberUpdatedState(onChange)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .size(220.dp)
                .pointerInput(Unit) {
                    fun set(pos: Offset) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val d = pos - c
                        val r = size.width / 2f
                        var deg = Math.toDegrees(atan2(d.y, d.x).toDouble()).toFloat()
                        if (deg < 0) deg += 360f
                        val a = (hypot(d.x, d.y) / r).coerceIn(0f, 1f)
                        currentOnChange(deg, if (a < 0.08f) 0f else a)
                    }
                    detectDragGestures(onDragStart = { set(it) }) { change, _ -> change.consume(); set(change.position) }
                },
        ) {
            val r = size.minDimension / 2f
            val hues = (0..6).map { i -> ColourFix.hueToRgb(i * 60f).let { Color(it[0], it[1], it[2]) } }
            drawCircle(Brush.sweepGradient(hues, center), radius = r)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, r), radius = r)
            drawCircle(Color.Black.copy(alpha = 0.3f), radius = r, style = Stroke(2.dp.toPx()))
            val rad = Math.toRadians(hue.toDouble())
            val dot = center + Offset((cos(rad) * r * amount).toFloat(), (sin(rad) * r * amount).toFloat())
            drawCircle(Color.White, radius = 16.dp.toPx(), center = dot)
            drawCircle(Color.Black, radius = 16.dp.toPx(), center = dot, style = Stroke(3.dp.toPx()))
        }
    }
}

@Composable
private fun FinishControls(session: ScanSession) {
    val s = session.settings
    val result = session.result
    OutlinedTextField(
        value = session.title,
        onValueChange = { session.title = it },
        label = { Text("Name of the pattern") },
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth(),
    )
    Heading("What does the chart look like?")
    val guessed = result?.style
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ChartStyle.entries.forEach { style ->
            FilterChip(
                selected = (s.style ?: guessed) == style,
                onClick = { session.update(s.copy(style = style)) },
                label = { Text(style.label + if (s.style == null && guessed == style) " (worked out)" else "", style = MaterialTheme.typography.titleSmall) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            )
        }
    }
    LabeledSlider(
        if ((s.style ?: guessed) == ChartStyle.SYMBOLS) "Treat similar symbols as the same" else "Merge similar colours",
        "Move right if one colour came out as several, left if two colours became one.",
        s.merge, 0f..1f,
    ) { session.update(s.copy(merge = it)) }

    if (session.isPdf) {
        HorizontalDivider()
        Heading("Colour key from the PDF")
        when {
            !session.keySearched -> Text("Reading the PDF…", style = MaterialTheme.typography.bodyLarge)
            session.key.isEmpty() -> Text("No list of thread numbers was found in the PDF's text. Colours are matched to the nearest DMC thread.", style = MaterialTheme.typography.bodyLarge)
            else -> {
                Text("Found ${session.key.size} threads: " + session.key.joinToString(", ") { it.label }, style = MaterialTheme.typography.bodyLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Only use these threads", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(checked = s.keyOnly, onCheckedChange = { session.update(s.copy(keyOnly = it)) })
                }
            }
        }
    }

    if (result != null) {
        HorizontalDivider()
        val p = result.pattern
        Heading("${p.width} × ${p.height} squares · ${p.palette.size} colours")
        if (result.style == ChartStyle.SYMBOLS) {
            Text("Each colour stands for one symbol on the chart. Check them against the pattern's key.", style = MaterialTheme.typography.bodyMedium)
        }
        val counts = p.stitchCounts()
        p.palette.forEachIndexed { i, e ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = MaterialTheme.shapes.large) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF000000 or e.thread.rgb.toLong()))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(e.thread.label, style = MaterialTheme.typography.titleMedium)
                        Text(e.thread.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("${counts[i]}", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
