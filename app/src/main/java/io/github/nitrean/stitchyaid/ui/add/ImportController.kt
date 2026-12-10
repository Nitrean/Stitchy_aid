package io.github.nitrean.stitchyaid.ui.add

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.io.FileKind
import io.github.nitrean.stitchyaid.core.io.ImportResult
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.ui.app.AppServices
import io.github.nitrean.stitchyaid.ui.app.Notice
import io.github.nitrean.stitchyaid.ui.app.Screen
import io.github.nitrean.stitchyaid.ui.scan.ScanSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Getting a pattern in: any file (PatternImporter decides what it is), a designer's PDF read
 * exactly, the free patterns, and the picture scanner.
 */
class ImportController(private val s: AppServices, private val backups: io.github.nitrean.stitchyaid.ui.app.Backups) {
    private val app get() = s.app
    private val scope get() = s.scope
    private val store get() = s.store
    private val nav get() = s.nav
    private val messages get() = s.messages
    private val settings get() = s.settings
    private val photos get() = s.photos
    private val files get() = s.files

    var scan by mutableStateOf<ScanSession?>(null)
        private set

    /** The scanner is being left. */
    fun closeScan() {
        scan?.dispose()
        scan = null
    }

    fun openScanner() {
        scan?.dispose()
        scan = ScanSession(app, scope)
        if (nav.current is Screen.Demos) nav.dropTop()
        nav.navigate(Screen.Scan)
    }
    // ---- Import -----------------------------------------------------------

    fun importFile(uri: Uri) {
        scope.launch {
            messages.busyText = "Opening your pattern…"
            try {
                val (bytes, name) = files.read(uri)
                if (bytes == null) {
                    messages.notice = Notice("Couldn't open the file", "This file could not be opened. It may be too large, or it was moved.")
                    return@launch
                }
                when (val result = withContext(Dispatchers.Default) { PatternImporter.import(bytes, name) }) {
                    is ImportResult.Success -> addProject(result.project)
                    is ImportResult.Restore -> backups.restore(result.backup)
                    is ImportResult.OpenInScanner -> {
                        // A designer's PDF is read exactly from its drawing; scanned PDFs and pictures go to the scanner.
                        if (result.kind == FileKind.PDF && readPdfExactly(bytes, name)) return@launch
                        openScanner()
                        if (result.kind == FileKind.PDF) scanPdfBytes(bytes, name) else scanPictureBytes(bytes)
                    }
                    is ImportResult.NotYetSupported -> messages.notice = Notice("Not ready yet", result.message)
                    is ImportResult.Failed -> messages.notice = Notice("Couldn't open the pattern", result.message)
                }
            } catch (e: Exception) {
                messages.notice = Notice("Couldn't open the file", "Something went wrong while opening this file. Please try again.")
            } finally {
                messages.busyText = null
            }
        }
    }

    /**
     * Reads a PDF pattern exactly from what it draws, joins its chart pages, and checks the result
     * against a picture of each page. True when the pattern was added; false to use the scanner.
     */
    private suspend fun readPdfExactly(bytes: ByteArray, name: String?): Boolean {
        val (pattern, summary) = readPdfPattern(bytes, name) ?: return false
        addProject(PatternImporter.newProject(pattern, System.currentTimeMillis(), name))
        messages.notice = Notice("Pattern read from the PDF", summary + "\n\nAnything read wrong? Use \"Fix or recolour\" on the pattern's page.")
        return true
    }

    /** The pattern in a designer's PDF and a few words on how it was read, or null when only the scanner can read it. */
    private suspend fun readPdfPattern(bytes: ByteArray, name: String?): Pair<io.github.nitrean.stitchyaid.core.model.Pattern, String>? {
        val ctx = app
        messages.busyText = "Reading the PDF…"
        val title = PatternImporter.titleFrom(name)
        val result = withContext(Dispatchers.Default) {
            val doc = io.github.nitrean.stitchyaid.data.PdfVector.read(ctx, bytes) ?: return@withContext null
            io.github.nitrean.stitchyaid.core.pdf.PdfChartReader.read(doc.pages, title, doc.text)?.let { it to doc }
        } ?: return null
        val (read, doc) = result
        messages.busyText = "Checking the chart…"
        // The picture check: render each chart page and compare it with what was read from the drawing.
        val agreement = withContext(Dispatchers.IO) {
            runCatching {
                io.github.nitrean.stitchyaid.data.ImageLoader.PdfPages(ctx, bytes).use { pages ->
                    val scores = read.pieces.mapNotNull { piece ->
                        val vp = doc.pages.getOrNull(piece.page) ?: return@mapNotNull null
                        if (piece.page >= pages.count) return@mapNotNull null
                        val bmp = pages.render(piece.page, 2000)
                        val img = io.github.nitrean.stitchyaid.data.ImageLoader.toRgb(bmp)
                        io.github.nitrean.stitchyaid.core.pdf.PdfChartReader.pictureAgreement(piece, img, img.width / vp.width)
                    }
                    if (scores.isEmpty()) null else scores.average().toFloat()
                }
            }.getOrNull()
        }
        read.report.pictureAgreement = agreement
        if (agreement != null && agreement < 0.75f) {
            messages.notice = Notice(
                "Opening the scanner instead",
                "Needlework read this PDF's drawing, but it didn't match the picture of the page closely enough (${(agreement * 100).toInt()}%). The scanner will read it from the picture instead.",
            )
            return null
        }
        // The chart's own symbols: copy each one from a few squares of the printed chart.
        messages.busyText = "Copying the chart's symbols…"
        val masks = withContext(Dispatchers.IO) {
            runCatching {
                io.github.nitrean.stitchyaid.data.ImageLoader.PdfPages(ctx, bytes).use { pages ->
                    read.symbolSamples.mapValues { (_, list) ->
                        val squares = list.filter { it.page < pages.count }.map { sm ->
                            pages.renderRegion(sm.page, sm.left, sm.top, sm.width, sm.height, SYMBOL_SAMPLE_PX)
                        }
                        io.github.nitrean.stitchyaid.core.model.SymbolMask.fromSquares(squares, SYMBOL_SAMPLE_PX)
                    }
                }
            }.getOrNull().orEmpty()
        }
        val palette = read.pattern.palette.mapIndexed { i, e ->
            masks[i]?.let { e.copy(symbolMask = io.github.nitrean.stitchyaid.core.model.SymbolMask.encode(it)) } ?: e
        }
        val copied = palette.count { it.symbolMask.isNotEmpty() }
        val pattern = read.pattern.copy(palette = palette)
        val symbolsNote = if (copied > 0) "\n\nThe chart shows the designer's own symbols ($copied of ${palette.size} copied from the PDF)." else ""
        return pattern to read.report.summary() + symbolsNote
    }

