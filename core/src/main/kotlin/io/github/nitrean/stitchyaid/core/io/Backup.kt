package io.github.nitrean.stitchyaid.core.io

import io.github.nitrean.stitchyaid.core.model.Project
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * A Needlework backup: one file (a zip) holding any number of projects with their progress,
 * stitching history, notes and progress photos. Save it on one device and open it on another
 * to carry on there; opening it again later brings the newer progress across.
 */
object Backup {
    const val VERSION = 1
    const val EXTENSION = "needlework"
    const val MIME = "application/zip"
    private const val MANIFEST = "needlework-backup.json"

    @Serializable
    private class Manifest(val needleworkBackup: Int, val createdAt: Long, val projects: List<String>)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    /** What a backup holds. [photos] maps "projectId/fileName" to the picture's bytes. */
    class Contents(val projects: List<Project>, val photos: Map<String, ByteArray>, val createdAt: Long)

    fun write(projects: List<Project>, photos: Map<String, ByteArray>, now: Long): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            // The manifest goes first, so the file can be recognised from its first bytes.
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(json.encodeToString(Manifest.serializer(), Manifest(VERSION, now, projects.map { it.id })).toByteArray())
            zip.closeEntry()
            for (p in projects) {
                zip.putNextEntry(ZipEntry("projects/${safe(p.id)}.json"))
                zip.write(ProjectCodec.encode(p).toByteArray())
                zip.closeEntry()
            }
            for ((key, bytes) in photos) {
                val (id, file) = key.split('/', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                if (file.isBlank()) continue
                zip.putNextEntry(ZipEntry("photos/${safe(id)}/${safe(file)}"))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** True when [bytes] start like a Needlework backup. */
    fun isBackup(bytes: ByteArray): Boolean {
        if (bytes.size < 30 || bytes[0] != 'P'.code.toByte() || bytes[1] != 'K'.code.toByte()) return false
        // The first entry's name sits at offset 30 of the zip's first local header.
        val nameLength = (bytes[26].toInt() and 0xFF) or ((bytes[27].toInt() and 0xFF) shl 8)
        if (30 + nameLength > bytes.size) return false
        return String(bytes, 30, nameLength, Charsets.UTF_8) == MANIFEST
    }

    fun read(bytes: ByteArray, maxTotal: Long = 400L * 1024 * 1024): Contents {
        var manifest: Manifest? = null
        val projects = ArrayList<Project>()
        val photos = LinkedHashMap<String, ByteArray>()
        var total = 0L
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val data = readLimited(zip, maxTotal - total)
                    total += data.size
                    val name = entry.name
                    when {
                        name == MANIFEST -> manifest = json.decodeFromString(Manifest.serializer(), data.toString(Charsets.UTF_8))
                        name.startsWith("projects/") && name.endsWith(".json") -> projects += ProjectCodec.decode(data.toString(Charsets.UTF_8))
                        name.startsWith("photos/") -> {
                            val parts = name.removePrefix("photos/").split('/')
                            if (parts.size == 2 && parts.none { it.isBlank() || it == ".." }) photos["${parts[0]}/${parts[1]}"] = data
                        }
                    }
                }
            }
        } catch (e: PatternReadException) {
            throw e
        } catch (e: Exception) {
            throw PatternReadException("This backup is damaged and could not be opened.", e)
        }
        val m = manifest ?: throw PatternReadException("This file is not a Needlework backup.")
        if (m.needleworkBackup > VERSION) throw PatternReadException("This backup was made by a newer version of Needlework. Please update the app.")
        return Contents(projects, photos, m.createdAt)
    }

    private fun readLimited(zip: ZipInputStream, left: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = zip.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > left) throw PatternReadException("This backup is too large to open.")
        }
        return out.toByteArray()
    }

    /** File and folder names inside the backup: letters, digits and a few safe signs only. */
    private fun safe(name: String): String = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "_" }

    /** What opening a backup did. */
    data class MergeResult(val projects: List<Project>, val added: Int, val updated: Int, val unchanged: Int)

    /**
     * Brings [incoming] projects into [existing]. A project that isn't here yet is added; one that
     * is here takes the backup's copy only when that copy is newer, so opening a backup can never
     * take progress away. Photos and notes from both copies are kept.
     */
    fun merge(existing: List<Project>, incoming: List<Project>): MergeResult {
        val byId = LinkedHashMap<String, Project>()
        for (p in existing) byId[p.id] = p
        var added = 0; var updated = 0; var unchanged = 0
        for (p in incoming) {
            val here = byId[p.id]
            when {
                here == null -> { byId[p.id] = p.copy(deletedAt = null); added++ }
                p.updatedAt > here.updatedAt -> {
                    byId[p.id] = p.copy(
                        deletedAt = null,
                        photos = (here.photos + p.photos).distinctBy { it.file }.sortedBy { it.takenAt },
                        chartNotes = (p.chartNotes + here.chartNotes).distinctBy { Triple(it.x, it.y, it.text) },
                    )
                    updated++
                }
                else -> unchanged++
            }
        }
        return MergeResult(byId.values.toList(), added, updated, unchanged)
    }
}
