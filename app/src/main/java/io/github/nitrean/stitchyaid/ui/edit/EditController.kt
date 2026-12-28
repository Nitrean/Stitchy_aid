package io.github.nitrean.stitchyaid.ui.edit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.edit.PatternEditor
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.ui.app.AppServices
import io.github.nitrean.stitchyaid.ui.app.LastSession
import io.github.nitrean.stitchyaid.ui.app.Screen
import io.github.nitrean.stitchyaid.ui.chart.ChartSession

/** Fix or recolour: the open [session], each change saved at once, with Undo. */
class EditController(private val s: AppServices) {
    private val app get() = s.app
    private val scope get() = s.scope
    private val store get() = s.store
    private val nav get() = s.nav
    private val messages get() = s.messages
    private val settings get() = s.settings
    private val photos get() = s.photos

    var session by mutableStateOf<EditSession?>(null)
        private set

    /** Fix or recolour is being left; every change is already saved. */
    fun close() { session = null }

    // ---- Fix or recolour -----------------------------------------------------

    fun open(id: String) {
        val p = store[id] ?: return
        if (nav.current is Screen.Chart) nav.back()
        session = EditSession(p)
        nav.navigate(Screen.Edit(id))
        nav.working(LastSession.Kind.FIXING, id)
    }

    /** Makes one change to the pattern being fixed, saves it, and remembers it for Undo. */
    fun change(change: (Project, Long) -> Project) {
        val e = session ?: return
        val before = e.project
        val after = change(before, System.currentTimeMillis())
        if (after === before) return
        e.undo.addLast(before)
        while (e.undo.size > 50) e.undo.removeFirst()
        e.canUndo = true
        setEdited(e, after)
    }

    fun undo() {
        val e = session ?: return
        val before = e.undo.removeLastOrNull() ?: return
        e.canUndo = e.undo.isNotEmpty()
        // Taking a change back is a change too, so an older backup doesn't bring it in again.
        val now = System.currentTimeMillis()
        setEdited(e, before.copy(updatedAt = now, editedAt = now))
    }

    private fun setEdited(e: EditSession, p: Project) {
        e.project = p
        e.chart = EditSession.display(p)
        if (e.colour >= p.pattern.palette.size) e.colour = p.pattern.palette.lastIndex
        store.put(p)
    }

    /** A tap on the chart while fixing: paint, clear, pick a colour, or pick a row or column. */
    fun tap(fx: Float, fy: Float) {
        val e = session ?: return
        val pat = e.project.pattern
        val x = kotlin.math.floor(fx).toInt()
        val y = kotlin.math.floor(fy).toInt()
        if (!pat.inBounds(x, y)) return
        val cell = pat.index(x, y)
        when (e.tool) {
            EditTool.MOVE -> Unit
            EditTool.PAINT -> if (e.colour >= 0) change { p, now -> PatternEditor.paint(p, listOf(cell), e.colour, now) }
            EditTool.ERASE -> change { p, now -> PatternEditor.paint(p, listOf(cell), Pattern.EMPTY, now) }
            EditTool.PICK -> {
                val c = pat.cells[cell]
                if (c >= 0) { e.colour = c; e.tool = EditTool.PAINT }
            }
            EditTool.REMOVE_ROW, EditTool.ADD_ROW -> e.confirm = e.tool to y
            EditTool.REMOVE_COLUMN, EditTool.ADD_COLUMN -> e.confirm = e.tool to x
        }
    }

    /** A swipe while painting or clearing: all the squares along it, as one step. */
    fun swipe(cells: IntArray) {
        val e = session ?: return
        val color = when (e.tool) {
            EditTool.PAINT -> e.colour.takeIf { it >= 0 } ?: return
            EditTool.ERASE -> Pattern.EMPTY
            else -> return
        }
        change { p, now -> PatternEditor.paint(p, cells.toList(), color, now) }
    }

    /** "Yes" to removing or adding the row or column that was tapped. */
    fun confirm() {
        val e = session ?: return
        val (tool, n) = e.confirm ?: return
        e.confirm = null
        val E = PatternEditor
        change { p, now ->
            when (tool) {
                EditTool.REMOVE_ROW -> E.removeRows(p, n, n, now)
                EditTool.REMOVE_COLUMN -> E.removeColumns(p, n, n, now)
                EditTool.ADD_ROW -> E.insertRow(p, n, now)
                EditTool.ADD_COLUMN -> E.insertColumn(p, n, now)
                else -> p
            }
        }
    }

}

/** What a tap on the chart does while fixing a pattern. */
enum class EditTool(val label: String) {
    MOVE("Move"),
    PAINT("Paint"),
    ERASE("Clear"),
    PICK("Pick colour"),
    REMOVE_ROW("Remove a row"),
    REMOVE_COLUMN("Remove a column"),
    ADD_ROW("Add a row"),
    ADD_COLUMN("Add a column"),
}

/** Fixing one pattern: every change is saved at once, and Undo takes it back. */
class EditSession(project: Project) {
    var project by mutableStateOf(project)
        internal set
    /** What the chart shows: the pattern as printed, without progress, so every symbol can be seen. */
    var chart by mutableStateOf(display(project))
        internal set
    internal val undo = ArrayDeque<Project>()
    var canUndo by mutableStateOf(false)
        internal set
    var tool by mutableStateOf(EditTool.MOVE)
    /** The colour painted with, by palette index. */
    var colour by mutableIntStateOf(if (project.pattern.palette.isEmpty()) -1 else 0)
    /** A row or column change waiting for "yes": the tool and the row or column number. */
    var confirm by mutableStateOf<Pair<EditTool, Int>?>(null)

    companion object {
        fun display(p: Project) = ChartSession(p.copy(doneCells = LongArray(0), doneBackstitches = LongArray(0), donePartials = LongArray(0), doneKnots = LongArray(0), recentCells = emptyList()))
            .also { it.showPlan = false; it.showWelcome = false; it.showParking = false }
    }
}


