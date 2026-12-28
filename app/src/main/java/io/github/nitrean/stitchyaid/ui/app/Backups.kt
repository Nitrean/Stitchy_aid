package io.github.nitrean.stitchyaid.ui.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.nitrean.stitchyaid.core.io.AutoBackup
import io.github.nitrean.stitchyaid.core.io.Backup
import io.github.nitrean.stitchyaid.core.io.BackupMerge
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.data.BackupPlace
import io.github.nitrean.stitchyaid.ui.chart.StitchingController
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Backups: automatic ones, every pattern to one file, one pattern sent to another device, and opening a backup. */
class Backups(private val s: AppServices, private val stitching: StitchingController) {
    private val app get() = s.app
    private val scope get() = s.scope
    private val store get() = s.store
    private val nav get() = s.nav
    private val messages get() = s.messages
    private val settings get() = s.settings
    private val photos get() = s.photos
    private val auto get() = s.autoBackups

    // ---- Backups ------------------------------------------------------------

    /** A file name for a new backup, such as "Needlework 2026-12-10.needlework". */
    fun backupName(project: Project? = null): String {
        val date = LocalDate.now().toString()
        val what = project?.pattern?.title?.replace(Regex("[\\/:*?\"<>|]"), " ")?.trim()?.take(40) ?: "Needlework"
        return "$what $date.${Backup.EXTENSION}"
    }

