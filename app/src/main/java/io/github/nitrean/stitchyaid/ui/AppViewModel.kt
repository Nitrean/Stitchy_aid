package io.github.nitrean.stitchyaid.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.core.io.Draft
import io.github.nitrean.stitchyaid.data.ProjectStore
import io.github.nitrean.stitchyaid.ui.add.ImportController
import io.github.nitrean.stitchyaid.ui.app.AppServices
import io.github.nitrean.stitchyaid.ui.app.Backups
import io.github.nitrean.stitchyaid.ui.app.DeviceFiles
import io.github.nitrean.stitchyaid.ui.app.LastSession
import io.github.nitrean.stitchyaid.ui.app.Messages
import io.github.nitrean.stitchyaid.ui.app.Navigator
import io.github.nitrean.stitchyaid.ui.app.Screen
import io.github.nitrean.stitchyaid.ui.chart.StitchingController
import io.github.nitrean.stitchyaid.ui.edit.EditController
import io.github.nitrean.stitchyaid.ui.library.ThreadsController
import io.github.nitrean.stitchyaid.ui.picture.PictureController
import io.github.nitrean.stitchyaid.ui.project.ProjectActions
import kotlinx.coroutines.launch

/**
 * The composition root (docs/ARCHITECTURE.md, "Layers"): it makes the shared services once and
 * one controller per feature, and wires them together. It holds no feature logic itself.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val stitchy = app as StitchyApp

    val settings = stitchy.settings
    val messages = Messages()
    val nav = Navigator(app.getSharedPreferences("navigation", Context.MODE_PRIVATE))
    val store = ProjectStore(stitchy.repository, stitchy.photos, viewModelScope)
    val photos = stitchy.photos

    private val files = DeviceFiles(app)
    val drafts = stitchy.drafts

    private val services = AppServices(app, viewModelScope, store, nav, messages, settings, photos, files, drafts, stitchy.inventory, stitchy.autoBackups)

    val stitching = StitchingController(services)
    val editing = EditController(services)
    val backups = Backups(services, stitching)
    val importing = ImportController(services, backups)
    val pictures = PictureController(services, importing)
    val projectActions = ProjectActions(services, stitching)
    val threads = ThreadsController(services)

    /** Everything has been read and the first screen is there. */
    val opened: Boolean get() = services.ready.isCompleted

    init {
        store.onSaveFailed = services::tellNoRoom
        // Each screen's owner saves and closes it when it is left.
        nav.onLeaving = { screen ->
            when (screen) {
                is Screen.Chart -> stitching.close()
                is Screen.Edit -> editing.close()
                Screen.Scan -> importing.closeScan()
                Screen.Picture -> pictures.close()
                else -> Unit
            }
        }
    }

    private var opening = false

    /**
     * Reads everything and shows the first screen; called by the activity each time it is made, and done
     * once. [comingBack] is true when Android closed the app in the background and the person has come back
     * to it: they never left as far as they know, so the last screen simply opens again.
     */
    fun open(comingBack: Boolean) {
        if (opening) return
        opening = true
        viewModelScope.launch {
            store.load()
            drafts.load()
            if (!finishPhoto() && (comingBack || settings.straightBack)) reopenLastScreen()
            services.ready.complete(Unit)
            backups.tellProblem()
            backups.offerRepair()
        }
    }

    /** The camera app took a photo after Android had closed Needlework: goes on with it. False when there is none. */
    private suspend fun finishPhoto(): Boolean {
        if (!files.photoIsThere) return false
        val project = projectActions.photoFor
        return when {
            project == null -> pictures.recoverPhoto() || importing.recoverShot()
            store.exists(project) -> { nav.openProject(project); projectActions.progressPhotoTaken(true); true }
            else -> { files.takeCameraPhoto(ok = false); false } // Its pattern has been deleted.
        }
    }

    /** Reopens the app on the screen it was on last time. */
    private suspend fun reopenLastScreen() {
        val last = nav.lastScreen ?: return
        when {
            last == Navigator.IN_SESSION -> continueSession()
            last == "settings" -> nav.navigate(Screen.Settings())
            last == "library" -> nav.navigate(Screen.Library())
            last.startsWith("project:") -> last.removePrefix("project:").let { id -> if (store.exists(id)) nav.openProject(id) }
            // Written by versions before 2.2.
            last.startsWith("chart:") -> last.removePrefix("chart:").let { id -> if (store.exists(id)) { nav.openProject(id); stitching.open(id) } }
        }
    }

    /** Goes on with what was last worked on, as it was left. */
    suspend fun continueSession() {
        val session = nav.session ?: return
        when (session.kind) {
            LastSession.Kind.STITCHING -> if (store.exists(session.id)) { nav.openProject(session.id); stitching.open(session.id) }
            LastSession.Kind.FIXING -> if (store.exists(session.id)) { nav.openProject(session.id); editing.open(session.id) }
            LastSession.Kind.PHOTO, LastSession.Kind.SCAN -> drafts[session.id]?.let { continueDraft(it) }
        }
    }

    suspend fun continueDraft(draft: Draft) {
        if (draft.picture != null) pictures.resume(draft) else importing.resume(draft)
    }

    /** The same, from a button. */
    fun goOn(draft: Draft? = null) { viewModelScope.launch { if (draft != null) continueDraft(draft) else continueSession() } }

    fun throwAway(draft: Draft) { viewModelScope.launch { drafts.delete(draft.id) } }

    /** Saves everything open now: the app is going to the background or being updated. */
    fun saveNow() {
        stitching.saveNow()
        importing.saveNow()
        pictures.saveNow()
        store.saveAgain()
    }

    /** The app has gone to the background: save, and let a backup be made when one is due. */
    fun left() {
        saveNow()
        stitchy.autoBackups.askForOne()
    }

    override fun onCleared() {
        stitching.saveNow()
        importing.closeScan()
        pictures.close()
        super.onCleared()
    }
}
