package io.github.nitrean.stitchyaid.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.data.AppSettings
import io.github.nitrean.stitchyaid.data.ProjectStore
import io.github.nitrean.stitchyaid.ui.add.ImportController
import io.github.nitrean.stitchyaid.ui.app.AppServices
import io.github.nitrean.stitchyaid.ui.app.Backups
import io.github.nitrean.stitchyaid.ui.app.DeviceFiles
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

    val settings = AppSettings(app)
    val messages = Messages()
    val nav = Navigator(app.getSharedPreferences("navigation", Context.MODE_PRIVATE))
    val store = ProjectStore(stitchy.repository, stitchy.photos, viewModelScope)
    val photos = stitchy.photos

    private val services = AppServices(app, viewModelScope, store, nav, messages, settings, photos, DeviceFiles(app))

    val stitching = StitchingController(services)
    val editing = EditController(services)
    val backups = Backups(services, stitching)
    val importing = ImportController(services, backups)
    val pictures = PictureController(services, importing)
    val projectActions = ProjectActions(services, stitching)
    val threads = ThreadsController(services)

    init {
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
        viewModelScope.launch {
            store.load()
            reopenLastScreen()
        }
    }

    /** Reopens the app on the screen it was on last time. */
    private fun reopenLastScreen() {
        val last = nav.lastScreen ?: return
        when {
            last == "settings" -> nav.navigate(Screen.Settings())
            last == "library" -> nav.navigate(Screen.Library())
            last.startsWith("project:") -> last.removePrefix("project:").let { id -> if (store.exists(id)) nav.openProject(id) }
            last.startsWith("chart:") -> last.removePrefix("chart:").let { id -> if (store.exists(id)) { nav.openProject(id); stitching.open(id) } }
        }
    }

    /** Saves the open chart now: the app is going to the background or being updated. */
    fun saveNow() = stitching.saveNow()

    override fun onCleared() {
        stitching.saveNow()
        importing.closeScan()
        pictures.close()
        super.onCleared()
    }
}
