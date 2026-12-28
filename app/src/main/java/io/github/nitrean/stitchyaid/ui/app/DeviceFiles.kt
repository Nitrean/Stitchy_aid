package io.github.nitrean.stitchyaid.ui.app

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Files that come from outside the app: a file the person picked, and the photo the camera app
 * saves. One place, so every feature reads them the same way and with the same size limit.
 */
class DeviceFiles(private val app: Application) {
    /** The photo asked for is remembered on the device: Android may close Needlework while the camera is open. */
    private val prefs = app.getSharedPreferences("camera", Context.MODE_PRIVATE)

    /** Reads a file the person picked. Null bytes when it's missing or too large. */
    suspend fun read(uri: Uri): Pair<ByteArray?, String?> = withContext(Dispatchers.IO) {
        val name = runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        val bytes = runCatching { open(uri).use { readUpTo(it, MAX_FILE_BYTES) } }.getOrNull()
        bytes to name
    }

    /** The file as a stream from its start, however large it is. */
    fun open(uri: Uri): InputStream = app.contentResolver.openInputStream(uri) ?: throw IOException("Can't open $uri")

    /** The first bytes of a file, enough to see what it is; empty when it can't be opened. */
    suspend fun start(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        runCatching {
            open(uri).use { input ->
                val buf = ByteArray(256)
                var n = 0
                while (n < buf.size) { val more = input.read(buf, n, buf.size - n); if (more < 0) break; n += more }
                buf.copyOf(n)
            }
        }.getOrDefault(ByteArray(0))
    }

    /** Null when there is more than [limit]. */
    private fun readUpTo(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) return out.toByteArray()
            out.write(buf, 0, n)
            if (out.size() > limit) return null
        }
    }

    /** A file for the camera app to save the next photo in. [purpose] says what the photo is for (see [waitingFor]). */
    fun newCameraUri(purpose: String): Uri {
        val dir = File(app.filesDir, "camera").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val file = File(dir, "photo-${System.currentTimeMillis()}.jpg")
        prefs.edit().putString(FILE, file.path).putString(PURPOSE, purpose).commit()
        return FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
    }

    /** The photo the camera app took, or null when it was cancelled or can't be read. The file is then deleted. */
    suspend fun takeCameraPhoto(ok: Boolean): ByteArray? {
        val file = File(prefs.getString(FILE, null) ?: return null)
        prefs.edit().clear().apply()
        return withContext(Dispatchers.IO) {
            val bytes = if (ok) runCatching { file.readBytes() }.getOrNull() else null
            file.delete()
            bytes
        }
    }

    /** What the photo asked of the camera app is for, or null when none was asked for. */
    val waitingFor: String? get() = prefs.getString(PURPOSE, null)

    /** The camera app has saved the photo, whether or not Needlework was told. */
    val photoIsThere: Boolean get() = prefs.getString(FILE, null)?.let { File(it).length() > 0 } == true

    companion object {
        /** Pattern files and pictures larger than this are refused. Backups may be any size. */
        const val MAX_FILE_BYTES = 60 * 1024 * 1024
        private const val FILE = "file"
        private const val PURPOSE = "purpose"
    }
}
