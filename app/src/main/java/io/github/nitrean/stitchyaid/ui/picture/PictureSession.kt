package io.github.nitrean.stitchyaid.ui.picture

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.nitrean.stitchyaid.core.image.GeneratedPattern
import io.github.nitrean.stitchyaid.core.image.PatternGenerator
import io.github.nitrean.stitchyaid.core.image.PictureSettings
import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.data.ImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the picture editor shows on the left. */
enum class PreviewMode(val label: String) { PATTERN("Pattern"), FILTERED("Filtered"), ORIGINAL("Original") }

/**
 * One picture being turned into a pattern. Every change to [settings] makes a new
 * preview in the background, shortly after the person stops moving a slider.
 */
class PictureSession(val title: String, private val scope: CoroutineScope) {
    var source by mutableStateOf<RgbImage?>(null)
        private set
    var sourceBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    var settings by mutableStateOf(PictureSettings())
        private set
    var result by mutableStateOf<GeneratedPattern?>(null)
        private set
    var patternBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    var filteredBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    var working by mutableStateOf(false)
        private set
    var preview by mutableStateOf(PreviewMode.PATTERN)

    /** When true, dragging on the picture draws the subject box (or crop box) instead of nothing. */
    var boxTool by mutableStateOf(BoxTool.NONE)

    // PDF import: pick a page first.
    var pdf: ImageLoader.PdfPages? = null
        private set
    var pdfThumbs by mutableStateOf<List<ImageBitmap>>(emptyList())
        private set

    private var job: Job? = null

    fun setPicture(img: RgbImage) {
        source = img
        sourceBitmap = ImageLoader.toBitmap(img).asImageBitmap()
        // Start with a pattern width that suits the picture: pixel art keeps one stitch per pixel.
        val width = if (img.width <= 200 && img.height <= 300) img.width else 80
        settings = settings.copy(widthStitches = width.coerceIn(PatternGenerator.MIN_WIDTH, PatternGenerator.MAX_WIDTH))
        regenerate(immediate = true)
    }

    fun setPdf(pages: ImageLoader.PdfPages, thumbs: List<Bitmap>) {
        pdf = pages
        pdfThumbs = thumbs.map { it.asImageBitmap() }
    }

    fun closePdf() {
        pdf?.close()
        pdf = null
        pdfThumbs = emptyList()
    }

    fun update(change: (PictureSettings) -> PictureSettings) {
        val next = change(settings)
        if (next == settings) return
        settings = next
        regenerate()
    }

    fun reset() {
        val width = settings.widthStitches
        settings = PictureSettings(widthStitches = width, fabricCount = settings.fabricCount)
        regenerate(immediate = true)
    }

    private fun regenerate(immediate: Boolean = false) {
        val img = source ?: return
        val s = settings
        job?.cancel()
        job = scope.launch {
            if (!immediate) delay(DEBOUNCE_MS)
            working = true
            try {
                val myJob = coroutineContext[Job]
                val generated = withContext(Dispatchers.Default) {
                    runCatching { PatternGenerator.generate(img, s, title) { myJob?.isActive == false } }.getOrNull()
                } ?: return@launch
                result = generated
                patternBitmap = patternToBitmap(generated.pattern).asImageBitmap()
                filteredBitmap = ImageLoader.toBitmap(generated.filtered).asImageBitmap()
            } finally {
                if (job == coroutineContext[Job]) working = false
            }
        }
    }

    fun dispose() {
        job?.cancel()
        closePdf()
    }

    companion object {
        private const val DEBOUNCE_MS = 300L

        /** One pixel per stitch; empty cells show as a light check so "unstitched" is visible. */
        fun patternToBitmap(p: Pattern): Bitmap {
            val px = IntArray(p.width * p.height) { i ->
                val c = p.cells[i]
                if (c >= 0) 0xFF000000.toInt() or p.palette[c].thread.rgb
                else if (((i % p.width) + (i / p.width)) % 2 == 0) 0xFFF4F4F4.toInt() else 0xFFE2E2E2.toInt()
            }
            val bmp = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888)
            bmp.setPixels(px, 0, p.width, 0, 0, p.width, p.height)
            return bmp
        }
    }
}

enum class BoxTool { NONE, SUBJECT, CROP }
