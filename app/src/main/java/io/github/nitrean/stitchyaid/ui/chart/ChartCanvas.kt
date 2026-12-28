package io.github.nitrean.stitchyaid.ui.chart

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.KnotKind
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.SymbolMask
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy
import io.github.nitrean.stitchyaid.core.plan.StitchPlanner
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.progress.StitchFilter
import io.github.nitrean.stitchyaid.core.progress.StitchHits
import io.github.nitrean.stitchyaid.core.progress.StitchKind
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** How the chart is drawn to be easier to see (Settings, Easier to see). The same in the Stitcher and in Fix or recolour. */
data class ChartLook(
    /** Not-yet-stitched squares white with black symbols, like the printed chart. */
    val paper: Boolean = false,
    /** Symbols fill their square. */
    val bigSymbols: Boolean = false,
    /** Dark, thicker lines between all squares. */
    val strongGrid: Boolean = false,
    /** The plainest background behind each symbol, for the strongest contrast. */
    val contrast: Boolean = false,
    /** How big a square gets when a tap or "Show me" zooms in, in dp. */
    val squareDp: Float = 40f,
    /** Row and column numbers grow with the words. */
    val text: Float = 1f,
)

val LocalChartLook = staticCompositionLocalOf { ChartLook() }

/** Width of the bands with row and column numbers, before the words are made bigger. */
private const val RULER_DP = 26f

/** Pre-computed colours for drawing one pattern quickly. */
private class ChartPalette(pattern: Pattern, private val look: ChartLook, val dark: Boolean = false, lineArgb: Int = 0) {
    private val paper = look.paper || (look.contrast && !dark)
    /** In the dark the chart is dark too: dark fabric, deep thread shades, light grid lines. */
    private val night = dark && !paper
    private fun todoOf(rgb: Int): Int = if (night) shade(rgb, if (look.contrast) 0.85f else 0.55f) else ColorMath.tint(rgb, 0.55f)
    val dim = if (night) Color(0xFF2C2C2C) else DIM
    val dimArgb = if (night) 0xFF2C2C2C.toInt() else Overview.DIM_ARGB
    /** The thick lines every 10, in the colour picked in Settings (or the usual dark grey, light in the dark). */
    val gridThick = when {
        lineArgb != 0 -> Color(0xFF000000.toInt() or lineArgb)
        night -> Color(0xFFE0E0E0)
        else -> GRID_THICK
    }
    val gridThin = if (look.strongGrid) (if (night) Color(0xFFB8B8B8) else Color(0xFF4A4A4A)) else if (night) Color(0x66FFFFFF) else GRID_THIN
    val veil = if (night) Color(0xAA101410) else AREA_VEIL
    val rulerBg = if (night) Color(0xEE1E1E1E) else RULER_BG
    val rulerText = if (night) android.graphics.Color.WHITE else android.graphics.Color.BLACK
    /** Finished stitches: the real thread colour, so the chart looks like the stitched fabric. */
    val done = pattern.palette.map { Color(0xFF000000.toInt() or it.thread.rgb) }
    /** Not yet stitched: white like a printed chart, or a pale version of the thread so the symbol stands out. */
    val todoArgb = pattern.palette.map { if (paper) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() or todoOf(it.thread.rgb) }
    val todo = todoArgb.map { Color(it) }
    /** Not-yet-stitched squares of the colour picked on its own: they must stand out from everything else. */
    /** Part stitches still to do: always a pale thread colour, as they have no symbol of their own. */
    val partTodo = pattern.palette.map { Color(0xFF000000.toInt() or if (night) shade(it.thread.rgb, 0.45f) else ColorMath.tint(it.thread.rgb, 0.45f)) }
    val picked = if (paper) pattern.palette.map { PICKED } else todo
    val doneArgb = pattern.palette.map { 0xFF000000.toInt() or it.thread.rgb }
    /** Symbol colour that reads best on the not-yet-stitched background. */
    val symbolColor = pattern.palette.map {
        if (paper || ColorMath.luminance(todoOf(it.thread.rgb)) > 0.35) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    /** The designer's own symbols, copied from the chart, as pictures drawn in [symbolColor]; null where there is none. */
    val masks: List<Bitmap?> = pattern.palette.map { e ->
        SymbolMask.decode(e.symbolMask)?.let { bytes ->
            val n = SymbolMask.SIZE
            val px = IntArray(n * n) { (bytes[it].toInt() and 0xFF) shl 24 }
            Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).extractAlpha()
        }
    }
    private val fabricRgb = if (night && ColorMath.luminance(pattern.fabricColor) > 0.5) 0x1E1E1E else pattern.fabricColor
    val fabric = Color(0xFF000000.toInt() or fabricRgb)
    val fabricArgb = 0xFF000000.toInt() or fabricRgb
}

