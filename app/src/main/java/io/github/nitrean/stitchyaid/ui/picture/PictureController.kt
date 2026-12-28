package io.github.nitrean.stitchyaid.ui.picture

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.threads.ThreadUsage
import io.github.nitrean.stitchyaid.data.ImageLoader
import io.github.nitrean.stitchyaid.ui.add.ImportController
import io.github.nitrean.stitchyaid.ui.app.AppServices
import io.github.nitrean.stitchyaid.ui.app.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Turning a photo or drawing into a pattern: opens the picture, and saves what was made from it as a project. */
class PictureController(private val s: AppServices, private val importing: ImportController) {
    var session by mutableStateOf<PictureSession?>(null)
        private set

    fun open() {
        session?.dispose()
        session = PictureSession(s.scope)
        if (s.nav.current != Screen.Picture) s.nav.navigate(Screen.Picture)
    }

    /** The scanner was given a photo that isn't a chart. */
    fun openInsteadOfScan(image: RgbImage) {
        s.nav.back() // leave the scanner
        open()
        session?.start(image, DEFAULT_TITLE)
    }

    /** The screen is being left. */
    fun close() {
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

    fun newCameraUri(): Uri = s.files.newCameraUri()

    fun noCamera() = s.messages.tell("No camera app", "This device has no camera app Needlework can use. Take the photo with another app, then use \"Choose a picture\".")

    fun photoTaken(ok: Boolean) {
        if (!s.files.waitingForCamera) return
        s.scope.launch {
            val bytes = s.files.takeCameraPhoto(ok)
            if (bytes != null) show(bytes, DEFAULT_TITLE)
            else if (ok) s.messages.tell("Couldn't read the photo", "The photo could not be read. Please try again.")
        }
    }

    private suspend fun show(bytes: ByteArray, title: String) {
        val open = session ?: return
        val image = s.messages.busy("Opening your picture…") {
            withContext(Dispatchers.Default) { runCatching { ImageLoader.decodePicture(bytes) }.getOrNull() }
        }
        if (image == null) s.messages.tell("Couldn't read the picture", "This picture could not be read. Try a JPG or PNG picture.")
        else open.start(image, title)
    }

    /** Saves the pattern as a new project and shows its page. */
    fun create() {
        val open = session ?: return
        val pattern = open.pattern?.takeIf { !open.working && it.palette.isNotEmpty() } ?: return
        s.scope.launch {
            val named = pattern.copy(title = open.title.trim().ifBlank { DEFAULT_TITLE })
            s.nav.back() // leave this screen
            importing.addProject(PatternImporter.newProject(named, System.currentTimeMillis(), named.title))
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
    }
}
