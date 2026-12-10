package io.github.nitrean.stitchyaid.ui.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.data.ThreadInventory
import io.github.nitrean.stitchyaid.ui.app.AppServices

/** The sewing box: skeins of each thread owned, and threads ticked as still needed. */
class ThreadsController(private val s: AppServices) {
    private val app get() = s.app
    private val scope get() = s.scope
    private val store get() = s.store
    private val nav get() = s.nav
    private val messages get() = s.messages
    private val settings get() = s.settings
    private val photos get() = s.photos

    private val inventory = ThreadInventory(app)

    /** Thread colours ticked as "still need", by thread key (see ThreadUsage.key). */
    var needed by mutableStateOf(inventory.loadNeeded())
        private set

    // ---- Thread library ---------------------------------------------------

    /** Skeins of each thread in the sewing box, by thread key. */
    var owned by mutableStateOf(inventory.loadOwned())
        private set

    fun setOwned(key: String, skeins: Int) {
        owned = if (skeins <= 0) owned - key else owned + (key to skeins.coerceAtMost(999))
        inventory.saveOwned(owned)
    }

    fun toggleNeeded(key: String) {
        needed = if (key in needed) needed - key else needed + key
        inventory.saveNeeded(needed)
    }

}