/** A 1-pixel-per-stitch picture of the whole chart, used when zoomed far out. */
private class Overview(val pattern: Pattern) {
    var bitmap: Bitmap? = null
    var image: ImageBitmap? = null
    var version = -1
    var highlight = -2
    var hideFull = false

    fun update(tracker: ProgressTracker, palette: ChartPalette, version: Int, highlight: Int, hideFull: Boolean = false): ImageBitmap {
        if (image != null && this.version == version && this.highlight == highlight && this.hideFull == hideFull) return image!!
        val px = IntArray(pattern.width * pattern.height)
        for (i in px.indices) {
            val c = pattern.cells[i]
            px[i] = when {
                c < 0 || hideFull -> palette.fabricArgb
                highlight >= 0 && c != highlight -> palette.dimArgb
                tracker.isDone(i) -> palette.doneArgb[c]
                else -> palette.todoArgb[c]
            }
        }
        val bmp = bitmap ?: Bitmap.createBitmap(pattern.width, pattern.height, Bitmap.Config.ARGB_8888).also { bitmap = it }
        bmp.setPixels(px, 0, pattern.width, 0, 0, pattern.width, pattern.height)
        this.version = version
        this.highlight = highlight
        this.hideFull = hideFull
        return bmp.asImageBitmap().also { image = it }
    }

    companion object {
        val DIM_ARGB = 0xFFEDEDED.toInt()
    }
}

private val DIM = Color(0xFFEDEDED)

/** Mixes [rgb] towards near-black by [amount], for not-yet-stitched squares on the dark chart. */
private fun shade(rgb: Int, amount: Float): Int {
    fun m(c: Int) = (c + (24 - c) * amount).toInt().coerceIn(0, 255)
    return ColorMath.rgb(m(ColorMath.red(rgb)), m(ColorMath.green(rgb)), m(ColorMath.blue(rgb)))
}
/** Squares of the picked colour still to stitch, on the white printed-chart look. */
private val PICKED = Color(0xFFFFE07A)
private val GRID_THIN = Color(0x55000000)
private val GRID_THICK = Color(0xFF222222)
private val RECENT = Color(0xFFE65100)
private val PLAN = Color(0xFF7C3AED)
private val AREA = Color(0xFF065F46)
private val AREA_VEIL = Color(0x99F2F4F2)
private const val NEXT_DOTS = 12
private val RULER_BG = Color(0xEEFFFFFF)

/**
 * The chart itself: pinch to zoom, drag to move, twist with two fingers to turn it,
 * tap a stitch to mark it done. If stitches are too small to tap accurately, a tap
 * zooms in on that spot instead.
 *
 * Turning works by drawing the chart on a canvas that is rotated as a whole; touches
 * are turned back into chart positions before they reach the [ChartViewport].
 */
