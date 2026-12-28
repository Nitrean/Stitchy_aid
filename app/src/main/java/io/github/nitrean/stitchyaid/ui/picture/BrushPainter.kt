package io.github.nitrean.stitchyaid.ui.picture

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.image.BrushKind
import io.github.nitrean.stitchyaid.core.image.ImageFilters
import io.github.nitrean.stitchyaid.core.image.NormRect
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.LabelSlider
import io.github.nitrean.stitchyaid.ui.common.PickRow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** What a finger on the picture does while painting. Two fingers always zoom. */
enum class BrushTool(val label: String) { PAINT("Paint"), RUB_OUT("Rub out"), MOVE("Move") }

/** How far the picture is zoomed in while painting. */
@Stable
class BrushView {
    var zoom by mutableFloatStateOf(1f)
        private set
    var shift by mutableStateOf(Offset.Zero)
        private set

    /** Zooms by [by] round [at], seen from the middle of the view of [size], then moves by [pan]. */
    fun change(by: Float, at: Offset, pan: Offset, size: Size) {
        val next = (zoom * by).coerceIn(1f, 8f)
        val moved = at - (at - shift) * (next / zoom) + pan
        val x = size.width * (next - 1) / 2; val y = size.height * (next - 1) / 2
        zoom = next
        shift = Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
    }

    fun step(by: Float) = change(by, Offset.Zero, Offset.Zero, lastSize)

    internal var lastSize = Size.Zero

    /** Where the picture is drawn. */
    internal fun frame(size: Size, image: ImageBitmap): Rect {
        val k = minOf(size.width / image.width, size.height / image.height) * zoom
        val s = Size(image.width * k, image.height * k)
        return Rect(Offset((size.width - s.width) / 2 + shift.x, (size.height - s.height) / 2 + shift.y), s)
    }
}

/** The picture to paint on: one finger paints, two fingers zoom and move. */
@Composable
internal fun BrushPainter(session: PictureSession, image: ImageBitmap, modifier: Modifier) {
    val view = session.brushView
    val shown by rememberUpdatedState(image)
    val accent = MaterialTheme.colorScheme.primary
    /** The stroke under the finger, or the last one until its result is there. */
    var path by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var painting by remember { mutableStateOf(false) }
    LaunchedEffect(session.working, painting) { if (!session.working && !painting) path = emptyList() }
    // The ring shows for a moment how big the brush is.
    var ring by remember { mutableStateOf(false) }
    LaunchedEffect(session.brushSize) { ring = true; delay(1200); ring = false }

    Box(
        modifier.semantics { contentDescription = "The picture. Stroke over it with one finger to use the brush." }.pointerInput(session) {
            awaitEachGesture {
                val area = Size(size.width.toFloat(), size.height.toFloat())
                val middle = Offset(area.width / 2, area.height / 2)
                view.lastSize = area
                fun spot(pos: Offset): Pair<Float, Float> {
                    val f = view.frame(area, shown); val c = session.shownPart
                    return c.left + (pos.x - f.left) / f.width * c.width to c.top + (pos.y - f.top) / f.height * c.height
                }
                val down = awaitFirstDown()
                down.consume()
                val paints = session.brushTool != BrushTool.MOVE
                var zooming = false
                val brushed = ArrayList<Pair<Float, Float>>()
                if (paints) { brushed += spot(down.position); path = brushed.toList(); painting = true }
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.filter { it.pressed }
                        if (fingers.isEmpty()) break
                        // A second finger means zooming, not painting.
                        if (fingers.size > 1 && !zooming) { zooming = true; brushed.clear(); path = emptyList() }
                        if (zooming || !paints) {
                            if (fingers.size > 1) view.change(event.calculateZoom(), event.calculateCentroid() - middle, event.calculatePan(), area)
                            else view.change(1f, Offset.Zero, event.calculatePan(), area)
                        } else {
                            brushed += spot(fingers[0].position)
                            path = brushed.toList()
                        }
                        event.changes.forEach { it.consume() }
                    }
                    if (brushed.isNotEmpty()) session.stroke(brushed)
                } finally {
                    painting = false
                }
            }
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val f = view.frame(size, image)
            drawImage(image, dstOffset = IntOffset(f.left.roundToInt(), f.top.roundToInt()), dstSize = IntSize(f.width.roundToInt(), f.height.roundToInt()), filterQuality = FilterQuality.Medium)
        }
        // The strokes on a layer of their own, so where they cross isn't darker, and rubbing out can take away.
        Canvas(Modifier.fillMaxSize().graphicsLayer(alpha = 0.5f, compositingStrategy = CompositingStrategy.Offscreen)) {
            val f = view.frame(size, image)
            val part = session.shownPart
            val long = session.wholeSize.let { (w, h) -> maxOf(w, h) / (part.width * w) } * f.width
            if (session.brushTool == BrushTool.RUB_OUT) {
                for (s in session.settings.strokes) drawStroke(s.points.chunked(2) { it[0] to it[1] }, s.size * long, f, part, if (s.kind == null) null else accent)
                drawStroke(path, session.radius * long, f, part, null)
            } else drawStroke(path, session.radius * long, f, part, accent)
        }
        val where = path.lastOrNull().takeIf { painting }
        if (where != null || ring) Canvas(Modifier.fillMaxSize()) {
            val f = view.frame(size, image)
            val part = session.shownPart
            val r = session.wholeSize.let { (w, h) -> maxOf(w, h) / (part.width * w) } * f.width * session.radius
            val at = where?.let { on(it, f, part) } ?: center
            drawCircle(Color.White, r, at, style = Stroke(5.dp.toPx()))
            drawCircle(accent, r, at, style = Stroke(2.5.dp.toPx()))
        }
    }
}

