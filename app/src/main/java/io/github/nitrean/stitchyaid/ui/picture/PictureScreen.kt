package io.github.nitrean.stitchyaid.ui.picture

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.image.CropShape
import io.github.nitrean.stitchyaid.core.image.NormRect
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.BigButton
import io.github.nitrean.stitchyaid.ui.common.FullScreenPreview
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.PageTabs
import io.github.nitrean.stitchyaid.ui.common.PictureAndPanel
import io.github.nitrean.stitchyaid.ui.common.SmallStep
import io.github.nitrean.stitchyaid.ui.common.TopBarButton
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import kotlin.math.roundToInt

/**
 * Turn a photo or drawing into a pattern. The pattern is there straight away with settings that suit
 * most photos; the four tabs change it, and "Make the pattern" is always in view.
 */
@Composable
fun PictureScreen(vm: AppViewModel, session: PictureSession) {
    // Back closes the brushes first.
    val back = { if (session.painting) session.stopPainting() else vm.pictures.leave() }
    BackHandler(onBack = back)

    AppScaffold(
        title = if (session.painting) "Brushes" else "My photo",
        onBack = back,
        actions = { if (session.canUndo) TopBarButton("Undo", Icons.AutoMirrored.Filled.Undo, session::undo) },
    ) {
        if (session.pictureSize.first == 0) {
            SourcePicker(vm)
            return@AppScaffold
        }
        PictureAndPanel(
            picture = { Preview(session, it.padding(8.dp)) },
            panel = { Controls(vm, session, it) },
            panelLeft = vm.settings.panelLeft,
            panelShare = 0.55f,
        )
    }
}

@Composable
private fun SourcePicker(vm: AppViewModel) {
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.pictures.pick(uri) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> vm.pictures.photoTaken(ok) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding).widthIn(max = Sizes.ReadingWidth),
        verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
    ) {
        Text("Which picture would you like to stitch?", style = MaterialTheme.typography.titleLarge)
        BigButton("Choose a picture", Icons.Filled.PhotoLibrary, { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            subtitle = "A photo, drawing or painting on this device")
        BigButton("Take a photo", Icons.Filled.PhotoCamera, {
            try { camera.launch(vm.pictures.newCameraUri()) } catch (e: ActivityNotFoundException) { vm.pictures.noCamera() }
        }, subtitle = "With the camera")
        Text("Clear pictures with one subject work best: a pet, a flower, a house.", style = MaterialTheme.typography.bodyLarge)
    }
}

// ---- The picture ---------------------------------------------------------------

@Composable
private fun Preview(session: PictureSession, modifier: Modifier) {
    var fullScreen by remember { mutableStateOf(false) }
    val s = session.settings
    val cropping = session.step == PictureStep.CROP
    val image = when {
        cropping -> session.wholeBitmap
        session.showPhoto -> session.filteredBitmap
        else -> session.patternBitmap
    } ?: session.wholeBitmap
    val stitched = !cropping && !session.showPhoto
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            if (image != null) when {
                cropping -> BoxEditor(image, s.crop ?: WHOLE, s.shape == CropShape.OVAL, { r -> session.update { it.copy(crop = r.takeIf { b -> b != WHOLE }, subject = null) } }, Modifier.fillMaxSize())
                session.placingSubject -> BoxEditor(image, s.subjectOrMiddle, false, { r -> session.update { it.copy(subject = r) } }, Modifier.fillMaxSize())
                session.painting -> BrushPainter(session, image, Modifier.fillMaxSize().padding(12.dp))
                else -> Image(
                    image,
                    contentDescription = if (stitched) "The pattern" else "The picture",
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier.fillMaxSize().padding(12.dp).pointerInput(session.step, stitched) {
                        if (!stitched || session.step != PictureStep.COLOURS) return@pointerInput
                        detectTapGestures { pos ->
                            val shown = session.patternBitmap ?: return@detectTapGestures
                            val k = minOf(size.width.toFloat() / shown.width, size.height.toFloat() / shown.height)
                            val x = (pos.x - (size.width - shown.width * k) / 2) / (shown.width * k)
                            val y = (pos.y - (size.height - shown.height * k) / 2) / (shown.height * k)
                            session.pickAt(x, y)
                        }
                    },
                )
            }
            if (session.working) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, modifier = Modifier.align(Alignment.TopStart).padding(12.dp)) {
                    CircularProgressIndicator(Modifier.padding(10.dp).size(32.dp))
                }
            }
        }
        if (!cropping) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (session.placingSubject) LabelButton("The box is right", Icons.Filled.Check, { session.placeSubject(false) }, Modifier.weight(1f))
            else {
                LabelButton(if (session.showPhoto) "Pattern" else "Photo", if (session.showPhoto) Icons.Filled.GridOn else Icons.Filled.Image,
                    { session.showPhoto(!session.showPhoto) }, Modifier.weight(1f), outlined = true)
                if (session.painting) {
                    SmallStep("−", "Zoom out", session.brushView.zoom > 1f) { session.brushView.step(1 / 1.5f) }
                    SmallStep("+", "Zoom in") { session.brushView.step(1.5f) }
                } else LabelButton("Bigger", Icons.Filled.Fullscreen, { fullScreen = true }, Modifier.weight(1f), outlined = true)
            }
        }
    }
    if (fullScreen && image != null) FullScreenPreview(image, if (stitched) "Pattern" else "Photo", { fullScreen = false }, pixelated = false)
}

