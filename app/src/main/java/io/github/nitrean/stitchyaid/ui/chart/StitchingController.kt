package io.github.nitrean.stitchyaid.ui.chart

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.model.ChartNote
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.model.ViewState
import io.github.nitrean.stitchyaid.core.plan.AreaColour
import io.github.nitrean.stitchyaid.core.plan.ParkSpot
import io.github.nitrean.stitchyaid.core.plan.Parking
import io.github.nitrean.stitchyaid.core.plan.PlanSettings
import io.github.nitrean.stitchyaid.core.plan.PlanStep
import io.github.nitrean.stitchyaid.core.plan.StartPoint
import io.github.nitrean.stitchyaid.core.plan.StitchPlanner
import io.github.nitrean.stitchyaid.core.progress.CellSet
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.Milestones
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.progress.StitchFilter
import io.github.nitrean.stitchyaid.core.progress.StitchHits
import io.github.nitrean.stitchyaid.core.progress.StitchKind
import io.github.nitrean.stitchyaid.core.threads.ThreadNeed
import io.github.nitrean.stitchyaid.core.threads.ThreadUsage
import io.github.nitrean.stitchyaid.ui.app.AppServices
import io.github.nitrean.stitchyaid.ui.app.LastSession
import io.github.nitrean.stitchyaid.ui.app.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Stitcher: the open chart ([session]), marking stitches, the stitching plan, the timer, notes
 * on the chart, and saving progress. Everything here works on [session]; [save] writes it back to the
 * project store (docs/ARCHITECTURE.md, rule S1).
 */
class StitchingController(private val s: AppServices) {
    private val app get() = s.app
    private val scope get() = s.scope
    private val store get() = s.store
    private val nav get() = s.nav
    private val messages get() = s.messages
    private val settings get() = s.settings
    private val photos get() = s.photos

    var session by mutableStateOf<ChartSession?>(null)
        private set
    private var saveJob: Job? = null
    private var dirty = false

    fun open(id: String) {
        val project = store[id] ?: return
        if (nav.current is Screen.Chart) nav.back()
        session = ChartSession(project).also { c ->
            c.showStartGuide = settings.askHowToStart && !project.plan.confirmed && c.tracker.doneStitches == 0
            if (c.showStartGuide || !settings.showWelcome) c.showWelcome = false
            c.showPlan = settings.showGuide
            c.showParking = settings.showParking
        }
        nav.navigate(Screen.Chart(id))
        nav.working(LastSession.Kind.STITCHING, id)
    }

    // ---- Stitching --------------------------------------------------------

    /**
     * A tap on the chart at ([fx], [fy]) in squares. Picks the backstitch line, part stitch or full
     * stitch under the finger; tools such as "pick the start" only need the square.
     */
    fun tap(fx: Float, fy: Float, reach: Float): Boolean {
        val c = session ?: return false
        val p = c.project.pattern
        val x = kotlin.math.floor(fx).toInt()
        val y = kotlin.math.floor(fy).toInt()
        touched(c)
        if (c.usingTool) {
            if (p.inBounds(x, y)) toggleCell(p.index(x, y))
            return false
        }
        val hit = StitchHits.at(p, fx, fy, reach, c.highlight, c.visibleTypes) ?: return false
        if (hit.kind == StitchKind.FULL) return toggleCell(hit.index)
        if (!c.tracker.toggle(hit)) return false
        changed(c)
        return true
    }

    /**
     * A long press on a stitch shows that colour on its own, the way stitchers pick a symbol on the
     * chart: its stitches stand out, everything else fades. A long press on the same colour shows all again.
     */
    fun longPress(fx: Float, fy: Float): Boolean {
        val c = session ?: return false
        touched(c)
        val hit = StitchHits.at(c.project.pattern, fx, fy, 0.2f) ?: return false
        c.highlight = if (c.highlight == hit.color) -1 else hit.color
        return true
    }

