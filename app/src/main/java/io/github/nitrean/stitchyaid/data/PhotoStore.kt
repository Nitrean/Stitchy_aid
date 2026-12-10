package io.github.nitrean.stitchyaid.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Progress photos, kept in the app's private storage, one folder per project.
 * Pictures are made smaller (longest side [MAX_SIDE]) so a backup stays easy to move.
 */
class PhotoStore(private val dir: File) {
    fun folder(projectId: String) = File(dir, safe(projectId))

    fun file(projectId: String, name: String) = File(folder(projectId), safe(name))

    /** Saves a picture as a JPEG and returns its file name, or null when it couldn't be read. */
    suspend fun add(projectId: String, bytes: ByteArray, now: Long): String? = withContext(Dispatchers.IO) {
        val bitmap = decode(bytes) ?: return@withContext null
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        val name = "photo-$now.jpg"
        val f = file(projectId, name)
        f.parentFile?.mkdirs()
        f.writeBytes(out.toByteArray())
        name
    }

    /** Writes a picture that came in a backup, unchanged. */
    suspend fun put(projectId: String, name: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val f = file(projectId, name)
        if (f.exists()) return@withContext
        f.parentFile?.mkdirs()
        f.writeBytes(bytes)
    }

    suspend fun read(projectId: String, name: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { file(projectId, name).readBytes() }.getOrNull()
    }

    suspend fun delete(projectId: String, name: String) = withContext(Dispatchers.IO) { file(projectId, name).delete() }

    suspend fun deleteAll(projectId: String) = withContext(Dispatchers.IO) { folder(projectId).deleteRecursively() }

    /** A small version of the picture for lists, or null. */
    fun thumbnail(projectId: String, name: String, side: Int): Bitmap? {
        val f = file(projectId, name)
        if (!f.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turned = ImageLoader.rotateByExif(raw, bytes)
        val longest = max(turned.width, turned.height)
        if (longest <= MAX_SIDE) return turned
        val k = MAX_SIDE.toFloat() / longest
        return Bitmap.createScaledBitmap(turned, (turned.width * k).toInt().coerceAtLeast(1), (turned.height * k).toInt().coerceAtLeast(1), true)
    }

    private fun safe(name: String) = name.replace(Regex("[^A-Za-z0-9._-]"), "_")

    companion object {
        const val MAX_SIDE = 1600
    }
}
