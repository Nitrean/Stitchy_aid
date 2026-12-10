package io.github.nitrean.stitchyaid.ui.app

import android.app.Application
import io.github.nitrean.stitchyaid.data.AppSettings
import io.github.nitrean.stitchyaid.data.PhotoStore
import io.github.nitrean.stitchyaid.data.ProjectStore
import kotlinx.coroutines.CoroutineScope

/**
 * What every feature's controller shares: the projects (one source of truth), the back stack,
 * the messages to the person, the settings and the photos. Made once by the view model.
 */
class AppServices(
    val app: Application,
    val scope: CoroutineScope,
    val store: ProjectStore,
    val nav: Navigator,
    val messages: Messages,
    val settings: AppSettings,
    val photos: PhotoStore,
    val files: DeviceFiles,
)
