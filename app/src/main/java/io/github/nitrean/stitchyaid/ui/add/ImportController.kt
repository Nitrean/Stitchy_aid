package io.github.nitrean.stitchyaid.ui.add

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.demo.DemoPatterns
import io.github.nitrean.stitchyaid.core.io.Backup
import io.github.nitrean.stitchyaid.core.io.Draft
import io.github.nitrean.stitchyaid.core.io.FileKind
import io.github.nitrean.stitchyaid.core.io.ImportResult
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.io.PatternReadException
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.model.SymbolMask
import io.github.nitrean.stitchyaid.core.pdf.PdfChartReader
import io.github.nitrean.stitchyaid.data.ImageLoader
import io.github.nitrean.stitchyaid.data.PdfVector
import io.github.nitrean.stitchyaid.ui.app.AppServices
import io.github.nitrean.stitchyaid.ui.app.Backups
import io.github.nitrean.stitchyaid.ui.app.DraftKeeper
import io.github.nitrean.stitchyaid.ui.app.LastSession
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
class ImportController(private val s: AppServices, private val backups: Backups) {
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

    /** Keeps the scan in [scan] saved until a pattern is made of it. */
    private var keeper: DraftKeeper? = null

    /** The scanner is being left; the scan stays, to continue from Patterns. */
    fun closeScan() {
        keeper?.close()
        keeper = null
        scan?.dispose()
        scan = null
    }

    /** Back from the scanner: to Patterns when there is a scan to continue, so it's clear where it went. */
    fun leaveScan() { if (keeper?.hasWork == true) nav.home() else nav.back() }

    /** Saves the scan as it is now: the app is going to the background. */
    fun saveNow() { keeper?.saveNow() }

    fun openScanner() {
        val (session, keep) = newScan(null)
        keep.start()
        show(session, keep)
    }

    private fun newScan(id: String?): Pair<ScanSession, DraftKeeper> {
        lateinit var session: ScanSession
        val state = { draftId: String -> session.draft()?.let { Draft(draftId, 0L, scan = it) } }
        val keep = if (id == null) DraftKeeper(s, LastSession.Kind.SCAN, state = state) else DraftKeeper(s, LastSession.Kind.SCAN, id, state)
        session = ScanSession(app, scope, keep::keep, keep::drop)
        return session to keep
    }

    private fun show(session: ScanSession, keep: DraftKeeper) {
        closeScan()
        scan = session
        keeper = keep
        if (nav.current is Screen.Add) nav.dropTop()
        if (nav.current != Screen.Scan) nav.navigate(Screen.Scan)
    }

    /** Carries on with a scan left earlier. */
    suspend fun resume(draft: Draft) {
        val work = draft.scan ?: return
        val (session, keep) = newScan(draft.id)
        val opened = messages.busy("Opening your scan…") { session.resume(work) { s.drafts.readFile(draft.id, it) } }
        if (!opened) {
            session.dispose()
            messages.tell("Couldn't open the scan", "Its pictures could not be read any more. You can throw it away on the Patterns screen.")
            return
        }
        show(session, keep)
        keep.start()
    }

    /** The picture turned out not to be a chart, and goes on as a photo: the scan itself isn't needed any more. */
    fun dropScan() {
        val done = keeper
        nav.back() // leave the scanner
        scope.launch { done?.discard() }
    }

    // ---- Import -----------------------------------------------------------

