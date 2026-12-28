package io.github.nitrean.stitchyaid.core.io

import io.github.nitrean.stitchyaid.core.model.Project
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A Needlework backup: one file (a zip) holding any number of projects with their progress,
 * stitching history, notes and progress photos, and (for a backup of everything) the sewing box and
 * settings. Save it on one device and open it on another to carry on there; opening it again later
 * brings the newer progress across (see [BackupMerge]).
 *
 * Photos go in and out one at a time, so the size of a backup isn't limited by the device's memory:
 * whatever can be saved can be opened again.
 */
object Backup {
    const val VERSION = 1
    const val EXTENSION = "needlework"
    const val MIME = "application/zip"
    private const val MANIFEST = "needlework-backup.json"
    private const val DEVICE = "device.json"

    /** One project or photo larger than this isn't Needlework's: a damaged or harmful file. */
    private const val MAX_ENTRY = 256 * 1024 * 1024

    @Serializable
    private class Manifest(val needleworkBackup: Int, val createdAt: Long, val projects: List<String>)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    /**
     * What a backup holds. Photos stay in the file until [forEachPhoto] reads them.
     * [damaged] counts the projects in it that couldn't be read.
     */
    class Contents(
        val projects: List<Project>,
        val createdAt: Long,
        val device: DeviceState? = null,
        val damaged: Int = 0,
        private val open: (() -> InputStream)? = null,
    ) {
        /** Reads the photos one by one: the project they belong to, the file name and the picture's bytes. */
        fun forEachPhoto(use: (projectId: String, file: String, bytes: ByteArray) -> Unit) {
            val source = open ?: return
            entries(source) { name, read ->
                val parts = name.removePrefix("photos/").split('/')
                if (name.startsWith("photos/") && parts.size == 2 && parts.none { it.isBlank() || it == ".." }) use(parts[0], parts[1], read())
            }
        }
    }

    /** Writes [projects], and the photos they list, to [out], which is left open. [photo] gives a picture's bytes, or null when it is gone. */
    fun write(out: OutputStream, projects: List<Project>, now: Long, device: DeviceState? = null, photo: (projectId: String, file: String) -> ByteArray?) {
        val zip = ZipOutputStream(out)
        fun entry(name: String, bytes: ByteArray) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
        // The manifest goes first, so the file can be recognised from its first bytes.
        entry(MANIFEST, json.encodeToString(Manifest.serializer(), Manifest(VERSION, now, projects.map { it.id })).toByteArray())
        if (device != null) entry(DEVICE, json.encodeToString(DeviceState.serializer(), device).toByteArray())
        for (p in projects) entry("projects/${safe(p.id)}.json", ProjectCodec.encode(p).toByteArray())
        for (p in projects) for (file in p.photos.map { it.file }.distinct()) {
            if (file.isNotBlank()) photo(p.id, file)?.let { entry("photos/${safe(p.id)}/${safe(file)}", it) }
        }
        zip.finish()
        zip.flush()
    }

    /** True when [start], the first bytes of a file, are those of a Needlework backup. */
    fun isBackup(start: ByteArray): Boolean {
        if (start.size < 30 || start[0] != 'P'.code.toByte() || start[1] != 'K'.code.toByte()) return false
        // The first entry's name sits at offset 30 of the zip's first local header.
        val nameLength = (start[26].toInt() and 0xFF) or ((start[27].toInt() and 0xFF) shl 8)
        if (30 + nameLength > start.size) return false
        return String(start, 30, nameLength, Charsets.UTF_8) == MANIFEST
    }

    fun read(bytes: ByteArray): Contents = read { ByteArrayInputStream(bytes) }

    /** Reads a backup's projects. [open] is called again for the photos, so it must give the file from its start each time. */
    fun read(open: () -> InputStream): Contents {
        var manifest: Manifest? = null
        var device: DeviceState? = null
        var damaged = 0
        val projects = ArrayList<Project>()
        entries(open) { name, read ->
            when {
                name == MANIFEST -> manifest = json.decodeFromString(Manifest.serializer(), read().toString(Charsets.UTF_8))
                name == DEVICE -> device = read().let { runCatching { json.decodeFromString(DeviceState.serializer(), it.toString(Charsets.UTF_8)) }.getOrNull() }
                // One project that can't be read must not keep the others from coming back.
                name.startsWith("projects/") && name.endsWith(".json") -> read().let { data ->
                    try { projects += ProjectCodec.decode(data.toString(Charsets.UTF_8)) } catch (e: PatternReadException) { damaged++ }
                }
            }
        }
        val m = manifest ?: throw PatternReadException("This file is not a Needlework backup.")
        if (m.needleworkBackup > VERSION) throw PatternReadException("This backup was made by a newer version of Needlework. Please update the app.")
        if (projects.isEmpty() && damaged > 0) throw PatternReadException(DAMAGED)
        return Contents(projects, m.createdAt, device, damaged, open)
    }

    /** Reads the whole file, photos too, and throws when any of it doesn't come back as it was written. */
    fun check(expected: Int, open: () -> InputStream) {
        val contents = read(open)
        if (contents.damaged > 0 || contents.projects.size != expected) throw PatternReadException(DAMAGED)
        contents.forEachPhoto { _, _, _ -> }
    }

    /** Goes through the files in the zip; the bytes are only read when asked for. */
    private fun entries(open: () -> InputStream, use: (name: String, read: () -> ByteArray) -> Unit) {
        try {
            ZipInputStream(open().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) use(entry.name) { readEntry(zip) }
                }
            }
        } catch (e: PatternReadException) {
            throw e
        } catch (e: IOException) {
            throw PatternReadException(DAMAGED, e)
        } catch (e: IllegalArgumentException) { // Includes the errors of the JSON reader.
            throw PatternReadException(DAMAGED, e)
        }
    }

    private fun readEntry(zip: ZipInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = zip.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MAX_ENTRY) throw PatternReadException(DAMAGED)
        }
        return out.toByteArray()
    }

    /** File and folder names inside the backup: letters, digits and a few safe signs only. */
    private fun safe(name: String): String = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "_" }

    private const val DAMAGED = "This backup is damaged and could not be opened."
}

/** What belongs to the person rather than to one pattern: the sewing box and the settings. */
@Serializable
data class DeviceState(
    /** Thread keys ticked as still needed (see ThreadUsage.key). */
    val needed: Set<String> = emptySet(),
    /** Skeins owned, by thread key. */
    val owned: Map<String, Int> = emptyMap(),
    /** Settings by name, in the app's own spelling. */
    val settings: Map<String, String> = emptyMap(),
) {
    /** The sewing box after opening a backup: threads known here stay as they are, others are added. */
    fun withBoxOf(backup: DeviceState): DeviceState = copy(needed = needed + backup.needed, owned = backup.owned + owned)
}
