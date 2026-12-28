package io.github.nitrean.stitchyaid.ui.project

import android.net.Uri
import io.github.nitrean.stitchyaid.core.model.GoalPeriod
import io.github.nitrean.stitchyaid.core.model.ProgressPhoto
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.ui.app.AppServices
import io.github.nitrean.stitchyaid.ui.app.Notice
import io.github.nitrean.stitchyaid.ui.chart.StitchingController
import java.io.IOException
import kotlinx.coroutines.launch

/** What can be done to a pattern from its page: its goal, progress photos, and deleting it. */
class ProjectActions(private val s: AppServices, private val stitching: StitchingController) {
    private val app get() = s.app
    private val scope get() = s.scope
    private val store get() = s.store
    private val nav get() = s.nav
    private val messages get() = s.messages
    private val settings get() = s.settings
    private val photos get() = s.photos
    private val files get() = s.files

    /** The number of stitches the stitcher wants to do each day, week or month on project [id]; 0 for none. */
    fun setDailyGoal(id: String, goal: Int) {
        changeProject(id) { it.copy(dailyGoal = goal.coerceIn(0, 999_999), updatedAt = System.currentTimeMillis()) }
    }

    /** Whether the goal counts per day, per week or per month. */
    fun setGoalPeriod(id: String, period: GoalPeriod) {
        changeProject(id) { it.copy(goalPeriod = period, updatedAt = System.currentTimeMillis()) }
    }

    // ---- Deleting ----------------------------------------------------------

    /** Deletes a pattern and its progress for good, after the person said yes. */
    fun deletePattern(id: String) {
        if (stitching.isOpen(id)) stitching.discard()
        nav.home()
        store.delete(id)
    }

    // ---- Progress photos ----------------------------------------------------

    /** A file for the camera app to save a progress photo of [projectId] in. */
    fun newProgressPhotoUri(projectId: String): Uri = files.newCameraUri(PHOTO_OF + projectId)

    /** The project that is waiting for the camera app's photo, or null. */
    val photoFor: String? get() = files.waitingFor?.takeIf { it.startsWith(PHOTO_OF) }?.removePrefix(PHOTO_OF)

    fun progressPhotoTaken(ok: Boolean) {
        val id = photoFor ?: return
        scope.launch {
            val bytes = files.takeCameraPhoto(ok)
            if (bytes != null) addPhotoBytes(id, bytes)
        }
    }

    fun addProgressPhotos(projectId: String, uris: List<Uri>) {
        scope.launch {
            for (uri in uris.take(10)) {
                val (bytes, _) = files.read(uri)
                if (bytes != null) addPhotoBytes(projectId, bytes)
            }
        }
    }

    private suspend fun addPhotoBytes(projectId: String, bytes: ByteArray) {
        messages.busyText = "Saving the photo…"
        try {
            val now = System.currentTimeMillis()
            val name = photos.add(projectId, bytes, now)
            if (name == null) {
                messages.notice = Notice("Couldn't read the photo", "This picture could not be read. Try a JPG or PNG picture.")
                return
            }
            changeProject(projectId) { it.copy(photos = it.photos + ProgressPhoto(name, now), updatedAt = now) }
        } catch (e: IOException) {
            s.tellNoRoom()
        } finally {
            messages.busyText = null
        }
    }

    fun deletePhoto(projectId: String, photo: ProgressPhoto) {
        scope.launch { photos.delete(projectId, photo.file) }
        changeProject(projectId) { it.copy(photos = it.photos.filterNot { p -> p.file == photo.file }, updatedAt = System.currentTimeMillis()) }
    }

    /** Changes a project that may also be open in the Stitcher, keeping both copies the same. */
    private fun changeProject(id: String, change: (Project) -> Project) {
        if (stitching.isOpen(id)) stitching.changeOpenProject(change) else store.update(id, change)
    }

    private companion object {
        /** Before the project's id, as what a camera photo is for. */
        const val PHOTO_OF = "project:"
    }
}
