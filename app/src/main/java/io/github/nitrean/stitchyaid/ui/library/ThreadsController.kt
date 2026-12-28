package io.github.nitrean.stitchyaid.ui.library

import io.github.nitrean.stitchyaid.ui.app.AppServices

/** The sewing box: skeins of each thread owned, and threads ticked as still needed. */
class ThreadsController(s: AppServices) {
    private val inventory = s.inventory

    /** Thread colours ticked as "still need", by thread key (see ThreadUsage.key). */
    val needed: Set<String> get() = inventory.needed

    /** Skeins of each thread in the sewing box, by thread key. */
    val owned: Map<String, Int> get() = inventory.owned

    fun setOwned(key: String, skeins: Int) =
        inventory.saveOwned(if (skeins <= 0) owned - key else owned + (key to skeins.coerceAtMost(999)))

    fun toggleNeeded(key: String) = inventory.saveNeeded(if (key in needed) needed - key else needed + key)
}
