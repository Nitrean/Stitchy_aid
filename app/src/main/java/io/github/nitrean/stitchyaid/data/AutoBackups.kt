package io.github.nitrean.stitchyaid.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.core.io.AutoBackup
import io.github.nitrean.stitchyaid.core.io.Backup
import io.github.nitrean.stitchyaid.core.io.DeviceState
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.progress.History
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The backup that makes itself: after the app is left, once a day (and again when stitching goes on
 * for hours), if anything changed. It reads the saved files, so it doesn't need the app's screens.
 */
class AutoBackups(
    private val context: Context,
    private val repository: ProjectRepository,
    private val photos: PhotoStore,
    private val settings: AppSettings,
    private val inventory: ThreadInventory,
    val places: BackupPlaces,
) {
    private val running = Mutex()

    /** The sewing box and settings, as they go into a backup. */
    fun deviceState() = DeviceState(inventory.needed, inventory.owned, settings.forBackup())

    fun writeTo(out: OutputStream, projects: List<Project>, device: DeviceState?) = Backup.write(out, projects, System.currentTimeMillis(), device, photos::read)

    /** The app is being left: have Android make a backup in a moment, even when it closes the app. */
    fun askForOne() {
        if (!settings.autoBackup || !AutoBackup.due(settings.autoBackupAt, System.currentTimeMillis(), History::today)) return
        // The last stitches are being saved at the same time: give them a moment.
        val work = OneTimeWorkRequestBuilder<AutoBackupWorker>().setInitialDelay(10, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("automatic-backup", ExistingWorkPolicy.KEEP, work)
    }

    /** Makes a backup now, unless nothing changed since the last one. What went wrong is in the settings. */
    suspend fun run(): Boolean = withContext(Dispatchers.IO) {
        running.withLock {
            val read = repository.loadAll()
            if (read.projects.isEmpty()) return@withLock true
            val place = places.current()
            val problem = if (places.pickedIsLost()) "The folder you picked for backups can't be used any more. They are now saved in ${place.label}." else ""
            val device = deviceState()
            val mark = (read.projects.map { it.id to it.updatedAt }.sortedBy { it.first } + device + place.label).hashCode().toString()
            try {
                if (mark != settings.autoBackupMark || place.list().isEmpty()) {
                    place.write(
                        AutoBackup.fileName(LocalDate.now()),
                        use = { writeTo(it, read.projects, device) },
                        // An old backup only goes when the new one is known to open.
                        check = { ref -> Backup.check(read.projects.size) { context.contentResolver.openInputStream(ref) ?: throw IOException("Can't read $ref") } },
                    )
                    // While a project here is damaged, an old backup may be the only place it still is.
                    if (read.damaged.isEmpty()) AutoBackup.outdated(place.list(), History::today).forEach { old -> runCatching { place.delete(old.ref) } }
                }
                settings.autoBackupSaved(System.currentTimeMillis(), mark)
                settings.changeAutoBackupProblem(problem)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // Other apps' storage can fail in any way it likes.
                settings.changeAutoBackupProblem("The last automatic backup didn't work. The device may be full, or ${place.label} can't be written to.")
                false
            }
        }
    }
}

/** Runs [AutoBackups] when Android says so. */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        if ((applicationContext as StitchyApp).autoBackups.run()) Result.success() else Result.failure()
}