    /** A swipe went over [cells]: mark them all (or unmark them, if the first was done) as one step. */
    fun swipeCells(cells: IntArray): Boolean {
        val c = session ?: return false
        touched(c)
        if (cells.isEmpty() || c.usingTool) return false
        val p = c.project.pattern
        val types = c.visibleTypes
        if (types != setOf(StitchFilter.FULL)) {
            // Mark every shown stitch along the swipe: full, part and backstitch, as one step.
            val hits = StitchHits.inCells(p, cells.toList(), types, c.highlight)
            val first = hits.firstOrNull() ?: return false
            if (!c.tracker.markHits(hits, !c.tracker.isDone(first))) return false
            changed(c)
            return true
        }
        val keep = cells.filter { i -> val col = p.cells.getOrElse(i) { -1 }; col >= 0 && (c.highlight < 0 || col == c.highlight) }
        val firstFilled = keep.firstOrNull() ?: return false
        if (!c.tracker.mark(keep.toIntArray(), !c.tracker.isDone(firstFilled))) return false
        changed(c)
        return true
    }

    fun toggleCell(cell: Int): Boolean {
        val c = session ?: return false
        val w = c.project.pattern.width
        if (c.placingNote) {
            c.placingNote = false
            c.noteCell = cell
            return false
        }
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
        val c = session ?: return
        c.planSettings = settings
        dirty = true
        scheduleSave()
    }

    /** Starts marking the working area: the next two taps are its corners. */
    fun startAreaSelection() {
        val c = session ?: return
        c.pickingStart = false
        c.areaCorner = -1
        c.selectingArea = true
    }

    /** While marking the area: use the row, column or 10 × 10 block of the first square tapped. */
    fun areaPreset(kind: String) {
        val c = session ?: return
        val p = c.project.pattern
        val cell = c.areaCorner.takeIf { it >= 0 } ?: (c.tracker.recentCells.lastOrNull() ?: p.index(p.width / 2, p.height / 2))
        val area = when (kind) {
            "row" -> Parking.rowAt(p, cell)
            "column" -> Parking.columnAt(p, cell)
            else -> Parking.blockAt(p, cell)
        }
        c.selectingArea = false
        c.areaCorner = -1
        updatePlan(c.planSettings.copy(area = area, focus = null, skipped = emptyList(), confirmed = true))
    }

    /** Moves the working area to the next one of the same size: to the right, then down. */
    fun nextArea() {
        val c = session ?: return
        val area = c.planSettings.area ?: return
        val next = Parking.nextArea(c.project.pattern, area) ?: return
        updatePlan(c.planSettings.copy(area = next, focus = null, skipped = emptyList()))
    }

    fun cancelTool() {
        val c = session ?: return
        c.pickingStart = false
        c.selectingArea = false
        c.placingNote = false
        c.areaCorner = -1
        c.version++
    }

    fun clearArea() {
        val c = session ?: return
        updatePlan(c.planSettings.copy(area = null, focus = null, skipped = emptyList()))
    }

    /** The stitcher picked how to work and where to start: remember the way of working for new patterns too. */
    fun confirmStart(settingsChosen: PlanSettings) {
        val c = session ?: return
        updatePlan(settingsChosen.copy(confirmed = true, focus = null, skipped = emptyList()))
        settings.changeDefaultStrategy(settingsChosen.strategy)
        c.showStartGuide = false
    }

    /** "Later": move the current step to the end of the plan. */
    fun skipStep(key: String) {
        val c = session ?: return
        val s = c.planSettings
        updatePlan(s.copy(skipped = (s.skipped - key) + key, focus = if (s.focus == key) null else s.focus))
    }