@Composable
fun ChartCanvas(
    session: ChartSession,
    viewport: ChartViewport,
    onTap: (x: Float, y: Float, reach: Float) -> Unit,
    onViewChanged: () -> Unit,
    onRotate: (Float) -> Unit,
    modifier: Modifier = Modifier,
    /** Chart helpers the stitcher can turn off in Settings. */
    showRecent: Boolean = true,
    showTens: Boolean = true,
    showRulers: Boolean = true,
    showCentre: Boolean = true,
    /** The stitch types shown; the rest are not drawn at all. */
    types: Set<StitchFilter> = StitchFilter.EVERY,
    /** A long press on a stitch, at ([x], [y]) in squares. */
    onLongPress: (x: Float, y: Float) -> Unit = { _, _ -> },
    /** The colour of the thick lines every 10 (0xRRGGBB), or 0 for the usual. */
    lineColor: Int = 0,
    /** In swipe mode one finger marks the stitches it passes over; two fingers still move the chart. */
    swipe: Boolean = false,
    onSwipe: (IntArray) -> Unit = {},
) {
    val pattern = session.project.pattern
    val look = LocalChartLook.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = remember(pattern, look, dark, lineColor) { ChartPalette(pattern, look, dark, lineColor) }
    val overview = remember(pattern, palette) { Overview(pattern) }
    val maskPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val maskRect = remember { RectF() }
    val symbolPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD } }
    val rulerPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = android.graphics.Color.BLACK; typeface = Typeface.DEFAULT_BOLD } }
    val locked = session.locked
    var outer by remember { mutableStateOf(IntSize.Zero) }
    val rotation = session.rotation
    val canvasSize = canvasSizeFor(outer, rotation)
    val density = LocalDensity.current
    // Stitches under the finger during a swipe, shown at once and marked as one step when the finger lifts.
    var swiped by remember { mutableStateOf<List<Int>>(emptyList()) }

    // Turns a touch position on screen into a position on the (rotated) chart canvas.
    // Reads the current rotation every time, because gesture handlers outlive a single composition.
    fun toLocal(p: Offset): Offset {
        val rot = session.rotation
        val cs = canvasSizeFor(outer, rot)
        val c = Offset(outer.width / 2f, outer.height / 2f)
        val r = rotate(p - c, -rot)
        return r + Offset(cs.width / 2f, cs.height / 2f)
    }

    Box(
        modifier
            .clipToBounds()
            .onSizeChanged { outer = it }
            .pointerInput(locked, swipe) {
                if (locked && !swipe) return@pointerInput
                awaitEachGesture {
                    var rotationSum = 0f
                    var rotating = false
                    var pastSlop = false
                    var zoomSum = 1f
                    var panSum = Offset.Zero
                    var swiping = false
                    var multi = false
                    var lastCell: Pair<Int, Int>? = null
                    var swipeStart = 0L
                    val path = LinkedHashSet<Int>()
                    val first = awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val cancelled = event.changes.any { it.isConsumed }
                        if (event.changes.count { it.pressed } >= 2) multi = true
                        if (!cancelled && swipe && !multi && !rotating && viewport.cellDp >= MIN_TAP_CELL_DP) {
                            // One finger in swipe mode: mark along the path instead of moving the chart.
                            val change = event.changes.firstOrNull { it.id == first.id } ?: event.changes.first()
                            if (!swiping && (change.position - first.position).getDistance() > viewConfiguration.touchSlop) {
                                swiping = true
                                swipeStart = change.uptimeMillis
                                lastCell = viewport.cellAt(toLocal(first.position))
                                lastCell?.let { path += pattern.index(it.first, it.second) }
                            }
                            if (swiping) {
                                val now = viewport.cellAt(toLocal(change.position))
                                val from = lastCell
                                if (now != null) {
                                    val cells = if (from == null) listOf(now) else StitchHits.cellsAlong(from.first, from.second, now.first, now.second)
                                    for ((x, y) in cells) if (pattern.inBounds(x, y)) path += pattern.index(x, y)
                                    lastCell = now
                                    swiped = path.toList()
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                continue
                            }
                        }
                        if (swiping) {
                            // A second finger came down mid-swipe. Just after the start, it was really a
                            // two-finger move with one finger a little early: mark nothing. Later, keep the swipe.
                            val early = event.changes.first().uptimeMillis - swipeStart < TWO_FINGER_GRACE_MS
                            if (path.isNotEmpty() && !early) onSwipe(path.toIntArray())
                            path.clear(); swiped = emptyList(); swiping = false
                        }
                        if (!cancelled && locked) continue
                        if (!cancelled) {
                            val zoom = event.calculateZoom()
                            val turn = event.calculateRotation()
                            val pan = event.calculatePan()
                            if (!pastSlop) {
                                zoomSum *= zoom
                                panSum += pan
                                rotationSum += turn
                                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                val zoomMotion = abs(1 - zoomSum) * centroidSize
                                if (zoomMotion > viewConfiguration.touchSlop || panSum.getDistance() > viewConfiguration.touchSlop || abs(rotationSum) > 12f) pastSlop = true
                            } else {
                                rotationSum += turn
                            }
                            if (pastSlop) {
                                // A deliberate twist (not the small turn that comes with every pinch) starts turning.
                                if (!rotating && event.changes.count { it.pressed } >= 2 && abs(rotationSum) > ROTATE_START_DEGREES) rotating = true
                                val centroid = event.calculateCentroid(useCurrent = false)
                                if (centroid.isSpecified) {
                                    val before = toLocal(centroid)
                                    if (rotating && turn != 0f) onRotate(session.rotation + turn)
                                    if (zoom != 1f) viewport.zoomBy(zoom, toLocal(centroid))
                                    viewport.pan(rotate(pan, -session.rotation))
                                    if (rotating && turn != 0f) {
                                        // Keep the stitches under the fingers in place while turning.
                                        val after = toLocal(centroid)
                                        viewport.pan(after - before)
                                    }
                                    onViewChanged()
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (!cancelled && event.changes.any { it.pressed })
                    if (path.isNotEmpty()) {
                        onSwipe(path.toIntArray())
                        swiped = emptyList()
                    }
                    if (rotating) {
                        // Snap to straight, sideways or upside down when close.
                        val r = session.rotation
                        val nearest = (r / 90f).roundToInt() * 90f
                        if (abs(r - nearest) < SNAP_DEGREES) onRotate(nearest)
                    }
                }
            }
            .pointerInput(pattern, look) {
                detectTapGestures(
                    onLongPress = { pos ->
                        val local = toLocal(pos)
                        if (viewport.cellAt(local) != null) onLongPress((local.x - viewport.offsetX) / viewport.scale, (local.y - viewport.offsetY) / viewport.scale)
                    },
                ) { pos ->
                    val local = toLocal(pos)
                    val cell = viewport.cellAt(local) ?: return@detectTapGestures
                    if (viewport.cellDp < MIN_TAP_CELL_DP) {
                        // Too small to hit the right stitch with a finger: bring it closer first.
                        viewport.zoomToCell(cell.first + 0.5f, cell.second + 0.5f, look.squareDp)
                        onViewChanged()
                    } else {
                        // Where in the square the finger landed decides between a full, part or backstitch.
                        val fx = (local.x - viewport.offsetX) / viewport.scale
                        val fy = (local.y - viewport.offsetY) / viewport.scale
                        val reach = (LINE_REACH_DP / viewport.cellDp).coerceIn(0.12f, 0.3f)
                        onTap(fx, fy, reach)
                    }
                }
            }
            .semantics { contentDescription = if (swipe) "Pattern chart. Swipe with one finger to mark stitches along a row. Move the chart with two fingers." else "Pattern chart. Tap a stitch to mark it done. Pinch to zoom, twist with two fingers to turn." },
        contentAlignment = Alignment.Center,
    ) {
        if (canvasSize.width == 0 || canvasSize.height == 0) return@Box
        Canvas(
            Modifier
                .requiredSize(with(density) { canvasSize.width.toDp() }, with(density) { canvasSize.height.toDp() })
                .graphicsLayer { rotationZ = rotation }
                .onSizeChanged { size ->
                    viewport.rulerEdge = if (showRulers) RULER_DP * density.density * look.text else 0f
                    val v = session.view
                    viewport.resize(size, v.centerX, v.centerY, v.cellSizeDp)
                },
        ) {
            // Reading these makes the canvas redraw when they change.
            val version = session.version
            val highlight = session.highlight
            val scale = viewport.scale
            val ox = viewport.offsetX
            val oy = viewport.offsetY
            val tracker = session.tracker
            val hideFull = StitchFilter.FULL !in types

            val x0 = max(0, floor(-ox / scale).toInt())
            val y0 = max(0, floor(-oy / scale).toInt())
            val x1 = min(pattern.width - 1, ceil((size.width - ox) / scale).toInt())
            val y1 = min(pattern.height - 1, ceil((size.height - oy) / scale).toInt())
            if (x1 < x0 || y1 < y0) return@Canvas

            // Fabric behind the chart.
            drawRect(palette.fabric, Offset(ox, oy), Size(pattern.width * scale, pattern.height * scale))

            val visible = (x1 - x0 + 1).toLong() * (y1 - y0 + 1)
            if (visible > MAX_RECTS || scale < 3f) {
                val img = overview.update(tracker, palette, version, highlight, hideFull)
                drawImage(
                    img,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(pattern.width, pattern.height),
                    dstOffset = IntOffset(ox.toInt(), oy.toInt()),
                    dstSize = IntSize((pattern.width * scale).toInt(), (pattern.height * scale).toInt()),
                    filterQuality = FilterQuality.None,
                )
            } else {
                if (!hideFull) drawCells(pattern, tracker, palette, highlight, scale, ox, oy, x0, y0, x1, y1)
                drawPartials(pattern, tracker, palette, highlight, scale, ox, oy, types)
            }

            if (scale >= 6f) drawGrid(pattern, palette, scale, ox, oy, x0, y0, x1, y1, showTens, showCentre, look.strongGrid)
            drawBackstitches(pattern, tracker, palette, highlight, scale, ox, oy, types)
            // Notes: a small yellow tab in the top-right corner of the square.
            if (scale >= 6f) for (n in session.project.chartNotes) {
                val s = max(10f, scale * 0.45f)
                val left = ox + (n.x + 1) * scale - s
                val top = oy + n.y * scale
                drawRect(NOTE_YELLOW, Offset(left, top), Size(s, s))
                drawRect(Color(0xFF8A6D00), Offset(left, top), Size(s, s), style = Stroke(max(1.5f, s * 0.08f)))
                drawLine(Color(0xFF8A6D00), Offset(left + s * 0.2f, top + s * 0.4f), Offset(left + s * 0.8f, top + s * 0.4f), strokeWidth = max(1.5f, s * 0.08f))
                drawLine(Color(0xFF8A6D00), Offset(left + s * 0.2f, top + s * 0.65f), Offset(left + s * 0.65f, top + s * 0.65f), strokeWidth = max(1.5f, s * 0.08f))
            }

            val showSymbols = scale / density.density >= SYMBOL_CELL_DP && visible <= MAX_RECTS
            if (showSymbols) {
                symbolPaint.textSize = scale * if (look.bigSymbols) 0.95f else 0.72f
                val canvas = drawContext.canvas.nativeCanvas
                val baseline = -(symbolPaint.ascent() + symbolPaint.descent()) / 2f
                val turned = rotation != 0f
                for (y in y0..y1) for (x in x0..x1) {
                    val i = y * pattern.width + x
                    val c = pattern.cells[i]
                    if (c < 0 || tracker.isDone(i) || (highlight >= 0 && c != highlight) || hideFull) continue
                    symbolPaint.color = palette.symbolColor[c]
                    val cx = ox + (x + 0.5f) * scale
                    val cy = oy + (y + 0.5f) * scale
                    val mask = palette.masks[c]
                    if (mask != null) {
                        // The designer's own symbol, as printed. It covers the inside of the square (the edge holds grid lines).
                        val half = scale * if (look.bigSymbols) 0.5f else 0.5f - 1f / 12f
                        maskRect.set(cx - half, cy - half, cx + half, cy + half)
                        maskPaint.color = palette.symbolColor[c]
                        if (turned) {
                            canvas.save()
                            canvas.rotate(-rotation, cx, cy)
                            canvas.drawBitmap(mask, null, maskRect, maskPaint)
                            canvas.restore()
                        } else {
                            canvas.drawBitmap(mask, null, maskRect, maskPaint)
                        }
                    } else if (turned) {
                        // Symbols stay upright when the chart is turned.
                        canvas.save()
                        canvas.rotate(-rotation, cx, cy)
                        canvas.drawText(pattern.palette[c].symbol, cx, cy + baseline, symbolPaint)
                        canvas.restore()
                    } else {
                        canvas.drawText(pattern.palette[c].symbol, cx, cy + baseline, symbolPaint)
                    }
                }
            }

            // The last few stitches marked get an orange outline so people can find their place.
            val recent = if (showRecent) tracker.recentCells.takeLast(RECENT_OUTLINED) else emptyList()
            if (recent.isNotEmpty()) {
                val stroke = Stroke(width = max(3f, scale * 0.12f))
                for (i in recent) {
                    val x = i % pattern.width
                    val y = i / pattern.width
                    drawRect(RECENT, Offset(ox + x * scale, oy + y * scale), Size(scale, scale), style = stroke)
                }
            }

            // Stitching plan: an outline round the current step, dots on the next stitches, and the start point.
            val step = session.plan.firstOrNull()
            if (session.showPlan && step != null) {
                val strategy = session.planSettings.strategy
                val outline = Stroke(width = max(4f, scale * 0.15f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(scale * 0.6f + 8f, scale * 0.3f + 6f)))
                if (strategy != PlanStrategy.BY_COLOUR) {
                    drawRect(
                        PLAN, Offset(ox + step.left * scale, oy + step.top * scale),
                        Size((step.right - step.left + 1) * scale, (step.bottom - step.top + 1) * scale), style = outline,
                    )
                }
                val r = max(3f, scale * 0.18f)
                for (i in step.cells.take(NEXT_DOTS)) {
                    val x = i % pattern.width; val y = i / pattern.width
                    drawCircle(Color.White, r * 1.4f, Offset(ox + (x + 0.5f) * scale, oy + (y + 0.5f) * scale))
                    drawCircle(PLAN, r, Offset(ox + (x + 0.5f) * scale, oy + (y + 0.5f) * scale))
                }
            }
            if (session.showPlan || session.pickingStart) {
                val (stx, sty) = StitchPlanner.startOf(pattern, session.planSettings)
                val c = Offset(ox + (stx + 0.5f) * scale, oy + (sty + 0.5f) * scale)
                val rad = max(10f, scale * 0.7f)
                drawCircle(Color.White, rad, c, style = Stroke(width = max(5f, scale * 0.2f)))
                drawCircle(PLAN, rad, c, style = Stroke(width = max(3f, scale * 0.12f)))
            }

            // The working area: everything outside it is veiled, with a clear frame round it.
            val ps = session.planSettings
            if (ps.hasArea) {
                val a = ps.area!!
                val l = ox + a[0] * scale; val t = oy + a[1] * scale
                val r = ox + (a[2] + 1) * scale; val b = oy + (a[3] + 1) * scale
                val cl = ox; val ct = oy; val cr = ox + pattern.width * scale; val cb = oy + pattern.height * scale
                drawRect(palette.veil, Offset(cl, ct), Size(cr - cl, max(0f, t - ct)))
                drawRect(palette.veil, Offset(cl, b), Size(cr - cl, max(0f, cb - b)))
                drawRect(palette.veil, Offset(cl, t), Size(max(0f, l - cl), b - t))
                drawRect(palette.veil, Offset(r, t), Size(max(0f, cr - r), b - t))
                drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(width = max(7f, scale * 0.24f)))
                drawRect(AREA, Offset(l, t), Size(r - l, b - t), style = Stroke(width = max(4f, scale * 0.14f)))
            }
            // Parking: a flag in the thread's colour where each thread waits for the next area.
            if (ps.hasArea && session.showParking) {
                val rad = max(8f, scale * 0.42f)
                for (spot in session.parking) {
                    val c = Offset(ox + (spot.x + 0.5f) * scale, oy + (spot.y + 0.5f) * scale)
                    drawCircle(Color.White, rad * 1.25f, c)
                    drawCircle(palette.done[spot.color], rad, c)
                    drawCircle(Color.Black, rad, c, style = Stroke(width = max(2f, scale * 0.06f)))
                    val ptext = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD; textSize = rad * 1.3f
                        color = if (ColorMath.luminance(pattern.palette[spot.color].thread.rgb) > 0.35) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                    }
                    if (rotation == 0f) drawContext.canvas.nativeCanvas.drawText("P", c.x, c.y - (ptext.ascent() + ptext.descent()) / 2f, ptext)
                }
            }
            if (swiped.isNotEmpty()) {
                val stroke = Stroke(width = max(4f, scale * 0.16f))
                for (i in swiped) {
                    val x = i % pattern.width; val y = i / pattern.width
                    drawRect(PLAN, Offset(ox + x * scale, oy + y * scale), Size(scale, scale), style = stroke)
                }
            }
            val corner = session.areaCorner
            if (session.selectingArea && corner >= 0) {
                val x = corner % pattern.width; val y = corner / pattern.width
                drawRect(AREA, Offset(ox + x * scale, oy + y * scale), Size(scale, scale), style = Stroke(width = max(5f, scale * 0.2f)))
                drawCircle(AREA, max(6f, scale * 0.25f), Offset(ox + (x + 0.5f) * scale, oy + (y + 0.5f) * scale))
            }

            if (showRulers && rotation == 0f && scale / density.density >= 10f) drawRulers(pattern, palette, scale, ox, oy, x0, y0, x1, y1, rulerPaint, look.text)
        }
    }
}

/** The canvas matches the screen when straight or sideways; at other angles it must cover the screen's diagonal. */
private fun canvasSizeFor(outer: IntSize, rotation: Float): IntSize {
    if (outer.width == 0 || outer.height == 0) return IntSize.Zero
    val r = ((rotation % 360f) + 360f) % 360f
    return when (r) {
        0f, 180f -> outer
        90f, 270f -> IntSize(outer.height, outer.width)
        else -> {
            val d = ceil(sqrt(outer.width.toFloat() * outer.width + outer.height.toFloat() * outer.height)).toInt()
            IntSize(d, d)
        }
    }
}

private fun rotate(p: Offset, degrees: Float): Offset {
    if (degrees == 0f) return p
    val rad = Math.toRadians(degrees.toDouble())
    val c = cos(rad).toFloat()
    val s = sin(rad).toFloat()
    return Offset(p.x * c - p.y * s, p.x * s + p.y * c)
}

private fun DrawScope.drawCells(
    pattern: Pattern, tracker: ProgressTracker, palette: ChartPalette, highlight: Int,
    scale: Float, ox: Float, oy: Float, x0: Int, y0: Int, x1: Int, y1: Int,
) {
    // Slight overlap hides hairline gaps between cells.
    val cell = Size(scale + 0.5f, scale + 0.5f)
    for (y in y0..y1) {
        val top = oy + y * scale
        for (x in x0..x1) {
            val i = y * pattern.width + x
            val c = pattern.cells[i]
            if (c < 0) continue
            val color = when {
                highlight >= 0 && c != highlight -> palette.dim
                tracker.isDone(i) -> palette.done[c]
                highlight >= 0 -> palette.picked[c]
                else -> palette.todo[c]
            }
            drawRect(color, Offset(ox + x * scale, top), cell)
        }
    }
}

private fun DrawScope.drawPartials(
    pattern: Pattern, tracker: ProgressTracker, palette: ChartPalette, highlight: Int, scale: Float, ox: Float, oy: Float,
    types: Set<StitchFilter>,
) {
    if (pattern.partials.isEmpty()) return
    if (StitchFilter.HALF !in types && StitchFilter.QUARTER !in types) return
    val half = scale / 2f
    for ((i, p) in pattern.partials.withIndex()) {
        // Hidden types are not drawn at all.
        if (!StitchFilter.shows(types, StitchKind.PARTIAL, p.kind)) continue
        // Like full stitches: pale until ticked off, then the real thread colour.
        val color = when {
            highlight >= 0 && p.color != highlight -> palette.dim
            tracker.isPartialDone(i) -> palette.done[p.color]
            else -> palette.partTodo[p.color]
        }
        val left = ox + p.x * scale
        val top = oy + p.y * scale
        when (p.kind) {
            PartialKind.HALF_FORWARD -> drawLine(color, Offset(left, top + scale), Offset(left + scale, top), strokeWidth = scale * 0.28f, cap = StrokeCap.Round)
            PartialKind.HALF_BACK -> drawLine(color, Offset(left, top), Offset(left + scale, top + scale), strokeWidth = scale * 0.28f, cap = StrokeCap.Round)
            PartialKind.QUARTER_TOP_LEFT -> drawRect(color, Offset(left, top), Size(half, half))
            PartialKind.QUARTER_TOP_RIGHT -> drawRect(color, Offset(left + half, top), Size(half, half))
            PartialKind.QUARTER_BOTTOM_LEFT -> drawRect(color, Offset(left, top + half), Size(half, half))
            PartialKind.QUARTER_BOTTOM_RIGHT -> drawRect(color, Offset(left + half, top + half), Size(half, half))
        }
    }
}

private fun DrawScope.drawGrid(pattern: Pattern, palette: ChartPalette, scale: Float, ox: Float, oy: Float, x0: Int, y0: Int, x1: Int, y1: Int, tens: Boolean, centre: Boolean, strong: Boolean) {
    val top = oy + y0 * scale
    val bottom = oy + (y1 + 1) * scale
    val left = ox + x0 * scale
    val right = ox + (x1 + 1) * scale
    val thin = if (strong) max(1.5f, density * 0.9f) else 1f
    val thick = max(2.5f, density * 1.5f) * if (strong) 1.7f else 1f
    for (x in x0..x1 + 1) {
        val px = ox + x * scale
        val major = tens && (x % 10 == 0 || x == pattern.width)
        drawLine(if (major) palette.gridThick else palette.gridThin, Offset(px, top), Offset(px, bottom), strokeWidth = if (major) thick else thin)
    }
    for (y in y0..y1 + 1) {
        val py = oy + y * scale
        val major = tens && (y % 10 == 0 || y == pattern.height)
        drawLine(if (major) palette.gridThick else palette.gridThin, Offset(left, py), Offset(right, py), strokeWidth = if (major) thick else thin)
    }
    // A small mark at the centre of the pattern, as on paper charts.
    if (!centre) return
    val cx = ox + pattern.width / 2f * scale
    val cy = oy + pattern.height / 2f * scale
    val r = max(6f, scale * 0.35f)
    drawLine(RECENT, Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = thick)
    drawLine(RECENT, Offset(cx, cy - r), Offset(cx, cy + r), strokeWidth = thick)
}

private fun DrawScope.drawBackstitches(
    pattern: Pattern, tracker: ProgressTracker, palette: ChartPalette, highlight: Int, scale: Float, ox: Float, oy: Float,
    types: Set<StitchFilter>,
) {
    if (pattern.backstitches.isEmpty() && pattern.knots.isEmpty()) return
    val lines = StitchFilter.BACKSTITCH in types
    // With full stitches hidden, lines are drawn twice as thick so they are easy to see and hit.
    val bold = StitchFilter.FULL !in types
    clipRect {
        val width = max(3f, scale * 0.14f) * if (bold) 2f else 1f
        // Backstitch still to do is dashed; once ticked off it is a solid line.
        val dashes = PathEffect.dashPathEffect(floatArrayOf(max(6f, scale * 0.3f), max(4f, scale * 0.18f)))
        if (lines) for ((i, b) in pattern.backstitches.withIndex()) {
            val done = tracker.isBackstitchDone(i)
            val color = if (highlight >= 0 && b.color != highlight) palette.dim else palette.done[b.color]
            val a = Offset(ox + b.x1 * scale, oy + b.y1 * scale)
            val e = Offset(ox + b.x2 * scale, oy + b.y2 * scale)
            if (done) {
                drawLine(color, a, e, strokeWidth = width, cap = StrokeCap.Round)
            } else {
                drawLine(Color.White, a, e, strokeWidth = width * 0.9f, cap = StrokeCap.Round)
                drawLine(color, a, e, strokeWidth = width, cap = StrokeCap.Butt, pathEffect = dashes)
            }
        }
        // Knots and beads still to do are rings; once ticked off they are filled with the thread colour.
        val knots = StitchFilter.KNOT in types
        if (knots) for ((i, k) in pattern.knots.withIndex()) {
            val color = if (highlight >= 0 && k.color != highlight) palette.dim else palette.done[k.color]
            val center = Offset(ox + k.x * scale, oy + k.y * scale)
            val radius = max(4f, scale * if (k.kind == KnotKind.BEAD) 0.3f else 0.24f) * if (bold) 1.4f else 1f
            if (tracker.isKnotDone(i)) {
                drawCircle(color, radius, center)
                drawCircle(Color.Black, radius, center, style = Stroke(1.5f))
            } else {
                drawCircle(Color.White, radius, center)
                drawCircle(color, radius * 0.78f, center, style = Stroke(max(2f, radius * 0.4f)))
                drawCircle(Color.Black, radius, center, style = Stroke(1.5f))
            }
        }
    }
}

/** Row and column numbers every 10 stitches, along the top and left edges of the screen. */
private fun DrawScope.drawRulers(pattern: Pattern, palette: ChartPalette, scale: Float, ox: Float, oy: Float, x0: Int, y0: Int, x1: Int, y1: Int, paint: Paint, text: Float) {
    paint.color = palette.rulerText
    val band = RULER_DP * density * text
    paint.textSize = 16f * density * text
    drawRect(palette.rulerBg, Offset.Zero, Size(size.width, band))
    drawRect(palette.rulerBg, Offset.Zero, Size(band, size.height))
    val canvas = drawContext.canvas.nativeCanvas
    val baseline = band / 2f - (paint.ascent() + paint.descent()) / 2f
    var x = ((x0 + 9) / 10) * 10
    while (x <= x1 + 1) {
        val px = ox + x * scale
        if (px > band) canvas.drawText(x.toString(), px, baseline, paint)
        x += 10
    }
    var y = ((y0 + 9) / 10) * 10
    while (y <= y1 + 1) {
        val py = oy + y * scale
        if (py > band) {
            canvas.save()
            canvas.rotate(-90f, band / 2f, py)
            canvas.drawText(y.toString(), band / 2f, py - (paint.ascent() + paint.descent()) / 2f, paint)
            canvas.restore()
        }
        y += 10
    }
}

/** Cells smaller than this are hard to hit with a finger, so a tap zooms in instead of marking. */
const val MIN_TAP_CELL_DP = 18f
private const val SYMBOL_CELL_DP = 16f
private const val MAX_RECTS = 40_000L
private const val RECENT_OUTLINED = 8
private const val ROTATE_START_DEGREES = 15f
/** A turn that ends this close to straight, sideways or upside down is put exactly straight. */
private const val SNAP_DEGREES = 20f
/** How close, in dp, a tap must be to a backstitch line to tick the line rather than the square. */
private const val LINE_REACH_DP = 9f
/** A second finger this soon after a swipe starts means the person meant to move the chart. */
private const val TWO_FINGER_GRACE_MS = 250L