    /** Saves every pattern, with progress, history, notes and photos, the sewing box and the settings, to the file the person picked. */
    fun writeBackup(uri: Uri) {
        stitching.saveNow()
        scope.launch {
            val list = store.active
            val ok = messages.busy("Saving the backup…") {
                withContext(Dispatchers.IO) {
                    runCatching {
                        (app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use { auto.writeTo(it, list, auto.deviceState()) }
                        // Only a backup that opens again is one.
                        Backup.check(list.size) { s.files.open(uri) }
                    }.isSuccess
                }
            }
            if (ok) settings.changeLastBackup(System.currentTimeMillis())
            messages.notice = if (ok) Notice("Backup saved", "${patterns(list.size)} saved. Open this file in Needlework on any phone or tablet to carry on there.")
            else Notice("Couldn't save the backup", "The backup could not be written there. Please pick another place.")
        }
    }

    private fun patterns(n: Int) = if (n == 1) "1 pattern" else "$n patterns"

    /** Sends one pattern with its progress to another app (email, messages, cloud storage, Nearby Share). */
    fun shareProject(context: Context, id: String) {
        stitching.saveNow()
        val p = store[id] ?: return
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(app.cacheDir, "backups").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                    File(dir, backupName(p)).also { f -> f.outputStream().use { auto.writeTo(it, listOf(p), null) } }
                }.getOrNull()
            }
            if (file == null) { messages.tell("Couldn't send the pattern", "There is no room on the device to prepare the file."); return@launch }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = Backup.MIME
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, p.pattern.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(Intent.createChooser(send, "Send \"${p.pattern.title}\"")) }
                .onFailure { messages.notice = Notice("Nothing to send with", "No app on this device can send files.") }
        }
    }

    /** Opens a backup: new patterns are added, and patterns already here get the stitches, notes and photos of both copies. */
    suspend fun restore(backup: Backup.Contents) {
        stitching.saveNow(flushTime = true)
        val newDevice = store.active.isEmpty()
        val merged = BackupMerge.merge(store.all, backup.projects)
        val changed = merged.changed.map { it.id }.toSet()
        // A pattern that is open and that the backup changes is closed first, so the old copy isn't saved over it.
        if (changed.any(stitching::isOpen)) stitching.discard()
        if (nav.backStack.any { it is Screen.Chart && it.projectId in changed || it is Screen.Edit && it.projectId in changed }) nav.home()
        store.replaceAll(merged.projects, merged.changed)
        val photosKept = withContext(Dispatchers.IO) {
            val known = merged.projects.map { it.id }.toSet()
            runCatching {
                backup.forEachPhoto { id, file, bytes -> for (to in setOfNotNull(id, merged.copies[id])) if (to in known) photos.put(to, file, bytes) }
            }.isSuccess
        }
        backup.device?.let { device ->
            val box = auto.deviceState().withBoxOf(device)
            s.inventory.saveNeeded(box.needed)
            s.inventory.saveOwned(box.owned)
            if (newDevice) settings.takeFrom(device.settings)
        }
        val done = listOfNotNull(
            if (merged.added > 0) "${merged.added} new ${if (merged.added == 1) "pattern" else "patterns"} added" else null,
            if (merged.updated > 0) "${merged.updated} brought up to date" else null,
            if (merged.unchanged > 0) "${merged.unchanged} already up to date here" else null,
        ).joinToString(", ").replaceFirstChar { it.uppercase() } + "."
        val more = listOfNotNull(
            if (merged.copies.isNotEmpty()) "Where rows, columns or the direction were changed since, the backup's copy is a pattern of its own, named \"from backup\"." else null,
            if (backup.device == null) null else if (newDevice) "Your sewing box and settings are back too." else "Threads missing from your sewing box were added.",
            if (backup.damaged > 0) "${patterns(backup.damaged)} in this backup could not be read." else null,
            if (!photosKept) "Not all photos could be saved. The device may be full: make some room and open the backup again." else null,
        )
        messages.notice = Notice("Backup opened", (listOf(done) + more).joinToString("\n\n"))
        if (backup.projects.size == 1) nav.openProject(backup.projects.single().id)
    }

    // ---- Automatic backup -----------------------------------------------------

    /** Where automatic backups are kept, in words. */
    suspend fun autoPlace(): BackupPlace = withContext(Dispatchers.IO) { auto.places.current() }

    /** The automatic backups there are, newest first. */
    suspend fun autoSaved(): List<AutoBackup.Saved<Uri>> = withContext(Dispatchers.IO) { auto.places.allSaved() }

    /** Keeps automatic backups in the folder the person picked from now on, and makes one there to see that it works. */
    fun pickAutoFolder(tree: Uri) {
        scope.launch {
            val picked = runCatching { auto.places.pick(tree) }.isSuccess
            stitching.saveNow()
            val ok = picked && messages.busy("Saving a backup there…") { auto.run() }
            if (!ok) messages.tell("Can't save there", "Needlework could not save a backup in that folder. Please pick another one.")
        }
    }

    fun turnAuto(on: Boolean) {
        settings.changeAutoBackup(on)
        if (!on) settings.changeAutoBackupProblem("")
    }

    /** Says once that the automatic backup doesn't work: nobody looks for that by themselves. */
    fun tellProblem() {
        val problem = settings.autoBackupProblem
        if (!settings.autoBackup || problem.isEmpty() || settings.autoBackupProblemTold) return
        settings.autoBackupProblemRead()
        messages.tell("Automatic backup", "$problem\n\nYou can pick another folder in Settings, Backup.")
    }

    /**
     * Projects whose file is damaged: looks for them in the automatic backups and offers to put them back.
     * Nothing is thrown out, and it is asked again next time until there is an answer.
     */
    suspend fun offerRepair() {
        val missing = store.damaged.toMutableSet()
        if (missing.isEmpty()) return
        val what = if (missing.size == 1) "One pattern" else "${missing.size} patterns"
        val found = LinkedHashMap<String, Project>()
        var from = 0L
        withContext(Dispatchers.IO) {
            for (saved in auto.places.allSaved()) {
                if (missing.isEmpty()) break
                val backup = runCatching { Backup.read { s.files.open(saved.ref) } }.getOrNull() ?: continue
                for (p in backup.projects) if (missing.remove(p.id)) { found[p.id] = p; from = saved.at }
            }
        }
        if (found.isEmpty()) {
            messages.question = Question(
                "$what can't be opened", "The file on this device is damaged, and there is no automatic backup with it. If you saved a backup yourself, open it in Settings, Backup.",
                yes = "Go to Backup", no = "Leave it out",
                onNo = { scope.launch { store.settleDamaged(store.damaged) } },
            ) { nav.openSettings(SettingsSection.BACKUP) }
            return
        }
        val names = found.values.joinToString(", ") { "\"${it.pattern.title}\"" }
        val day = DateFormat.getDateInstance(DateFormat.LONG).format(Date(from))
        messages.question = Question(
            "$what can't be opened", "The file on this device is damaged. Put back $names from the automatic backup of $day?",
            yes = "Put it back", no = "Later",
        ) {
            scope.launch { store.settleDamaged(found.keys, found.values.toList()) }
        }
    }
}