    /** "Do this next" from the plan list. */
    fun focusStep(key: String) {
        val c = session ?: return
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
            val set = CellSet(done)
            StitchPlanner.plan(pattern, { it in set }, settings, last, colour)
        }
        c.plan = steps
        c.planReady = true
        val snapshot = c.tracker.writeTo(c.project, c.project.updatedAt)
        c.threadNeeds = withContext(Dispatchers.Default) { ThreadUsage.forProject(snapshot) }
        val area = settings.area
        if (settings.hasArea && area != null) {
            val (spots, colours) = withContext(Dispatchers.Default) {
                val set = CellSet(done)
                Parking.spots(pattern, area) { it in set } to
                    Parking.coloursIn(pattern, area) { it in set }
            }
            c.parking = spots
            c.areaColours = colours
        } else {
            c.parking = emptyList()
            c.areaColours = emptyList()
        }
    }

    fun setRotation(degrees: Float) {
        val c = session ?: return
        touched(c)
        c.rotation = ((degrees % 360f) + 360f) % 360f
        c.view = c.view.copy(rotation = c.rotation)
        dirty = true
        scheduleSave()
    }

    fun undo() {
        val c = session ?: return
        touched(c)
        if (c.tracker.undo()) changed(c)
    }

    fun updateView(view: ViewState) {
        val c = session ?: return
        touched(c)
        c.view = view.copy(rotation = c.rotation)
        dirty = true
        scheduleSave()
    }

    private fun changed(c: ChartSession) {
        c.version++
        cheerIfDone(c)
        c.showWelcome = false
        dirty = true
        scheduleSave()
    }

    /** A big "Well done" when the last stitch of the pattern is marked, a small one when a colour is finished. */
    private fun cheerIfDone(c: ChartSession) {
        val now = Milestones.state(c.tracker)
        when (val e = Milestones.after(c.milestones, now)) {
            Milestones.Event.PatternFinished -> c.cheer = Cheer(true, c.project.pattern.title)
            is Milestones.Event.ColourFinished -> c.pattern(e.color)?.let { c.cheer = Cheer(false, it) }
            null -> Unit
        }
        c.milestones = now
    }

    private fun ChartSession.pattern(color: Int): String? = project.pattern.palette.getOrNull(color)?.let { "${it.thread.label} finished ✓" }

    // ---- Stitching timer ------------------------------------------------------

    /** The app came to the front or went away: the timer only runs while the Stitcher is on screen. */
    fun setForeground(visible: Boolean) {
        foreground = visible
        session?.let { if (visible) touched(it) }
    }

    private var foreground = true

    private fun touched(c: ChartSession) {
        c.lastTouch = System.currentTimeMillis()
        c.timerIdle = false
    }

    /** Called once a second while the Stitcher is open. */
    fun tickTimer() {
        val c = session ?: return
        if (!foreground || !c.timerOn) return
        if (System.currentTimeMillis() - c.lastTouch > TIMER_IDLE_MS) {
            c.timerIdle = true
            return
        }
        c.seconds++
        c.unsavedSeconds++
        if (c.unsavedSeconds >= 60) {
            dirty = true
            scheduleSave()
        }
    }

    fun toggleTimer() {
        val c = session ?: return
        c.timerOn = !c.timerOn
        touched(c)
    }

    // ---- Notes on the chart -------------------------------------------------

    /** The next tap on the chart picks the square for a new note. */
    fun startNote() {
        val c = session ?: return
        c.pickingStart = false
        c.selectingArea = false
        c.areaCorner = -1
        c.placingNote = true
    }

    /** Saves the note for [cell] (an empty text removes it). */
    fun saveNote(cell: Int, text: String) {
        val c = session ?: return
        val w = c.project.pattern.width
        val x = cell % w
        val y = cell / w
        val others = c.project.chartNotes.filterNot { it.x == x && it.y == y }
        val notes = if (text.isBlank()) others else others + ChartNote(x, y, text.trim(), System.currentTimeMillis())
        c.project = c.project.copy(chartNotes = notes)
        c.noteCell = -1
        c.version++
        dirty = true
        scheduleSave()
    }

    fun deleteNote(note: ChartNote) {
        val c = session ?: return
        saveNote(c.project.pattern.index(note.x, note.y), "")
    }

    /** Saves shortly after the last change, so there is never a Save button to forget. */
    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DELAY_MS)
            saveNow()
        }
    }

    fun saveNow(flushTime: Boolean = false) {
        val c = session ?: return
        val view = c.view.copy(highlight = c.highlight, hiddenTypes = StitchFilter.entries.filter { it !in c.visibleTypes })
        if (!dirty && view == c.project.view) return
        dirty = false
        val now = System.currentTimeMillis()
        val today = History.today(now)
        // Whole minutes of stitching time go into the history; the rest waits (or is rounded when leaving).
        val minutes = if (flushTime) (c.unsavedSeconds + 30) / 60 else c.unsavedSeconds / 60
        c.unsavedSeconds = if (flushTime) 0 else c.unsavedSeconds - minutes * 60
        val written = c.tracker.writeTo(c.project.copy(view = view, plan = c.planSettings), now)
        val finished = c.tracker.everythingDone
        val updated = written.copy(
            history = History.record(written.history, today, c.tracker.doneStitches, minutes),
            finishedAt = if (finished) (c.project.finishedAt ?: now) else null,
        )
        c.project = updated
        store.put(updated)
    }

    /** The Stitcher is being left: save everything, time included, and close the chart. */
    fun close() {
        session?.let { if (it.unsavedSeconds >= 30) dirty = true }
        saveNow(flushTime = true)
        session = null
    }

    /** Closes the chart without saving: its pattern is being deleted. */
    fun discard() {
        saveJob?.cancel()
        dirty = false
        session = null
    }

    /** True when project [id] is open in the Stitcher. */
    fun isOpen(id: String): Boolean = session?.project?.id == id

    /** Changes the open project (photos, say) and saves it with the progress, so both copies stay the same. */
    fun changeOpenProject(change: (Project) -> Project) {
        val c = session ?: return
        c.project = change(c.project)
        dirty = true
        saveNow()
    }

    companion object {
        private const val SAVE_DELAY_MS = 800L
        /** The timer stops by itself after this long without a touch (the stitcher has gone away). */
        private const val TIMER_IDLE_MS = 20 * 60 * 1000L
    }
}

