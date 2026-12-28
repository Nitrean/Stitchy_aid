package io.github.nitrean.stitchyaid.ui.app

import android.app.Application
import io.github.nitrean.stitchyaid.data.AppSettings
import io.github.nitrean.stitchyaid.data.AutoBackups
import io.github.nitrean.stitchyaid.data.DraftStore
import io.github.nitrean.stitchyaid.data.PhotoStore
import io.github.nitrean.stitchyaid.data.ProjectStore
import io.github.nitrean.stitchyaid.data.ThreadInventory
import kotlinx.coroutines.CompletableDeferred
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
    val drafts: DraftStore,
    val inventory: ThreadInventory,
    val autoBackups: AutoBackups,
) {
    /**
     * Done once the projects have been read and the first screen is there. Anything that adds or changes
     * a project from outside (a file opened with Needlework) waits for it.
     */
    val ready = CompletableDeferred<Unit>()

    /** Something couldn't be saved. */
    fun tellNoRoom() = messages.tell(
        "Couldn't save",
        "Your latest work could not be saved. The device is probably full. Please make some room, for example by deleting videos, and keep Needlework open until then: it tries again by itself.",
    )
}
