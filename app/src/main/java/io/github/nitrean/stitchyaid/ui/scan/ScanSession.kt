package io.github.nitrean.stitchyaid.ui.scan

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.io.ScanDraft
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.scan.ChartFinder
import io.github.nitrean.stitchyaid.core.scan.ColourFix
import io.github.nitrean.stitchyaid.core.scan.ColourSettings
import io.github.nitrean.stitchyaid.core.scan.KeyFinder
import io.github.nitrean.stitchyaid.core.scan.PatternScanner
import io.github.nitrean.stitchyaid.core.scan.Quad
import io.github.nitrean.stitchyaid.core.scan.ScanResult
import io.github.nitrean.stitchyaid.core.scan.ScanSettings
import io.github.nitrean.stitchyaid.core.scan.Shot
import io.github.nitrean.stitchyaid.data.ImageLoader
import io.github.nitrean.stitchyaid.data.PdfText
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The steps of a scan, shown as tabs. */
enum class ScanStep(val label: String) { CROP("1 Crop"), GRID("2 Squares"), COLOUR("3 Colours"), FINISH("4 Finish") }

/** One photo or PDF page, with where the chart is on it. */
class ScanShot(val image: RgbImage, val bitmap: ImageBitmap, val quad: Quad, /** Its name in the unfinished work, or empty when it isn't kept there. */ val file: String = "")

/**
 * A scan in progress: the photos (or a PDF page), where the chart is on each,
 * the settings, and the pattern read from them. Every change makes a new
 * result in the background shortly after the person stops moving a slider.
 *
 * [keep] saves a picture or PDF for later under a name (false when it can't), and [drop] throws it away.
 */