/** A celebration: the whole pattern finished, or one colour. */
data class Cheer(val whole: Boolean, val text: String)

/** An open chart: the project plus its progress and what the screen is showing. */
class ChartSession(project: Project) {
    var project: Project = project
        internal set
    val tracker = ProgressTracker(project)

    /** Goes up by one on every change, so the chart redraws. */
    var version by mutableIntStateOf(0)
        internal set

    /** Palette index of the colour shown on its own, or -1 for all colours. */
    var highlight by mutableIntStateOf(
        // As it was left, unless that colour has been finished or taken out of the pattern since.
        project.view.highlight.takeIf { c -> c in project.pattern.palette.indices && !tracker.colorProgress(c).isFinished } ?: -1,
    )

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
    /** False until the plan has been worked out once, so an empty plan isn't mistaken for "all done". */
    var planReady by mutableStateOf(false)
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
    var parking by mutableStateOf<List<ParkSpot>>(emptyList())
        internal set
    /** Threads used in the working area, with how many stitches each has left there. */
    var areaColours by mutableStateOf<List<AreaColour>>(emptyList())
        internal set
    var showParking by mutableStateOf(true)

    /** The stitch types shown on the chart; the others are hidden and can't be marked. */
    var visibleTypes by mutableStateOf(
        (StitchFilter.EVERY - project.view.hiddenTypes.toSet()).takeIf { shown -> StitchFilter.presentIn(project.pattern).any { it in shown } } ?: StitchFilter.EVERY,
    )

    /** "Well done" for a finished pattern (big) or a finished colour (small), or null. */
    var cheer by mutableStateOf<Cheer?>(null)
    /** What was finished before the last change, to know when to say "Well done". */
    internal var milestones = Milestones.state(tracker)

    /** Hide colours that are finished from the colour list. */
    var hideFinished by mutableStateOf(false)

    /** Skeins per colour for what's left (the Threads screen's figures), worked out with the plan. */
    var threadNeeds by mutableStateOf<List<ThreadNeed>>(emptyList())
        internal set

    /** Stitches already done when the chart was opened, to show "this session". */
    val startDone: Int = tracker.doneStitches

    /** The stitching timer: on unless paused; [seconds] counts this time at the chart. */
    var timerOn by mutableStateOf(true)
    var seconds by mutableIntStateOf(0)
        internal set
    /** The timer stopped by itself after a long time without a touch; any touch starts it again. */
    var timerIdle by mutableStateOf(false)
        internal set
    internal var lastTouch: Long = System.currentTimeMillis()
    /** Timed seconds not yet added to the project's history. */
    internal var unsavedSeconds: Int = 0

    /** The next tap on the chart pins a note to that square. */
    var placingNote by mutableStateOf(false)
    /** The square a note is being written for, or -1. */
    var noteCell by mutableIntStateOf(-1)

    /** True while any "tap the chart" tool is waiting for a tap. */
    val usingTool: Boolean get() = pickingStart || selectingArea || placingNote
}

