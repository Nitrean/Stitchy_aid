package io.github.nitrean.stitchyaid.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.core.io.FileKind
import io.github.nitrean.stitchyaid.core.io.ImportResult
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.model.ViewState
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.plan.PlanSettings
import io.github.nitrean.stitchyaid.core.plan.PlanStep
import io.github.nitrean.stitchyaid.core.plan.StartPoint
import io.github.nitrean.stitchyaid.core.plan.StitchPlanner
import io.github.nitrean.stitchyaid.data.ThreadInventory
import io.github.nitrean.stitchyaid.ui.scan.ScanSession
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The screens of the app. The back stack always starts with [Home]. */
sealed interface Screen {
    data object Home : Screen
    /** The free patterns that come with the app. */
    data object Demos : Screen
    /** One pattern: its progress, colours and weeks, with Continue stitching. */
    data class Project(val projectId: String) : Screen
    data object Settings : Screen
    /** The stitching view (called the Stitcher in the app). */
    data class Chart(val projectId: String) : Screen
    /** Thread reminder: all projects, or one when [projectId] is set. */
    data class Library(val projectId: String? = null) : Screen
    /** The pattern scanner: photos, pictures or a PDF of an existing pattern. */
    data object Scan : Screen
    data object Bin : Screen
}


/** A short message shown in a big, clear box that stays until the person taps OK. */
data class Notice(val title: String, val text: String)

/** An open chart: the project plus its progress and what the screen is showing. */
class ChartSession(project: Project) {
    var project: Project = project
        internal set
    val tracker = ProgressTracker(project)

    /** Goes up by one on every change, so the chart redraws. */
    var version by mutableIntStateOf(0)
        internal set

    /** Palette index of the colour shown on its own, or -1 for all colours. */
    var highlight by mutableIntStateOf(-1)

    /** When locked, resting a hand on the screen cannot move or zoom the chart. */
    var locked by mutableStateOf(false)

    /** "Welcome back" reminder of where the person left off. */
    var showWelcome by mutableStateOf(project.lastColor >= 0 && project.recentCells.isNotEmpty())

    var view: ViewState = project.view

    /** Rotation of the chart on screen, in degrees. */
    var rotation by mutableStateOf(project.view.rotation)


    /** The side panel can be folded away so the chart gets the whole width. */
    var panelOpen by mutableStateOf(true)

    /** Full screen: no title bar and no panel, only the chart. */
    var fullScreen by mutableStateOf(false)

    /** The stitching plan: the stitcher's choices, and the steps still to do (first is "now"). */
    var planSettings by mutableStateOf(project.plan)
    var plan by mutableStateOf<List<PlanStep>>(emptyList())
        internal set
    /** Show the current step and the next stitches on the chart. */
    var showPlan by mutableStateOf(true)
    /** The next tap on the chart sets where the plan starts instead of marking a stitch. */
    var pickingStart by mutableStateOf(false)
    /** The next two taps mark opposite corners of the working area. */
    var selectingArea by mutableStateOf(false)
    /** The first corner tapped while marking the working area, or -1. */
    var areaCorner by mutableIntStateOf(-1)
    /** "How would you like to stitch?" for a pattern that hasn't been started. */
    var showStartGuide by mutableStateOf(false)

    /** Where each thread used in the working area waits for the next area (parking). */
    var parking by mutableStateOf<List<io.github.nitrean.stitchyaid.core.plan.ParkSpot>>(emptyList())
        internal set
    /** Threads used in the working area, with how many stitches each has left there. */
    var areaColours by mutableStateOf<List<io.github.nitrean.stitchyaid.core.plan.AreaColour>>(emptyList())
        internal set
    var showParking by mutableStateOf(true)

    /** Hide colours that are finished from the colour list. */
    var hideFinished by mutableStateOf(false)