private val WHOLE = NormRect(0f, 0f, 1f, 1f)

/** The picture with a box on it: drag a round handle to change its size, or its middle to move it. */
@Composable
private fun BoxEditor(image: ImageBitmap, box: NormRect, oval: Boolean, onBox: (NormRect) -> Unit, modifier: Modifier) {
    val currentBox by rememberUpdatedState(box)
    val currentOnBox by rememberUpdatedState(onBox)
    var active by remember { mutableIntStateOf(NOTHING) }
    val accent = MaterialTheme.colorScheme.primary
    // Room round the picture, so a handle on its corner is whole and easy to take hold of.
    Canvas(
        modifier.padding(28.dp).pointerInput(image) {
            fun frame(): Rect {
                val k = minOf(size.width.toFloat() / image.width, size.height.toFloat() / image.height)
                return Rect(Offset((size.width - image.width * k) / 2f, (size.height - image.height * k) / 2f), Size(image.width * k, image.height * k))
            }
            detectDragGestures(
                onDragStart = { pos ->
                    val f = frame()
                    val corners = currentBox.corners().map { Offset(f.left + it.first * f.width, f.top + it.second * f.height) }
                    val nearest = corners.indices.minBy { (corners[it] - pos).getDistance() }
                    active = when {
                        (corners[nearest] - pos).getDistance() < 48.dp.toPx() -> nearest
                        currentBox.contains((pos.x - f.left) / f.width, (pos.y - f.top) / f.height) -> MIDDLE
                        else -> NOTHING
                    }
                },
                onDragEnd = { active = NOTHING },
                onDragCancel = { active = NOTHING },
                onDrag = { change, drag ->
                    if (active != NOTHING) {
                        change.consume()
                        val f = frame()
                        currentOnBox(currentBox.dragged(active, drag.x / f.width, drag.y / f.height))
                    }
                },
            )
        },
    ) {
        val k = minOf(size.width / image.width, size.height / image.height)
        val o = Offset((size.width - image.width * k) / 2f, (size.height - image.height * k) / 2f)
        val whole = Rect(o, Size(image.width * k, image.height * k))
        drawImage(image, dstOffset = IntOffset(o.x.roundToInt(), o.y.roundToInt()), dstSize = IntSize(whole.width.roundToInt(), whole.height.roundToInt()), filterQuality = FilterQuality.Medium)
        val r = Rect(o.x + box.left * whole.width, o.y + box.top * whole.height, o.x + box.right * whole.width, o.y + box.bottom * whole.height)
        val keep = Path().apply { if (oval) addOval(r) else addRect(r) }
        clipPath(keep, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.55f), whole.topLeft, whole.size) }
        drawPath(keep, Color.White, style = Stroke(6.dp.toPx()))
        drawPath(keep, accent, style = Stroke(3.dp.toPx()))
        box.corners().forEachIndexed { i, (x, y) ->
            val c = Offset(o.x + x * whole.width, o.y + y * whole.height)
            drawCircle(Color.White, 22.dp.toPx(), c)
            drawCircle(accent, (if (i == active) 21.dp else 18.dp).toPx(), c)
        }
    }
}

private const val NOTHING = -1
private const val MIDDLE = 4
private const val SMALLEST = 0.08f

private fun NormRect.corners() = listOf(left to top, right to top, left to bottom, right to bottom)

private fun NormRect.dragged(what: Int, dx: Float, dy: Float): NormRect {
    if (what == MIDDLE) {
        val x = dx.coerceIn(-left, 1f - right); val y = dy.coerceIn(-top, 1f - bottom)
        return NormRect(left + x, top + y, right + x, bottom + y)
    }
    val onLeft = what % 2 == 0; val onTop = what < 2
    return NormRect(
        if (onLeft) (left + dx).coerceIn(0f, right - SMALLEST) else left,
        if (onTop) (top + dy).coerceIn(0f, bottom - SMALLEST) else top,
        if (onLeft) right else (right + dx).coerceIn(left + SMALLEST, 1f),
        if (onTop) bottom else (bottom + dy).coerceIn(top + SMALLEST, 1f),
    )
}

// ---- The controls --------------------------------------------------------------

@Composable
private fun Controls(vm: AppViewModel, session: PictureSession, modifier: Modifier) {
    if (session.painting) {
        Column(modifier) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { BrushControls(session) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LabelButton("Done", Icons.Filled.Check, session::stopPainting, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp))
        }
        return
    }
    Column(modifier) {
        PageTabs(PictureStep.entries.map { it.label }, session.step.ordinal, { session.go(PictureStep.entries[it]) }, Modifier.padding(8.dp))
        // Each tab starts at its top.
        val scroll = remember(session.step) { ScrollState(0) }
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (session.step) {
                PictureStep.CROP -> CropControls(session)
                PictureStep.LIGHT -> LightControls(session)
                PictureStep.COLOURS -> ColourControls(vm, session)
                PictureStep.STITCHES -> StitchControls(session)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        LabelButton(
            "Make the pattern", Icons.Filled.Check, vm.pictures::create, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            enabled = !session.working && session.pattern?.palette?.isNotEmpty() == true,
        )
    }
}