    fun importFile(uri: Uri) {
        scope.launch {
            messages.busyText = "Opening your pattern…"
            try {
                s.ready.await()
                if (Backup.isBackup(files.start(uri))) { openBackup(uri); return@launch }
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

    /** Backups are read straight from the file, which may be larger than fits in memory. */
    private suspend fun openBackup(uri: Uri) {
        try {
            backups.restore(withContext(Dispatchers.IO) { Backup.read { files.open(uri) } })
        } catch (e: PatternReadException) {
            messages.notice = Notice("Couldn't open the backup", e.message.orEmpty())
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
    private suspend fun readPdfPattern(bytes: ByteArray, name: String?): Pair<Pattern, String>? {
        val ctx = app
        messages.busyText = "Reading the PDF…"
        val title = PatternImporter.titleFrom(name)
        val result = withContext(Dispatchers.Default) {
            val doc = PdfVector.read(ctx, bytes) ?: return@withContext null
            PdfChartReader.read(doc.pages, title, doc.text)?.let { it to doc }
        } ?: return null
        val (read, doc) = result
        messages.busyText = "Checking the chart…"
        // The picture check: render each chart page and compare it with what was read from the drawing.
        val agreement = withContext(Dispatchers.IO) {
            runCatching {
                ImageLoader.PdfPages(ctx, bytes).use { pages ->
                    val scores = read.pieces.mapNotNull { piece ->
                        val vp = doc.pages.getOrNull(piece.page) ?: return@mapNotNull null
                        if (piece.page >= pages.count) return@mapNotNull null
                        val bmp = pages.render(piece.page, 2000)
                        val img = ImageLoader.toRgb(bmp)
                        PdfChartReader.pictureAgreement(piece, img, img.width / vp.width)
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
                ImageLoader.PdfPages(ctx, bytes).use { pages ->
                    read.symbolSamples.mapValues { (_, list) ->
                        val squares = list.filter { it.page < pages.count }.map { sm ->
                            pages.renderRegion(sm.page, sm.left, sm.top, sm.width, sm.height, SYMBOL_SAMPLE_PX)
                        }
                        SymbolMask.fromSquares(squares, SYMBOL_SAMPLE_PX)
                    }
                }
            }.getOrNull().orEmpty()
        }
        val palette = read.pattern.palette.mapIndexed { i, e ->
            masks[i]?.let { e.copy(symbolMask = SymbolMask.encode(it)) } ?: e
        }
        val copied = palette.count { it.symbolMask.isNotEmpty() }
        val pattern = read.pattern.copy(palette = palette)
        val symbolsNote = if (copied > 0) "\n\nThe chart shows the designer's own symbols ($copied of ${palette.size} copied from the PDF)." else ""
        return pattern to read.report.summary() + symbolsNote
    }

    /** Saves a new pattern, planned the way the stitcher last chose, and shows its project page. False when it isn't saved yet, because the device is full. */
    suspend fun addProject(new: Project): Boolean {
        val project = new.copy(plan = new.plan.copy(strategy = settings.defaultStrategy))
        val saved = store.putNow(project)
        nav.openProject(project.id)
        return saved
    }

    /** Adds one of the patterns that come with the app and opens it. */
    fun addDemo(id: String) {
        val demo = DemoPatterns.find(id) ?: return
        scope.launch {
            addProject(PatternImporter.newProject(demo.pattern, System.currentTimeMillis(), demo.title))
        }
    }

    // ---- Pattern scanner ------------------------------------------------------

    /** A file for the camera app to save the next photo in. */
    fun newCameraUri(): Uri = files.newCameraUri(PHOTO_FOR_SCAN + keeper?.takeIf { it.hasWork }?.id.orEmpty())

    fun noCamera() {
        messages.notice = Notice("No camera app", "This device has no camera app Needlework can use. Take the photo with another app, then use \"Add a picture\".")
    }

    fun cameraShotTaken(ok: Boolean) {
        if (files.waitingFor?.startsWith(PHOTO_FOR_SCAN) != true) return
        scope.launch {
            val bytes = files.takeCameraPhoto(ok)
            if (bytes == null) { if (ok) messages.notice = Notice("Couldn't read the photo", "The photo could not be read. Please try again.") }
            else scanPictureBytes(bytes)
        }
    }

    /** The app was closed while the camera was open for a scan: opens that scan again and adds the photo. False when it isn't for a scan. */
    suspend fun recoverShot(): Boolean {
        val id = files.waitingFor?.takeIf { it.startsWith(PHOTO_FOR_SCAN) }?.removePrefix(PHOTO_FOR_SCAN) ?: return false
        s.drafts[id]?.let { resume(it) }
        if (scan == null) openScanner()
        cameraShotTaken(true)
        return true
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
            val done = keeper
            nav.back() // leave the scanner
            if (addProject(PatternImporter.newProject(pattern, System.currentTimeMillis(), pattern.title))) done?.discard()
        }
    }

    companion object {
        private const val SYMBOL_SAMPLE_PX = 64
        /** Before the id of the scan, as what a camera photo is for. */
        private const val PHOTO_FOR_SCAN = "scan:"
    }
}
