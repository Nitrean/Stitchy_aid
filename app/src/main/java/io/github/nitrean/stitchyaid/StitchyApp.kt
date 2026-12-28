package io.github.nitrean.stitchyaid

import android.app.Application
import io.github.nitrean.stitchyaid.data.AppSettings
import io.github.nitrean.stitchyaid.data.AutoBackups
import io.github.nitrean.stitchyaid.data.BackupPlaces
import io.github.nitrean.stitchyaid.data.DraftStore
import io.github.nitrean.stitchyaid.data.PhotoStore
import io.github.nitrean.stitchyaid.data.ProjectRepository
import io.github.nitrean.stitchyaid.data.ThreadInventory
import io.github.nitrean.stitchyaid.update.AppUpdater
import java.io.File

/** Storage, made once: the screens and the automatic backup (which can run without them) share it. */
class StitchyApp : Application() {
    val repository: ProjectRepository by lazy { ProjectRepository(File(filesDir, "projects")) }
    val photos: PhotoStore by lazy { PhotoStore(File(filesDir, "photos")) }
    // Pictures as they were opened are too big for Android's own cloud backup, which would then save nothing.
    val drafts: DraftStore by lazy { DraftStore(File(noBackupFilesDir, "unfinished")) }
    val settings: AppSettings by lazy { AppSettings(this) }
    val inventory: ThreadInventory by lazy { ThreadInventory(this) }
    val autoBackups: AutoBackups by lazy { AutoBackups(this, repository, photos, settings, inventory, BackupPlaces(this, settings)) }
    val updater: AppUpdater by lazy { AppUpdater(this) }
}
