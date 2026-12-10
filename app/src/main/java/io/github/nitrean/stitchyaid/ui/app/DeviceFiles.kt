package io.github.nitrean.stitchyaid.ui.app

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Files that come from outside the app: a file the person picked, and the photo the camera app
 * saves. One place, so every feature reads them the same way and with the same size limit.
 */
class DeviceFiles(private val app: Application) {
    private var cameraFile: File? = null

    /** Reads a file the person picked. Null bytes when it's missing or too large. */
    suspend fun read(uri: Uri): Pair<ByteArray?, String?> = withContext(Dispatchers.IO) {
        val name = runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        val bytes = runCatching {
            app.contentResolver.openInputStream(uri)?.use { input ->
                val data = input.readBytes()
                if (data.size > MAX_FILE_BYTES) null else data
            }
        }.getOrNull()
        bytes to name
    }

    /** A file for the camera app to save the next photo in. */
    fun newCameraUri(): Uri {
        val dir = File(app.cacheDir, "scans").apply { mkdirs() }
        val file = File(dir, "photo-${System.currentTimeMillis()}.jpg")
        cameraFile = file
        return FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
    }

    /** The photo the camera app took, or null when it was cancelled or can't be read. The file is then deleted. */
    suspend fun takeCameraPhoto(ok: Boolean): ByteArray? {
        val file = cameraFile ?: return null
        cameraFile = null
        return withContext(Dispatchers.IO) {
            val bytes = if (ok) runCatching { file.readBytes() }.getOrNull() else null
            file.delete()
            bytes
        }
    }

    /** Whether a camera photo is waiting to be taken. */
    val waitingForCamera: Boolean get() = cameraFile != null

    companion object {
        /** Pattern files and pictures larger than this are refused. */
        const val MAX_FILE_BYTES = 60 * 1024 * 1024
    }
}
