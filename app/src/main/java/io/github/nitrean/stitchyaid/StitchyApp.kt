package io.github.nitrean.stitchyaid

import android.app.Application
import io.github.nitrean.stitchyaid.data.ProjectRepository
import io.github.nitrean.stitchyaid.update.AppUpdater
import java.io.File

class StitchyApp : Application() {
    val repository: ProjectRepository by lazy { ProjectRepository(File(filesDir, "projects")) }
    val photos: io.github.nitrean.stitchyaid.data.PhotoStore by lazy { io.github.nitrean.stitchyaid.data.PhotoStore(File(filesDir, "photos")) }
    val updater: AppUpdater by lazy { AppUpdater(this) }
}
