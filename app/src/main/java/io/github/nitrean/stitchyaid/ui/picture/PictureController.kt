package io.github.nitrean.stitchyaid.ui.picture

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.io.Draft
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.io.PictureDraft
import io.github.nitrean.stitchyaid.core.threads.ThreadUsage
import io.github.nitrean.stitchyaid.data.ImageLoader
import io.github.nitrean.stitchyaid.ui.add.ImportController
import io.github.nitrean.stitchyaid.ui.app.AppServices
import io.github.nitrean.stitchyaid.ui.app.DraftKeeper
import io.github.nitrean.stitchyaid.ui.app.LastSession
import io.github.nitrean.stitchyaid.ui.app.Screen
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Turning a photo or drawing into a pattern: opens the picture, and saves what was made from it as a project. */
class PictureController(private val s: AppServices, private val importing: ImportController) {
    var session by mutableStateOf<PictureSession?>(null)
        private set

    /** Keeps the photo and the choices saved until a pattern is made of it. */
    private var keeper: DraftKeeper? = null

    fun open() {
        close()
        session = PictureSession(s.scope)
        if (s.nav.current != Screen.Picture) s.nav.navigate(Screen.Picture)
    }

    /** The scanner was given a photo that isn't a chart. */
    fun openInsteadOfScan(image: RgbImage) {
        importing.dropScan()
        open()
        val open = session ?: return
        open.start(image, DEFAULT_TITLE)
        s.scope.launch {
            val png = withContext(Dispatchers.Default) {
                ByteArrayOutputStream().also { ImageLoader.toBitmap(image).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            }
            keepSafe(open, png)
        }
    }

    /** Saves the picture, and from then on every choice. */
    private suspend fun keepSafe(open: PictureSession, bytes: ByteArray) {
        val keep = keeperFor(open)
        if (!keep.keep(PICTURE, bytes)) return
        if (session !== open) { keep.discard(); return } // Left before it was saved.
        keeper = keep
        keep.start()
    }

    private fun keeperFor(open: PictureSession, id: String = UUID.randomUUID().toString()) = DraftKeeper(s, LastSession.Kind.PHOTO, id) {
        if (open.pictureSize.first == 0) null
        else Draft(it, 0L, picture = PictureDraft(open.title, PICTURE, open.settings, open.onlyThreads, open.step.ordinal))
    }

    /** Carries on with a photo left earlier. */
    suspend fun resume(draft: Draft) {
        val work = draft.picture ?: return
        val image = s.messages.busy("Opening your picture…") {
            val bytes = s.drafts.readFile(draft.id, work.file)
            withContext(Dispatchers.Default) { bytes?.let { runCatching { ImageLoader.decodePicture(it) }.getOrNull() } }
        }
        if (image == null) {
            s.messages.tell("Couldn't open the picture", "It could not be read any more. You can throw it away on the Patterns screen.")
            return
        }
        open()
        val open = session ?: return
        open.start(image, work.title, work.settings, work.onlyThreads, PictureStep.entries.getOrElse(work.step) { PictureStep.CROP })
        keeper = keeperFor(open, draft.id).also { it.start() }
    }

    /** Back: to Patterns when there is a photo to continue, so it's clear where it went. */
    fun leave() { if (keeper?.hasWork == true) s.nav.home() else s.nav.back() }

    /** Saves the choices as they are now: the app is going to the background. */
    fun saveNow() { keeper?.saveNow() }

    /** The screen is being left; the photo stays, to continue from Patterns. */
    fun close() {
        keeper?.close()
        keeper = null
        session?.dispose()
        session = null
    }

    fun pick(uri: Uri) {
        s.scope.launch {
            val (bytes, name) = s.files.read(uri)
            if (bytes == null) s.messages.tell("Couldn't open the picture", "This picture could not be opened. It may be too large, or it was moved.")
            else show(bytes, titleFrom(name))
        }
    }

    fun newCameraUri(): Uri = s.files.newCameraUri(PHOTO_FOR_PICTURE)

    fun noCamera() = s.messages.tell("No camera app", "This device has no camera app Needlework can use. Take the photo with another app, then use \"Choose a picture\".")

    fun photoTaken(ok: Boolean) {
        if (s.files.waitingFor != PHOTO_FOR_PICTURE) return
        s.scope.launch {
            val bytes = s.files.takeCameraPhoto(ok)
            if (bytes != null) show(bytes, DEFAULT_TITLE)
            else if (ok) s.messages.tell("Couldn't read the photo", "The photo could not be read. Please try again.")
        }
    }

    /** The app was closed while the camera was open for this screen: opens it again with the photo. False when it isn't for this screen. */
    fun recoverPhoto(): Boolean {
        if (s.files.waitingFor != PHOTO_FOR_PICTURE) return false
        open()
        photoTaken(true)
        return true
    }

    private suspend fun show(bytes: ByteArray, title: String) {
        val open = session ?: return
        val image = s.messages.busy("Opening your picture…") {
            withContext(Dispatchers.Default) { runCatching { ImageLoader.decodePicture(bytes) }.getOrNull() }
        }
        if (image == null) s.messages.tell("Couldn't read the picture", "This picture could not be read. Try a JPG or PNG picture.")
        else {
            open.start(image, title)
            keepSafe(open, bytes)
        }
    }

    /** Saves the pattern as a new project and shows its page. */
    fun create() {
        val open = session ?: return
        val pattern = open.pattern?.takeIf { !open.working && it.palette.isNotEmpty() } ?: return
        s.scope.launch {
            val named = pattern.copy(title = open.title.trim().ifBlank { DEFAULT_TITLE })
            val done = keeper
            s.nav.back() // leave this screen
            if (importing.addProject(PatternImporter.newProject(named, System.currentTimeMillis(), named.title))) done?.discard()
        }
    }

    /** The DMC numbers of the threads in the sewing box, given by thread key (see ThreadUsage.key). */
    fun boxCodes(owned: Map<String, Int>): Set<String> =
        ThreadUsage.ownedCodes(owned)

    /** Camera names like "IMG_20260412" say nothing, so those become "My picture". */
    private fun titleFrom(name: String?): String =
        PatternImporter.titleFrom(name).takeIf { t -> t.count { it.isLetter() } > t.count { it.isDigit() } } ?: DEFAULT_TITLE

    private companion object {
        const val DEFAULT_TITLE = "My picture"
        /** The picture's file name in the unfinished work. */
        const val PICTURE = "picture"
        const val PHOTO_FOR_PICTURE = "picture"
    }
}
