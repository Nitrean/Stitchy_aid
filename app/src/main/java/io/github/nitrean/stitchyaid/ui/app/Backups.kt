package io.github.nitrean.stitchyaid.ui.app

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.nitrean.stitchyaid.core.model.Project
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Backups: every pattern to one file, one pattern sent to another device, and opening a backup. */
class Backups(private val s: AppServices, private val stitching: io.github.nitrean.stitchyaid.ui.chart.StitchingController) {
    private val app get() = s.app
    private val scope get() = s.scope
    private val store get() = s.store
    private val nav get() = s.nav
    private val messages get() = s.messages
    private val settings get() = s.settings
    private val photos get() = s.photos

    // ---- Backups ------------------------------------------------------------

    /** A file name for a new backup, such as "Needlework 2026-12-10.needlework". */
    fun backupName(project: Project? = null): String {
        val date = java.time.LocalDate.now().toString()
        val what = project?.pattern?.title?.replace(Regex("[\\/:*?\"<>|]"), " ")?.trim()?.take(40) ?: "Needlework"
        return "$what $date.${io.github.nitrean.stitchyaid.core.io.Backup.EXTENSION}"
    }

    private suspend fun backupBytes(list: List<Project>): ByteArray = withContext(Dispatchers.IO) {
        val pictures = LinkedHashMap<String, ByteArray>()
        for (p in list) for (ph in p.photos) photos.read(p.id, ph.file)?.let { pictures["${p.id}/${ph.file}"] = it }
        io.github.nitrean.stitchyaid.core.io.Backup.write(list, pictures, System.currentTimeMillis())
    }

    /** Saves every pattern, with progress, history, notes and photos, to the file the person picked. */
    fun writeBackup(uri: Uri) {
        stitching.saveNow()
        scope.launch {
            messages.busyText = "Saving the backup…"
            try {
                val bytes = backupBytes(store.active)
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null
                    }.getOrDefault(false)
                }
                settings.changeLastBackup(if (ok) System.currentTimeMillis() else settings.lastBackup)
                messages.notice = if (ok) Notice("Backup saved", "${store.active.size} ${if (store.active.size == 1) "pattern" else "patterns"} saved. Open this file in Needlework on any phone or tablet to carry on there.")
                else Notice("Couldn't save the backup", "The backup could not be written there. Please pick another place.")
            } finally {
                messages.busyText = null
            }
        }
    }

    /** Sends one pattern with its progress to another app (email, messages, cloud storage, Nearby Share). */
    fun shareProject(context: Context, id: String) {
        stitching.saveNow()
        val p = store[id] ?: return
        scope.launch {
            val bytes = backupBytes(listOf(p))
            val file = withContext(Dispatchers.IO) {
                val dir = File(app.cacheDir, "backups").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                File(dir, backupName(p)).also { it.writeBytes(bytes) }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = io.github.nitrean.stitchyaid.core.io.Backup.MIME
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                putExtra(android.content.Intent.EXTRA_SUBJECT, p.pattern.title)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(android.content.Intent.createChooser(send, "Send \"${p.pattern.title}\"")) }
                .onFailure { messages.notice = Notice("Nothing to send with", "No app on this device can send files.") }
        }
    }

    /** Opens a backup: new patterns are added, and patterns already here take the newer progress. */
    suspend fun restore(backup: io.github.nitrean.stitchyaid.core.io.Backup.Contents) {
        stitching.saveNow(flushTime = true)
        val merged = io.github.nitrean.stitchyaid.core.io.Backup.merge(store.all, backup.projects)
        val before = store.all.associateBy { it.id }
        val changed = merged.projects.filter { p ->
            val old = before[p.id]
            old == null || old.updatedAt != p.updatedAt || old.photos.size != p.photos.size
        }
        // A pattern open in the Stitcher that the backup changes is closed first, so the old progress isn't saved over it.
        if (changed.any { stitching.isOpen(it.id) }) { stitching.discard(); nav.home() }
        store.replaceAll(merged.projects, changed)
        for ((key, bytes) in backup.photos) {
            val (id, file) = key.split('/', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            if (file.isNotBlank() && merged.projects.any { it.id == id }) photos.put(id, file, bytes)
        }
        val parts = listOfNotNull(
            if (merged.added > 0) "${merged.added} new ${if (merged.added == 1) "pattern" else "patterns"} added" else null,
            if (merged.updated > 0) "${merged.updated} brought up to date" else null,
            if (merged.unchanged > 0) "${merged.unchanged} already up to date here" else null,
        )
        messages.notice = Notice("Backup opened", parts.joinToString(", ").replaceFirstChar { it.uppercase() } + ".")
        if (backup.projects.size == 1) nav.openProject(backup.projects.single().id)
    }

}
