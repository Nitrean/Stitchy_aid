package io.github.nitrean.stitchyaid

import android.app.Application
import io.github.nitrean.stitchyaid.data.PhotoStore
import io.github.nitrean.stitchyaid.data.ProjectRepository
import io.github.nitrean.stitchyaid.update.AppUpdater
import java.io.File

class StitchyApp : Application() {
    val repository: ProjectRepository by lazy { ProjectRepository(File(filesDir, "projects")) }
    val photos: PhotoStore by lazy { PhotoStore(File(filesDir, "photos")) }
    val updater: AppUpdater by lazy { AppUpdater(this) }
}