    /** Saves a new pattern, planned the way the stitcher last chose, and shows its project page. */
    private suspend fun addProject(new: Project) {
        val project = new.copy(plan = new.plan.copy(strategy = settings.defaultStrategy))
        store.putNow(project)
        nav.openProject(project.id)
    }

    /** Adds one of the patterns that come with the app and opens it. */
    fun addDemo(id: String) {
        val demo = io.github.nitrean.stitchyaid.core.demo.DemoPatterns.find(id) ?: return
        scope.launch {
            addProject(PatternImporter.newProject(demo.pattern, System.currentTimeMillis(), demo.title))
        }
    }

    // ---- Pattern scanner ------------------------------------------------------

    /** A file for the camera app to save the next photo in. */
    fun newCameraUri(): Uri = files.newCameraUri()

    fun noCamera() {
        messages.notice = Notice("No camera app", "This device has no camera app Needlework can use. Take the photo with another app, then use \"Add a picture\".")
    }

    fun cameraShotTaken(ok: Boolean) {
        if (!files.waitingForCamera) return
        scope.launch {
            val bytes = files.takeCameraPhoto(ok)
            if (bytes == null) { if (ok) messages.notice = Notice("Couldn't read the photo", "The photo could not be read. Please try again.") }
            else scanPictureBytes(bytes)
        }
    }

    fun scanAddPictures(uris: List<Uri>) {
        scope.launch {
            for (uri in uris.take(ScanSession.MAX_SHOTS)) {
                val (bytes, _) = files.read(uri)
                if (bytes == null) {
                    messages.notice = Notice("Couldn't open the picture", "One of the pictures could not be opened. It may be too large, or it was moved.")
                    continue
                }
                scanPictureBytes(bytes)
            }
        }
    }

    fun scanOpenPdf(uri: Uri) {
        scope.launch {
            val (bytes, name) = files.read(uri)
            if (bytes == null) {
                messages.notice = Notice("Couldn't open the PDF", "This PDF could not be opened. It may be too large, or it was moved.")
            } else {
                scanPdfBytes(bytes, name)
            }
        }
    }

    private suspend fun scanPictureBytes(bytes: ByteArray) {
        val session = scan ?: return
        messages.busyText = "Looking for the chart…"
        try {
            if (!session.addPicture(bytes)) messages.notice = Notice("Couldn't read the picture", "This picture could not be read. Try a JPG or PNG picture.")
        } finally {
            messages.busyText = null
        }
    }

    private suspend fun scanPdfBytes(bytes: ByteArray, name: String?) {
        val session = scan ?: return
        messages.busyText = "Opening the PDF…"
        try {
            if (!session.openPdf(bytes, PatternImporter.titleFrom(name))) {
                messages.notice = Notice("Couldn't open the PDF", "This PDF could not be opened. It may be protected with a password, or damaged.")
            }
        } finally {
            messages.busyText = null
        }
    }

    fun scanPickPage(index: Int) {
        val session = scan ?: return
        scope.launch {
            messages.busyText = "Opening the page…"
            try {
                if (!session.pickPage(index)) messages.notice = Notice("Couldn't open the page", "This page could not be shown. Try another page.")
            } finally {
                messages.busyText = null
            }
        }
    }

    /** Saves the scanned pattern as a new project and opens it in the Stitcher. */
    fun createFromScan() {
        val session = scan ?: return
        val result = session.result ?: return
        scope.launch {
            val pattern = result.pattern.copy(title = session.title.ifBlank { "Scanned pattern" })
            nav.back() // leave the scanner
            addProject(PatternImporter.newProject(pattern, System.currentTimeMillis(), pattern.title))
        }
    }

    companion object {
        private const val SYMBOL_SAMPLE_PX = 64
    }
}