private fun on(p: Pair<Float, Float>, frame: Rect, part: NormRect) =
    Offset(frame.left + (p.first - part.left) / part.width * frame.width, frame.top + (p.second - part.top) / part.height * frame.height)

/** [colour] null takes away what was drawn before. */
private fun DrawScope.drawStroke(points: List<Pair<Float, Float>>, radius: Float, frame: Rect, part: NormRect, colour: Color?) {
    if (points.isEmpty()) return
    val mode = if (colour == null) BlendMode.Clear else BlendMode.SrcOver
    val at = points.map { on(it, frame, part) }
    if (at.all { it == at[0] }) { drawCircle(colour ?: Color.Black, radius, at[0], blendMode = mode); return }
    val line = Path().apply { moveTo(at[0].x, at[0].y); for (p in at.drop(1)) lineTo(p.x, p.y) }
    drawPath(line, colour ?: Color.Black, style = Stroke(radius * 2, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = mode)
}

/** What a brush does, in a few words. */
private val BrushKind.help: String
    get() = when (this) {
        BrushKind.MERGE -> "Colours that look alike become one. Right: joins more."
        BrushKind.CONTRAST -> "Left: softer. Right: light and dark stand out more."
        BrushKind.BRIGHTNESS -> "Left: darker. Right: lighter."
        BrushKind.SATURATION -> "Left: greyer. Right: stronger colours."
        BrushKind.HUE -> "Turns the colours into others."
        BrushKind.WARMTH -> "Left: cooler and bluer. Right: warmer and golden."
        BrushKind.BLUR -> "Makes it softer. Good for a busy background."
        BrushKind.SHARPEN -> "Makes small details clearer, such as eyes."
    }

/** The panel while painting: what the finger does, which brush, and how strong and big it is. */
@Composable
internal fun BrushControls(session: PictureSession) {
    PickRow(BrushTool.entries, session.brushTool, { it.label }, { session.brushTool = it })
    when (session.brushTool) {
        BrushTool.PAINT -> {
            // Once a stroke has been made it is clear how it works, and a phone needs the room.
            if (session.settings.strokes.isEmpty()) Text("Pick a brush, then stroke over the picture with your finger.", style = MaterialTheme.typography.bodyLarge)
            PickRow(BrushKind.entries, session.brush, { it.label }, session::pickBrush)
            val kind = session.brush
            val amount = session.brushAmount
            LabelSlider(
                if (kind.both) "How much" else "How strong", amount, (if (kind.both) -1f else 0.1f)..1f, session::changeBrushAmount, help = kind.help, step = if (kind.both) 0.1f else 0.05f,
                valueText = when { kind == BrushKind.HUE -> degrees(amount * 180); kind.both -> signed(amount); else -> percent(amount) },
            )
            if (kind == BrushKind.HUE) HueStrip { ImageFilters.colourShift(it, 0f, 0f, amount * 180) }
        }
        BrushTool.RUB_OUT -> Text("The coloured places were painted. Stroke over them to put the picture back as it was.", style = MaterialTheme.typography.bodyLarge)
        BrushTool.MOVE -> Text("Drag the picture to another place. Zoom with + and −, or with two fingers.", style = MaterialTheme.typography.bodyLarge)
    }
    if (session.brushTool != BrushTool.MOVE) LabelSlider("Size of the brush", session.brushSize, 0.01f..0.2f, { session.brushSize = it }, step = 0.01f, valueText = "${(session.brushSize * 100).roundToInt()}")
    if (session.settings.strokes.any { it.kind != null }) {
        LabelButton("Rub out everything", Icons.Filled.Restore, { session.update { it.copy(strokes = emptyList()) } }, outlined = true)
    }
}