class ScanSession(
    private val context: Context,
    private val scope: CoroutineScope,
    private val keep: suspend (name: String, bytes: ByteArray) -> Boolean = { _, _ -> false },
    private val drop: suspend (name: String) -> Unit = {},
) {
    val shots = mutableStateListOf<ScanShot>()
    var selected by mutableIntStateOf(0)
    var step by mutableStateOf(ScanStep.CROP)
    var title by mutableStateOf("Scanned pattern")

    var settings by mutableStateOf(ScanSettings())
        private set
    var colour by mutableStateOf(ColourSettings())
        private set

    // PDF: pages to pick from, and the colour key read from its text.
    var pdf: ImageLoader.PdfPages? = null
        private set
    var pdfThumbs by mutableStateOf<List<ImageBitmap>>(emptyList())
        private set
    var pdfPage by mutableIntStateOf(-1)
        private set
    private var pdfFile by mutableStateOf("")
    var key by mutableStateOf<List<ThreadColor>>(emptyList())
        private set
    var keySearched by mutableStateOf(false)
        private set

    // Results.
    var gridBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    var colourBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    var result by mutableStateOf<ScanResult?>(null)
        private set
    var resultBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    var working by mutableStateOf(false)
        private set

    private var job: Job? = null
    private var straightKey: Any? = null
    private var straight: RgbImage? = null

    val isPdf: Boolean get() = pdf != null

    // ---- Unfinished work ----------------------------------------------------

    /** Everything needed to carry on later, or null while there is nothing yet. */
    fun draft(): ScanDraft? {
        val kept = shots.filter { isPdf || it.file.isNotEmpty() }
        if (kept.isEmpty() || isPdf && pdfFile.isEmpty()) return null
        return ScanDraft(title, kept.map { ScanDraft.Shot(it.file, it.quad) }, pdfFile.ifEmpty { null }, pdfPage, settings, colour, selected, step.ordinal)
    }

    /** Carries on with a scan left earlier; [read] gives its files. False when none of them can be opened. */
    suspend fun resume(d: ScanDraft, read: suspend (name: String) -> ByteArray?): Boolean {
        val pdfName = d.pdf
        if (pdfName != null) {
            val bytes = read(pdfName) ?: return false
            if (!openPdf(bytes, d.title, page = d.page, file = pdfName)) return false
            d.shots.firstOrNull()?.let { shots[0] = ScanShot(shots[0].image, shots[0].bitmap, it.quad) }
        } else {
            for (shot in d.shots) {
                val bytes = read(shot.file) ?: continue
                decode(bytes, shot.quad, shot.file)?.let { shots += it }
            }
            if (shots.isEmpty()) return false
        }
        selected = d.selected.coerceIn(shots.indices)
        title = d.title
        settings = d.settings
        colour = d.colour
        step = ScanStep.entries.getOrElse(d.step) { ScanStep.CROP }
        refresh()
        return true
    }

    private suspend fun decode(bytes: ByteArray, quad: Quad?, file: String): ScanShot? = withContext(Dispatchers.Default) {
        val img = runCatching { ImageLoader.decodePicture(bytes) }.getOrNull() ?: return@withContext null
        ScanShot(img, ImageLoader.toBitmap(img).asImageBitmap(), quad ?: ChartFinder.find(img).quad, file)
    }

    // ---- Sources ------------------------------------------------------------

    /** Adds a photo or picture. Returns false if it couldn't be read. */
    suspend fun addPicture(bytes: ByteArray): Boolean {
        val name = "photo-${UUID.randomUUID()}"
        val read = decode(bytes, null, name) ?: return false
        val shot = if (keep(name, bytes)) read else ScanShot(read.image, read.bitmap, read.quad)
        if (isPdf) { closePdf(); shots.clear() }
        if (shots.size >= MAX_SHOTS) dropShot(0)
        shots += shot
        selected = shots.lastIndex
        if (shots.size == 1) { settings = settings.copy(across = 0, down = 0); title = "Scanned pattern" }
        refresh()
        return true
    }

    /** Opens a PDF: shows its pages, picks the one that looks most like a chart, and reads its colour key. */
    suspend fun openPdf(bytes: ByteArray, name: String): Boolean {
        val file = "pdf-${UUID.randomUUID()}"
        return openPdf(bytes, name, page = null, file = if (keep(file, bytes)) file else "")
    }

    private suspend fun openPdf(bytes: ByteArray, name: String, page: Int?, file: String): Boolean {
        val opened = withContext(Dispatchers.IO) {
            runCatching {
                val pages = ImageLoader.PdfPages(context, bytes)
                val count = minOf(pages.count, MAX_PDF_PAGES)
                val thumbs = (0 until count).map { pages.render(it, 360) }
                val shown = page?.takeIf { it in thumbs.indices } ?: run {
                    val scores = thumbs.map { ChartFinder.find(ImageLoader.toRgb(it)).score }
                    scores.indices.maxByOrNull { scores[it] } ?: 0
                }
                Triple(pages, thumbs.map { it.asImageBitmap() }, shown)
            }.getOrNull()
        } ?: return false
        closePdf()
        while (shots.isNotEmpty()) dropShot(0)
        pdf = opened.first
        pdfFile = file
        pdfThumbs = opened.second
        title = name
        settings = ScanSettings()
        keySearched = false
        key = emptyList()
        if (!pickPage(opened.third)) return false
        // The colour key is in the PDF's text, usually on a page of its own.
        scope.launch {
            val text = withContext(Dispatchers.IO) { PdfText.extract(context, bytes) }
            key = withContext(Dispatchers.Default) { if (text.isNullOrBlank()) emptyList() else KeyFinder.find(text) }
            keySearched = true
            refresh()
        }
        return true
    }

    suspend fun pickPage(index: Int): Boolean {
        val pages = pdf ?: return false
        val shot = withContext(Dispatchers.IO) {
            runCatching {
                val img = ImageLoader.toRgb(pages.render(index, PDF_SIDE))
                ScanShot(img, ImageLoader.toBitmap(img).asImageBitmap(), ChartFinder.find(img).quad)
            }.getOrNull()
        } ?: return false
        shots.clear()
        shots += shot
        selected = 0
        pdfPage = index
        settings = settings.copy(across = 0, down = 0)
        refresh()
        return true
    }

    fun removeShot(index: Int) {
        if (index !in shots.indices) return
        dropShot(index)
        selected = selected.coerceIn(0, (shots.size - 1).coerceAtLeast(0))
        refresh()
    }

    private fun dropShot(index: Int) {
        val file = shots.removeAt(index).file
        if (file.isNotEmpty()) scope.launch { drop(file) }
    }

    // ---- Settings -----------------------------------------------------------

    fun setQuad(index: Int, quad: Quad) {
        val s = shots.getOrNull(index) ?: return
        shots[index] = ScanShot(s.image, s.bitmap, quad, s.file)
        refresh()
    }

    fun findChartAgain(index: Int) {
        val s = shots.getOrNull(index) ?: return
        scope.launch {
            val q = withContext(Dispatchers.Default) { ChartFinder.find(s.image).quad }
            setQuad(index, q)
        }
    }

    fun setCounts(across: Int, down: Int) {
        settings = settings.copy(across = across.coerceIn(1, 500), down = down.coerceIn(1, 500))
        refresh()
    }

    /** Counts the squares again from the picture. */
    fun countForMe() {
        settings = settings.copy(across = 0, down = 0)
        refresh()
    }

    fun update(s: ScanSettings) { settings = s; refresh() }
    fun updateColour(c: ColourSettings) { colour = c; refresh() }

    // ---- Work ---------------------------------------------------------------

    private fun refresh() {
        job?.cancel()
        val current = shots.map { Shot(it.image, it.quad) }
        if (current.isEmpty()) {
            gridBitmap = null; colourBitmap = null; result = null; resultBitmap = null
            return
        }
        val s0 = settings; val c = colour; val k = key; val t = title
        job = scope.launch {
            delay(250)
            working = true
            try {
                var s = s0
                if (s.across <= 0 || s.down <= 0) {
                    val (a, d) = withContext(Dispatchers.Default) { PatternScanner.countSquares(current) }
                    s = s.copy(across = a, down = d)
                    settings = s
                }
                val cp = PatternScanner.cellPixels(s.across, s.down)
                val sk = listOf(current.map { it.image to it.quad }, s.across, s.down)
                val img = straight.takeIf { straightKey == sk } ?: withContext(Dispatchers.Default) {
                    PatternScanner.straighten(current, s.across * cp, s.down * cp)
                }.also { straight = it; straightKey = sk }
                val fixed = withContext(Dispatchers.Default) { ColourFix.apply(img, c) }
                val grid = withContext(Dispatchers.Default) {
                    ImageLoader.toBitmap(PatternScanner.withGrid(fixed, s.across, s.down, thickness = maxOf(1, cp / 8))).asImageBitmap()
                }
                colourBitmap = withContext(Dispatchers.Default) { ImageLoader.toBitmap(fixed).asImageBitmap() }
                gridBitmap = grid
                val r = withContext(Dispatchers.Default) { PatternScanner.scan(fixed, s, k, t) }
                result = r
                resultBitmap = withContext(Dispatchers.Default) {
                    io.github.nitrean.stitchyaid.ui.common.patternBitmap(r.pattern).asImageBitmap()
                }
            } finally {
                working = false
            }
        }
    }

    private fun closePdf() {
        pdf?.close()
        pdf = null
        pdfFile.let { if (it.isNotEmpty()) scope.launch { drop(it) } }
        pdfFile = ""
        pdfThumbs = emptyList()
        pdfPage = -1
        key = emptyList()
        keySearched = false
    }

    fun dispose() {
        job?.cancel()
        pdf?.close()
    }

    companion object {
        const val MAX_SHOTS = 6
        private const val MAX_PDF_PAGES = 60
        private const val PDF_SIDE = 2200
    }
}
