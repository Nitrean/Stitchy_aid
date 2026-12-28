package io.github.nitrean.stitchyaid.ui.picture

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.nitrean.stitchyaid.core.image.BrushKind
import io.github.nitrean.stitchyaid.core.image.BrushStroke
import io.github.nitrean.stitchyaid.core.image.ColourEdit
import io.github.nitrean.stitchyaid.core.image.LevelChannel
import io.github.nitrean.stitchyaid.core.image.NormRect
import io.github.nitrean.stitchyaid.core.image.PatternGenerator
import io.github.nitrean.stitchyaid.core.image.PictureSettings
import io.github.nitrean.stitchyaid.core.image.PreparedPicture
import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.data.ImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The tabs beside the picture. */
enum class PictureStep(val label: String) { CROP("Crop"), LIGHT("Picture"), COLOURS("Colours"), STITCHES("Stitches") }

/**
 * One picture being turned into a pattern. Every change to [settings] can be undone, and makes a new
 * pattern in the background shortly after the person stops moving a slider.
 */
class PictureSession(private val scope: CoroutineScope) {
    private var source: RgbImage? = null
    var title by mutableStateOf("")
    var settings by mutableStateOf(PictureSettings())
        private set
    /** Limits the threads to those in the sewing box, when that was asked for. */
    var onlyThreads by mutableStateOf<Set<String>?>(null)
        private set

    var step by mutableStateOf(PictureStep.CROP)
        private set
    /** On the tabs after Crop: the photo instead of the pattern. */
    var showPhoto by mutableStateOf(false)
        private set
    /** The box round the subject is being placed. */
    var placingSubject by mutableStateOf(false)
        private set

    // ---- Brushes: change only the part that is painted ----

    /** The brushes are open, on top of the tab they were opened from. */
    var painting by mutableStateOf(false)
        private set
    var brush by mutableStateOf(BrushKind.CONTRAST)
        private set
    var brushTool by mutableStateOf(BrushTool.PAINT)
    /** The brush's radius on an unzoomed picture, as a part of the picture's longer side. */
    var brushSize by mutableFloatStateOf(0.05f)
    private val brushAmounts = mutableStateMapOf<BrushKind, Float>()
    /** Each brush remembers its own strength; it counts for the next stroke. */
    val brushAmount: Float get() = brushAmounts[brush] ?: brush.start
    val brushView = BrushView()

    /** The brush stays as big under the finger when zoomed in, so it paints finer. */
    val radius: Float get() = brushSize / brushView.zoom

    /** The part of the whole picture that is seen after cropping. */
    val shownPart: NormRect get() = settings.crop?.normalized()?.takeIf { it.width > 0.02f && it.height > 0.02f } ?: NormRect(0f, 0f, 1f, 1f)

    /** The size of the whole picture as it is turned now. */
    val wholeSize: Pair<Int, Int> get() = pictureSize.let { if (settings.quarterTurns % 2 != 0) it.second to it.first else it }

    fun paint(with: BrushKind = brush) {
        placingSubject = false
        painting = true
        brushTool = BrushTool.PAINT
        pickBrush(with)
    }

    fun stopPainting() { painting = false }

    fun pickBrush(kind: BrushKind) {
        brush = kind
        // Merging is about threads, so it only shows in the pattern.
        if (kind == BrushKind.MERGE) showPhoto = false
    }

    fun changeBrushAmount(v: Float) { brushAmounts[brush] = v }

    /** A finished stroke, one Undo each. */
    fun stroke(path: List<Pair<Float, Float>>) {
        val made = BrushStroke.of(brush.takeIf { brushTool == BrushTool.PAINT }, if (brushTool == BrushTool.PAINT) brushAmount else 0f, radius, path)
        lastChange = 0
        update { it.copy(strokes = it.strokes + made) }
        lastChange = 0
    }

    /** The whole picture, turned and mirrored: the crop box is drawn on it. */
    var wholeBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    /** The cropped picture with its filters. */
    var filteredBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    var patternBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    var pattern by mutableStateOf<Pattern?>(null)
        private set
    var histogram by mutableStateOf<IntArray?>(null)
        private set
    var working by mutableStateOf(false)
        private set

    /** The thread being changed (its place in the pattern's key), or -1. */
    var changing by mutableIntStateOf(-1)

    /** Opens the thread under a tap on the pattern, at 0..1 of its width and height. */
    fun pickAt(x: Float, y: Float) {
        val p = pattern ?: return
        val cx = (x * p.width).toInt(); val cy = (y * p.height).toInt()
        if (x < 0 || y < 0 || !p.inBounds(cx, cy)) return
        val full = p.colorAt(cx, cy)
        changing = if (full >= 0) full else p.partials.firstOrNull { it.x == cx && it.y == cy }?.color ?: -1
    }

