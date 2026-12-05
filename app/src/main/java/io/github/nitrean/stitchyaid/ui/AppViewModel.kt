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
import io.github.nitrean.stitchyaid.data.ImageLoader
import io.github.nitrean.stitchyaid.data.ThreadInventory
import io.github.nitrean.stitchyaid.ui.picture.PictureSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The screens of the app. The back stack always starts with [Home]. */
sealed interface Screen {
    data object Home : Screen
    /** Add a pattern: any file (the app works out what it is), a picture, or a demo. */
    data object AddNew : Screen
    /** The stitching view (called the Stitcher in the app). */
    data class Chart(val projectId: String) : Screen
    /** Thread library: all projects, or one when [projectId] is set. */
    data class Library(val projectId: String? = null) : Screen
    data object Picture : Screen
    data object Finished : Screen
    data object Bin : Screen
}

/** How a tap on the chart marks stitches. */
enum class MarkMode(val label: String) { ONE("One stitch"), AREA("Whole patch") }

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

    var markMode by mutableStateOf(MarkMode.ONE)

    /** The side panel can be folded away so the chart gets the whole width. */
    var panelOpen by mutableStateOf(true)

    /** Full screen: no title bar and no panel, only the chart. */
    var fullScreen by mutableStateOf(false)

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

    var picture by mutableStateOf<PictureSession?>(null)
        private set

    private val inventory = ThreadInventory(app)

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
                last == "library" -> navigate(Screen.Library())
                last != null && last.startsWith("chart:") -> {
                    val id = last.removePrefix("chart:")
                    if (projects.any { it.id == id && it.deletedAt == null }) openChart(id)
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
    fun openAdd() = navigate(Screen.AddNew)
    fun openFinished() = navigate(Screen.Finished)

    /** The pattern scanner arrives in the next step; until then its button stays hidden. */
    val scannerAvailable: Boolean get() = false
    fun openScanner() = Unit
    fun openLibrary(projectId: String? = null) = navigate(Screen.Library(projectId))

    private fun leaving(screen: Screen) {
        if (screen is Screen.Chart) {
            saveNow()
            chart = null
        }
        if (screen is Screen.Picture) {
            picture?.dispose()
            picture = null
        }
    }

    private fun rememberScreen(screen: Screen) {
        val value = when (screen) {
            Screen.Home, Screen.AddNew, Screen.Picture, Screen.Finished -> "home"
            Screen.Bin -> "bin"
            is Screen.Library -> "library"
            is Screen.Chart -> "chart:${screen.projectId}"
        }
        prefs.edit().putString(KEY_SCREEN, value).apply()
    }

    fun openChart(id: String) {
        val project = projects.firstOrNull { it.id == id } ?: return
        if (current is Screen.Chart) back()
        chart = ChartSession(project)
        navigate(Screen.Chart(id))
    }

    // ---- Import -----------------------------------------------------------

    fun importFile(uri: Uri) {
        viewModelScope.launch {
            busyText = "Opening your pattern…"
            try {
                val ctx = getApplication<Application>()
                val (bytes, name) = withContext(Dispatchers.IO) {
                    val name = runCatching {
                        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getString(0) else null
                        }
                    }.getOrNull() ?: uri.lastPathSegment
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { input ->
                        val data = input.readBytes()
                        if (data.size > MAX_FILE_BYTES) null else data
                    }
                    bytes to name
                }
                if (bytes == null) {
                    notice = Notice("Couldn't open the file", "This file could not be opened. It may be too large, or it was moved.")
                    return@launch
                }
                when (val result = withContext(Dispatchers.Default) { PatternImporter.import(bytes, name) }) {
                    is ImportResult.Success -> {
                        repo.save(result.project)
                        projects = projects + result.project
                        if (current is Screen.AddNew) back()
                        openChart(result.project.id)
                    }
                    is ImportResult.OpenInPictureEditor -> openPicture(bytes, name, result.kind)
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

    /** Adds one of the patterns that come with the app and opens it. */
    fun addDemo(id: String) {
        val demo = io.github.nitrean.stitchyaid.core.demo.DemoPatterns.find(id) ?: return
        viewModelScope.launch {
            val project = PatternImporter.newProject(demo.pattern, System.currentTimeMillis(), demo.title)
            repo.save(project)
            projects = projects + project
            if (current is Screen.AddNew) back()
            openChart(project.id)
        }
    }

    // ---- Picture to pattern -------------------------------------------------

    private suspend fun openPicture(bytes: ByteArray, name: String?, kind: FileKind) {
        val session = PictureSession(PatternImporter.titleFrom(name), viewModelScope)
        if (kind == FileKind.PDF) {
            busyText = "Opening the PDF…"
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val pages = ImageLoader.PdfPages(getApplication<Application>(), bytes)
                    val thumbs = (0 until minOf(pages.count, MAX_PDF_PAGES)).map { pages.render(it, 360) }
                    withContext(Dispatchers.Main) { session.setPdf(pages, thumbs) }
                }.isSuccess
            }
            if (!ok) {
                notice = Notice("Couldn't open the PDF", "This PDF could not be opened. It may be protected with a password, or damaged.")
                return
            }
        } else {
            busyText = "Opening the picture…"
            val img = withContext(Dispatchers.Default) { runCatching { ImageLoader.decodePicture(bytes) }.getOrNull() }
            if (img == null) {
                notice = Notice("Couldn't open the picture", "This picture could not be read. Try a JPG or PNG picture.")
                return
            }
            session.setPicture(img)
        }
        picture?.dispose()
        picture = session
        if (current is Screen.AddNew) back()
        navigate(Screen.Picture)
    }

    /** The person picked a page of the PDF to turn into a pattern. */
    fun pickPdfPage(index: Int) {
        val session = picture ?: return
        val pdf = session.pdf ?: return
        viewModelScope.launch {
            busyText = "Opening the page…"
            try {
                val img = withContext(Dispatchers.IO) { runCatching { pdf.renderForEditor(index) }.getOrNull() }
                if (img == null) {
                    notice = Notice("Couldn't open the page", "This page could not be shown. Try another page.")
                } else {
                    session.closePdf()
                    session.setPicture(img)
                }
            } finally {
                busyText = null
            }
        }
    }

    /** Saves the pattern made from the picture as a new project and opens it in the Stitcher. */
    fun createFromPicture() {
        val session = picture ?: return
        val generated = session.result ?: return
        viewModelScope.launch {
            val project = PatternImporter.newProject(generated.pattern, System.currentTimeMillis(), session.title)
            repo.save(project)
            projects = projects + project
            back() // leave the editor
            openChart(project.id)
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

    fun toggleCell(cell: Int) {
        val c = chart ?: return
        val color = c.project.pattern.cells.getOrElse(cell) { -1 }
        // While one colour is picked, only that colour can be marked, so a slip of the finger can't mark another.
        if (c.highlight >= 0 && color != c.highlight) return
        val changedAny = when (c.markMode) {
            MarkMode.ONE -> c.tracker.toggle(cell)
            MarkMode.AREA -> c.tracker.mark(c.tracker.sameColorArea(cell), !c.tracker.isDone(cell))
        }
        if (changedAny) changed(c)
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
        val updated = c.tracker.writeTo(c.project.copy(view = c.view), System.currentTimeMillis())
        c.project = updated
        projects = projects.map { if (it.id == updated.id) updated else it }
        viewModelScope.launch(NonCancellable) { repo.save(updated) }
    }

    override fun onCleared() {
        saveNow()
        picture?.dispose()
        super.onCleared()
    }

    companion object {
        private const val KEY_SCREEN = "screen"
        private const val SAVE_DELAY_MS = 800L
        private const val MAX_FILE_BYTES = 60 * 1024 * 1024
        private const val MAX_PDF_PAGES = 60
    }
}