    /** Stitches already done when the chart was opened, to show "this session". */
    val startDone: Int = tracker.doneStitches
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as StitchyApp).repository
    private val prefs = app.getSharedPreferences("navigation", Context.MODE_PRIVATE)

    val backStack = mutableStateListOf<Screen>(Screen.Home)
    val current: Screen get() = backStack.last()

    var projects by mutableStateOf<List<Project>>(emptyList())
        private set
    var loaded by mutableStateOf(false)
        private set
    var busyText by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<Notice?>(null)
    var chart by mutableStateOf<ChartSession?>(null)
        private set

    var scan by mutableStateOf<ScanSession?>(null)
        private set
    private var cameraFile: File? = null

    private val inventory = ThreadInventory(app)
    val settings = io.github.nitrean.stitchyaid.data.AppSettings(app)

    /** Thread colours ticked as "still need", by thread key (see ThreadUsage.key). */
    var needed by mutableStateOf(inventory.loadNeeded())
        private set

    /** The last project moved to the Bin, so the person can undo it right away. */
    var lastBinned by mutableStateOf<Project?>(null)
        private set

    private var saveJob: Job? = null
    private var dirty = false

    val active: List<Project> get() = projects.filter { it.deletedAt == null }.sortedByDescending { it.updatedAt }
    val binned: List<Project> get() = projects.filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }

    init {
        viewModelScope.launch {
            repo.emptyOldBin(System.currentTimeMillis())
            projects = repo.loadAll()
            loaded = true
            // Reopen on the same screen as last time.
            val last = prefs.getString(KEY_SCREEN, null)
            when {
                last == "bin" -> navigate(Screen.Bin)
                last == "settings" -> navigate(Screen.Settings)
                last == "library" -> navigate(Screen.Library())
                last != null && last.startsWith("project:") -> {
                    val id = last.removePrefix("project:")
                    if (projects.any { it.id == id && it.deletedAt == null }) openProject(id)
                }
                last != null && last.startsWith("chart:") -> {
                    val id = last.removePrefix("chart:")
                    if (projects.any { it.id == id && it.deletedAt == null }) { openProject(id); openChart(id) }
                }
            }
        }
    }

    // ---- Navigation -------------------------------------------------------

    private fun navigate(screen: Screen) {
        backStack.add(screen)
        rememberScreen(screen)
    }

    fun back() {
        if (backStack.size > 1) {
            leaving(backStack.last())
            backStack.removeAt(backStack.lastIndex)
            rememberScreen(backStack.last())
        }
    }

    fun home() {
        while (backStack.size > 1) {
            leaving(backStack.last())
            backStack.removeAt(backStack.lastIndex)
        }
        rememberScreen(Screen.Home)
    }

    fun openBin() = navigate(Screen.Bin)
    fun openDemos() = navigate(Screen.Demos)
    fun openSettings() = navigate(Screen.Settings)

    fun openProject(id: String) {
        if (projects.none { it.id == id }) return
        while (current is Screen.Chart || current is Screen.Project || current is Screen.Demos) back()
        navigate(Screen.Project(id))
    }

    val scannerAvailable: Boolean get() = true

    fun openScanner() {
        scan?.dispose()
        scan = ScanSession(getApplication(), viewModelScope)
        if (current is Screen.Demos) backStack.removeAt(backStack.lastIndex)
        navigate(Screen.Scan)
    }
    fun openLibrary(projectId: String? = null) = navigate(Screen.Library(projectId))

    private fun leaving(screen: Screen) {
        if (screen is Screen.Chart) {
            saveNow()
            chart = null
        }
        if (screen is Screen.Scan) {
            scan?.dispose()
            scan = null
        }
    }

    private fun rememberScreen(screen: Screen) {
        val value = when (screen) {
            Screen.Home, Screen.Demos, Screen.Scan -> "home"
            Screen.Bin -> "bin"
            Screen.Settings -> "settings"
            is Screen.Library -> "library"
            is Screen.Project -> "project:${screen.projectId}"
            is Screen.Chart -> "chart:${screen.projectId}"
        }
        prefs.edit().putString(KEY_SCREEN, value).apply()
    }

    fun openChart(id: String) {
        val project = projects.firstOrNull { it.id == id } ?: return
        if (current is Screen.Chart) back()
        chart = ChartSession(project).also { c ->
            c.showStartGuide = settings.askHowToStart && !project.plan.confirmed && c.tracker.doneStitches == 0
            if (c.showStartGuide) c.showWelcome = false
        }
        navigate(Screen.Chart(id))
    }

    // ---- Import -----------------------------------------------------------

    /** Reads a file the person picked. Null bytes when it's missing or too large. */
    private suspend fun readUri(uri: Uri): Pair<ByteArray?, String?> = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        val name = runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        val bytes = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                val data = input.readBytes()
                if (data.size > MAX_FILE_BYTES) null else data
            }
        }.getOrNull()
        bytes to name
    }

    fun importFile(uri: Uri) {
        viewModelScope.launch {
            busyText = "Opening your pattern…"
            try {
                val (bytes, name) = readUri(uri)
                if (bytes == null) {
                    notice = Notice("Couldn't open the file", "This file could not be opened. It may be too large, or it was moved.")
                    return@launch
                }
                when (val result = withContext(Dispatchers.Default) { PatternImporter.import(bytes, name) }) {
                    is ImportResult.Success -> addProject(result.project)
                    is ImportResult.OpenInScanner -> {
                        // A designer's PDF is read exactly from its drawing; scanned PDFs and pictures go to the scanner.
                        if (result.kind == FileKind.PDF && readPdfExactly(bytes, name)) return@launch
                        openScanner()
                        if (result.kind == FileKind.PDF) scanPdfBytes(bytes, name) else scanPictureBytes(bytes)
                    }
                    is ImportResult.NotYetSupported -> notice = Notice("Not ready yet", result.message)
                    is ImportResult.Failed -> notice = Notice("Couldn't open the pattern", result.message)
                }
            } catch (e: Exception) {
                notice = Notice("Couldn't open the file", "Something went wrong while opening this file. Please try again.")
            } finally {
                busyText = null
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
        notice = Notice("Pattern read from the PDF", summary)
        return true
    }

    /** The pattern in a designer's PDF and a few words on how it was read, or null when only the scanner can read it. */
    private suspend fun readPdfPattern(bytes: ByteArray, name: String?): Pair<io.github.nitrean.stitchyaid.core.model.Pattern, String>? {
        val ctx = getApplication<Application>()
        busyText = "Reading the PDF…"
        val title = PatternImporter.titleFrom(name)
        val result = withContext(Dispatchers.Default) {
            val doc = io.github.nitrean.stitchyaid.data.PdfVector.read(ctx, bytes) ?: return@withContext null
            io.github.nitrean.stitchyaid.core.pdf.PdfChartReader.read(doc.pages, title, doc.text)?.let { it to doc }
        } ?: return null
        val (read, doc) = result
        busyText = "Checking the chart…"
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
            notice = Notice(
                "Opening the scanner instead",
                "Needlework read this PDF's drawing, but it didn't match the picture of the page closely enough (${(agreement * 100).toInt()}%). The scanner will read it from the picture instead.",
            )
            return null
        }
        // The chart's own symbols: copy each one from a few squares of the printed chart.
        busyText = "Copying the chart's symbols…"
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

    /**
     * Stitch-alongs: reads the next part from a file and adds it to project [id]. Finished
     * stitches stay finished. Pattern files and designer PDFs work; a part that is only a picture
     * has to be scanned first.
     */
    fun addPart(id: String, uri: Uri, placement: io.github.nitrean.stitchyaid.core.progress.PartPlacement) {
        viewModelScope.launch {
            busyText = "Adding the new part…"
            try {
                if (chart?.project?.id == id) { saveNow(); chart = null }
                val project = projects.firstOrNull { it.id == id } ?: return@launch
                val (bytes, name) = readUri(uri)
                if (bytes == null) {
                    notice = Notice("Couldn't open the file", "This file could not be opened. It may be too large, or it was moved.")
                    return@launch
                }
                val part: io.github.nitrean.stitchyaid.core.model.Pattern? = when (val result = withContext(Dispatchers.Default) { PatternImporter.import(bytes, name) }) {
                    is ImportResult.Success -> result.project.pattern
                    is ImportResult.OpenInScanner -> if (result.kind == FileKind.PDF) readPdfPattern(bytes, name)?.first else null
                    else -> null
                }
                if (part == null) {
                    if (notice == null) notice = Notice(
                        "Couldn't add this part",
                        "Needlework can add parts from pattern files and designer PDFs. This file is a picture or a scanned page: scan it as a new pattern first, or ask the designer for the PDF.",
                    )
                    return@launch
                }
                val now = System.currentTimeMillis()
                val merged = withContext(Dispatchers.Default) { io.github.nitrean.stitchyaid.core.progress.PartMerger.add(project, part, placement, now) }
                val updated = merged.project.copy(
                    parts = project.parts + io.github.nitrean.stitchyaid.core.model.PartInfo(name ?: "Part ${project.parts.size + 2}", now, merged.how),
                )
                repo.save(updated)
                projects = projects.map { if (it.id == id) updated else it }
                notice = Notice(
                    "Part added",
                    "${merged.how}. ${merged.added} new stitches; everything you had finished is still marked. The chart is now ${updated.pattern.width} × ${updated.pattern.height}.",
                )
            } catch (e: Exception) {
                notice = Notice("Couldn't add this part", "Something went wrong while adding the part. Your project is unchanged.")
            } finally {
                busyText = null
            }
        }
    }

    /** The number of stitches the stitcher wants to do each day on project [id]; 0 for none. */
    fun setDailyGoal(id: String, goal: Int) {
        updateProject(id) { it.copy(dailyGoal = goal.coerceIn(0, 100_000), updatedAt = System.currentTimeMillis()) }
    }

    /** Saves a new pattern, planned the way the stitcher last chose, and shows its project page. */
    private suspend fun addProject(new: Project) {
        val project = new.copy(plan = new.plan.copy(strategy = settings.defaultStrategy))
        repo.save(project)
        projects = projects + project
        openProject(project.id)
    }

    /** Adds one of the patterns that come with the app and opens it. */
    fun addDemo(id: String) {
        val demo = io.github.nitrean.stitchyaid.core.demo.DemoPatterns.find(id) ?: return
        viewModelScope.launch {
            addProject(PatternImporter.newProject(demo.pattern, System.currentTimeMillis(), demo.title))
        }
    }

    // ---- Pattern scanner ------------------------------------------------------

    /** A file for the camera app to save the next photo in. */
    fun newCameraUri(): Uri {
        val ctx = getApplication<Application>()
        val dir = File(ctx.cacheDir, "scans").apply { mkdirs() }
        val file = File(dir, "photo-${System.currentTimeMillis()}.jpg")
        cameraFile = file
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
    }

    fun noCamera() {
        notice = Notice("No camera app", "This device has no camera app Needlework can use. Take the photo with another app, then use \"Add a picture\".")
    }

    fun cameraShotTaken(ok: Boolean) {
        val file = cameraFile ?: return
        cameraFile = null
        if (!ok) { file.delete(); return }
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { file.readBytes() }.getOrNull().also { file.delete() } }
            if (bytes == null) notice = Notice("Couldn't read the photo", "The photo could not be read. Please try again.") else scanPictureBytes(bytes)
        }
    }

    fun scanAddPictures(uris: List<Uri>) {
        viewModelScope.launch {
            for (uri in uris.take(ScanSession.MAX_SHOTS)) {
                val (bytes, _) = readUri(uri)
                if (bytes == null) {
                    notice = Notice("Couldn't open the picture", "One of the pictures could not be opened. It may be too large, or it was moved.")
                    continue
                }
                scanPictureBytes(bytes)
            }
        }
    }

    fun scanOpenPdf(uri: Uri) {
        viewModelScope.launch {
            val (bytes, name) = readUri(uri)
            if (bytes == null) {
                notice = Notice("Couldn't open the PDF", "This PDF could not be opened. It may be too large, or it was moved.")
            } else {
                scanPdfBytes(bytes, name)
            }
        }
    }

    private suspend fun scanPictureBytes(bytes: ByteArray) {
        val session = scan ?: return
        busyText = "Looking for the chart…"
        try {
            if (!session.addPicture(bytes)) notice = Notice("Couldn't read the picture", "This picture could not be read. Try a JPG or PNG picture.")
        } finally {
            busyText = null
        }
    }

    private suspend fun scanPdfBytes(bytes: ByteArray, name: String?) {
        val session = scan ?: return
        busyText = "Opening the PDF…"
        try {
            if (!session.openPdf(bytes, PatternImporter.titleFrom(name))) {
                notice = Notice("Couldn't open the PDF", "This PDF could not be opened. It may be protected with a password, or damaged.")
            }
        } finally {
            busyText = null
        }
    }

    fun scanPickPage(index: Int) {
        val session = scan ?: return
        viewModelScope.launch {
            busyText = "Opening the page…"
            try {
                if (!session.pickPage(index)) notice = Notice("Couldn't open the page", "This page could not be shown. Try another page.")
            } finally {
                busyText = null
            }
        }
    }

    /** Saves the scanned pattern as a new project and opens it in the Stitcher. */
    fun createFromScan() {
        val session = scan ?: return
        val result = session.result ?: return
        viewModelScope.launch {
            val pattern = result.pattern.copy(title = session.title.ifBlank { "Scanned pattern" })
            back() // leave the scanner
            addProject(PatternImporter.newProject(pattern, System.currentTimeMillis(), pattern.title))
        }
    }

    // ---- Thread library ---------------------------------------------------

    fun toggleNeeded(key: String) {
        needed = if (key in needed) needed - key else needed + key
        inventory.saveNeeded(needed)
    }

    // ---- Bin --------------------------------------------------------------

    fun moveToBin(id: String) = updateProject(id) { it.copy(deletedAt = System.currentTimeMillis()) }?.also { lastBinned = it }

    fun undoMoveToBin() {
        val p = lastBinned ?: return
        restore(p.id)
        lastBinned = null
    }

    fun clearLastBinned() { lastBinned = null }

    fun restore(id: String) { updateProject(id) { it.copy(deletedAt = null) } }

    fun deleteForever(id: String) {
        projects = projects.filterNot { it.id == id }
        viewModelScope.launch { repo.deleteForever(id) }
    }

    private fun updateProject(id: String, change: (Project) -> Project): Project? {
        val old = projects.firstOrNull { it.id == id } ?: return null
        val updated = change(old)
        projects = projects.map { if (it.id == id) updated else it }
        viewModelScope.launch { repo.save(updated) }
        return updated
    }

    // ---- Stitching --------------------------------------------------------

    /**
     * A tap on the chart at ([fx], [fy]) in squares. Picks the backstitch line, part stitch or full
     * stitch under the finger; tools such as "pick the start" only need the square.
     */
    fun tapChart(fx: Float, fy: Float, reach: Float): Boolean {
        val c = chart ?: return false
        val p = c.project.pattern
        val x = kotlin.math.floor(fx).toInt()
        val y = kotlin.math.floor(fy).toInt()
        if (c.pickingStart || c.selectingArea) {
            if (p.inBounds(x, y)) toggleCell(p.index(x, y))
            return false
        }
        val hit = io.github.nitrean.stitchyaid.core.progress.StitchHits.at(p, fx, fy, reach, c.highlight) ?: return false
        if (hit.kind == io.github.nitrean.stitchyaid.core.progress.StitchKind.FULL) return toggleCell(hit.index)
        if (!c.tracker.toggle(hit)) return false
        changed(c)
        return true
    }

    /**
     * A long press on a stitch shows that colour on its own, the way stitchers pick a symbol on the
     * chart: its stitches stand out, everything else fades. A long press on the same colour shows all again.
     */
    fun longPressChart(fx: Float, fy: Float): Boolean {
        val c = chart ?: return false
        val hit = io.github.nitrean.stitchyaid.core.progress.StitchHits.at(c.project.pattern, fx, fy, 0.2f) ?: return false
        c.highlight = if (c.highlight == hit.color) -1 else hit.color
        return true
    }

    /** A swipe went over [cells]: mark them all (or unmark them, if the first was done) as one step. */
    fun swipeCells(cells: IntArray): Boolean {
        val c = chart ?: return false
        if (cells.isEmpty() || c.pickingStart || c.selectingArea) return false
        val p = c.project.pattern
        val keep = cells.filter { i -> val col = p.cells.getOrElse(i) { -1 }; col >= 0 && (c.highlight < 0 || col == c.highlight) }
        val firstFilled = keep.firstOrNull() ?: return false
        if (!c.tracker.mark(keep.toIntArray(), !c.tracker.isDone(firstFilled))) return false
        changed(c)
        return true
    }

    fun toggleCell(cell: Int): Boolean {
        val c = chart ?: return false
        val w = c.project.pattern.width
        if (c.pickingStart) {
            c.pickingStart = false
            updatePlan(c.planSettings.copy(start = StartPoint.CHOSEN, startX = cell % w, startY = cell / w, focus = null, confirmed = true))
            return false
        }
        if (c.selectingArea) {
            val first = c.areaCorner
            if (first < 0) {
                c.areaCorner = cell
                c.version++
            } else {
                val area = listOf(minOf(first % w, cell % w), minOf(first / w, cell / w), maxOf(first % w, cell % w), maxOf(first / w, cell / w))
                c.selectingArea = false
                c.areaCorner = -1
                updatePlan(c.planSettings.copy(area = area, focus = null, skipped = emptyList(), confirmed = true))
            }
            return false
        }
        val color = c.project.pattern.cells.getOrElse(cell) { -1 }
        // While one colour is picked, only that colour can be marked, so a slip of the finger can't mark another.
        if (c.highlight >= 0 && color != c.highlight) return false
        val changedAny = c.tracker.toggle(cell)
        if (changedAny) {
            // Stitching somewhere else than the plan said? The plan follows: that becomes the current step.
            if (c.tracker.isDone(cell)) {
                val key = StitchPlanner.keyFor(c.project.pattern, cell, c.planSettings, c.tracker::isDone)
                if (key != null && key != c.plan.firstOrNull()?.key) c.planSettings = c.planSettings.copy(focus = key, skipped = c.planSettings.skipped - key)
            }
            changed(c)
        }
        return changedAny
    }

    // ---- Stitching plan -----------------------------------------------------

    fun updatePlan(settings: PlanSettings) {
        val c = chart ?: return
        c.planSettings = settings
        dirty = true
        scheduleSave()
    }

    /** Starts marking the working area: the next two taps are its corners. */
    fun startAreaSelection() {
        val c = chart ?: return
        c.pickingStart = false
        c.areaCorner = -1
        c.selectingArea = true
    }

    /** While marking the area: use the row, column or 10 × 10 block of the first square tapped. */
    fun areaPreset(kind: String) {
        val c = chart ?: return
        val p = c.project.pattern
        val cell = c.areaCorner.takeIf { it >= 0 } ?: (c.tracker.recentCells.lastOrNull() ?: p.index(p.width / 2, p.height / 2))
        val area = when (kind) {
            "row" -> io.github.nitrean.stitchyaid.core.plan.Parking.rowAt(p, cell)
            "column" -> io.github.nitrean.stitchyaid.core.plan.Parking.columnAt(p, cell)
            else -> io.github.nitrean.stitchyaid.core.plan.Parking.blockAt(p, cell)
        }
        c.selectingArea = false
        c.areaCorner = -1
        updatePlan(c.planSettings.copy(area = area, focus = null, skipped = emptyList(), confirmed = true))
    }

    /** Moves the working area to the next one of the same size: to the right, then down. */
    fun nextArea() {
        val c = chart ?: return
        val area = c.planSettings.area ?: return
        val next = io.github.nitrean.stitchyaid.core.plan.Parking.nextArea(c.project.pattern, area) ?: return
        updatePlan(c.planSettings.copy(area = next, focus = null, skipped = emptyList()))
    }

    fun cancelChartTool() {
        val c = chart ?: return
        c.pickingStart = false
        c.selectingArea = false
        c.areaCorner = -1
        c.version++
    }

    fun clearArea() {
        val c = chart ?: return
        updatePlan(c.planSettings.copy(area = null, focus = null, skipped = emptyList()))
    }

    /** The stitcher picked how to work and where to start: remember the way of working for new patterns too. */
    fun confirmStart(settingsChosen: PlanSettings) {
        val c = chart ?: return
        updatePlan(settingsChosen.copy(confirmed = true, focus = null, skipped = emptyList()))
        settings.changeDefaultStrategy(settingsChosen.strategy)
        c.showStartGuide = false
    }

    /** "Later": move the current step to the end of the plan. */
    fun skipStep(key: String) {
        val c = chart ?: return
        val s = c.planSettings
        updatePlan(s.copy(skipped = (s.skipped - key) + key, focus = if (s.focus == key) null else s.focus))
    }

    /** "Do this next" from the plan list. */
    fun focusStep(key: String) {
        val c = chart ?: return
        val s = c.planSettings
        updatePlan(s.copy(focus = key, skipped = s.skipped - key))
    }

    /** Works out the plan again from what's done now. Runs off the main thread; big charts take a moment. */
    suspend fun refreshPlan(c: ChartSession) {
        val settings = c.planSettings
        val colour = c.highlight
        val last = c.tracker.recentCells.lastOrNull() ?: -1
        val pattern = c.project.pattern
        val done = c.tracker.doneWords()
        val steps = withContext(Dispatchers.Default) {
            val set = io.github.nitrean.stitchyaid.core.progress.CellSet(done)
            StitchPlanner.plan(pattern, { it in set }, settings, last, colour)
        }
        c.plan = steps
        val area = settings.area
        if (settings.hasArea && area != null) {
            val (spots, colours) = withContext(Dispatchers.Default) {
                val set = io.github.nitrean.stitchyaid.core.progress.CellSet(done)
                io.github.nitrean.stitchyaid.core.plan.Parking.spots(pattern, area) { it in set } to
                    io.github.nitrean.stitchyaid.core.plan.Parking.coloursIn(pattern, area) { it in set }
            }
            c.parking = spots
            c.areaColours = colours
        } else {
            c.parking = emptyList()
            c.areaColours = emptyList()
        }
    }

    fun setRotation(degrees: Float) {
        val c = chart ?: return
        c.rotation = ((degrees % 360f) + 360f) % 360f
        c.view = c.view.copy(rotation = c.rotation)
        dirty = true
        scheduleSave()
    }

    fun undo() {
        val c = chart ?: return
        if (c.tracker.undo()) changed(c)
    }

    fun updateView(view: ViewState) {
        val c = chart ?: return
        c.view = view.copy(rotation = c.rotation)
        dirty = true
        scheduleSave()
    }

    private fun changed(c: ChartSession) {
        c.version++
        c.showWelcome = false
        dirty = true
        scheduleSave()
    }

    /** Saves shortly after the last change, so there is never a Save button to forget. */
    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            saveNow()
        }
    }

    fun saveNow() {
        val c = chart ?: return
        if (!dirty) return
        dirty = false
        val now = System.currentTimeMillis()
        val today = io.github.nitrean.stitchyaid.ui.common.ProjectInfo.today(now)
        val written = c.tracker.writeTo(c.project.copy(view = c.view, plan = c.planSettings), now)
        val updated = written.copy(history = io.github.nitrean.stitchyaid.core.progress.History.record(written.history, today, c.tracker.doneStitches))
        c.project = updated
        projects = projects.map { if (it.id == updated.id) updated else it }
        viewModelScope.launch(NonCancellable) { repo.save(updated) }
    }

    override fun onCleared() {
        saveNow()
        scan?.dispose()
        super.onCleared()
    }

    companion object {
        private const val KEY_SCREEN = "screen"
        private const val SAVE_DELAY_MS = 800L
        private const val MAX_FILE_BYTES = 60 * 1024 * 1024
        private const val SYMBOL_SAMPLE_PX = 64
    }
}