    private class Before(val settings: PictureSettings, val onlyThreads: Set<String>?)
    private val undoStack = mutableStateListOf<Before>()
    private var lastChange = 0L
    val canUndo: Boolean get() = undoStack.isNotEmpty()

    /** The size of the picture as it was opened. */
    var pictureSize by mutableStateOf(0 to 0)
        private set

    private var job: Job? = null
    private var turned: RgbImage? = null
    private var turnedKey: Pair<Int, Boolean>? = null
    private var turnShown: Pair<Int, Boolean>? = null
    private var prepared: PreparedPicture? = null

    /** Opens a picture, with the choices made earlier when there were any. */
    fun start(image: RgbImage, name: String, choices: PictureSettings = PictureSettings.startFor(image), only: Set<String>? = null, at: PictureStep = PictureStep.CROP) {
        source = image
        title = name
        settings = choices
        onlyThreads = only
        pictureSize = image.width to image.height
        undoStack.clear()
        turned = null; turnedKey = null; prepared = null
        wholeBitmap = null; filteredBitmap = null; patternBitmap = null; pattern = null
        go(at)
        refresh(wait = 0)
    }

    fun go(to: PictureStep) {
        step = to
        showPhoto = to == PictureStep.LIGHT
        placingSubject = false
        painting = false
    }

    fun showPhoto(yes: Boolean) {
        showPhoto = yes
        if (!yes) placingSubject = false
    }

    fun placeSubject(yes: Boolean) {
        placingSubject = yes
        if (yes) { showPhoto = true; painting = false }
    }

    fun update(change: (PictureSettings) -> PictureSettings) = change(change(settings), onlyThreads)

    fun useOnly(codes: Set<String>?) = change(settings, codes)

    fun edit(e: ColourEdit) = update { it.copy(edits = it.edits + e) }

    private fun change(next: PictureSettings, only: Set<String>?) {
        if (next == settings && only == onlyThreads) return
        // One drag of a slider or a corner is many small changes, but one Undo.
        val now = System.nanoTime() / 1_000_000
        if (undoStack.isEmpty() || now - lastChange > ONE_MOVE_MS) {
            undoStack += Before(settings, onlyThreads)
            if (undoStack.size > MAX_UNDO) undoStack.removeAt(0)
        }
        lastChange = now
        settings = next
        onlyThreads = only
        refresh()
    }

    fun undo() {
        val before = undoStack.removeLastOrNull() ?: return
        settings = before.settings
        onlyThreads = before.onlyThreads
        lastChange = 0
        refresh(wait = 0)
    }

    /** Uses the picture's whole range from dark to light. */
    fun fixLight() {
        val h = histogram ?: return
        update { it.copy(levels = it.levels + (LevelChannel.ALL to PictureSettings.autoLevels(h))) }
    }

    private fun refresh(wait: Long = 250) {
        val image = source ?: return
        val s = settings; val only = onlyThreads
        job?.cancel()
        working = true
        job = scope.launch {
            delay(wait)
            val me = this
            val cancelled = { !me.isActive }
            val turnKey = s.quarterTurns to s.mirrored
            val whole = turned?.takeIf { turnedKey == turnKey } ?: withContext(Dispatchers.Default) { PatternGenerator.oriented(image, s) }.also {
                turned = it; turnedKey = turnKey
            }
            if (wholeBitmap == null || turnShown != turnKey) {
                wholeBitmap = withContext(Dispatchers.Default) { ImageLoader.toBitmap(whole).asImageBitmap() }
                turnShown = turnKey
            }
            val ready = prepared?.takeIf { it.fits(s) } ?: withContext(Dispatchers.Default) { PatternGenerator.prepare(whole, s, cancelled) }.also {
                prepared = it
                histogram = it.histogram
                filteredBitmap = withContext(Dispatchers.Default) { ImageLoader.toBitmap(it.filtered).asImageBitmap() }
            }
            val (made, drawn) = withContext(Dispatchers.Default) {
                val p = PatternGenerator.stitch(ready, s, title, onlyThreads = only, cancelled = cancelled)
                p to stitchedBitmap(p).asImageBitmap()
            }
            // A thread being changed may have moved in the key, or gone.
            if (made.palette.size != pattern?.palette?.size) changing = -1
            pattern = made
            patternBitmap = drawn
            working = false
        }
    }

    fun dispose() {
        job?.cancel()
    }

    private companion object {
        const val ONE_MOVE_MS = 400
        const val MAX_UNDO = 60
    }
}
