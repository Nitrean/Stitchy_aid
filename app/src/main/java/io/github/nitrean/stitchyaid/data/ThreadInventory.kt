package io.github.nitrean.stitchyaid.data

import android.content.Context

/** Which thread colours are ticked as "still need". Kept on the device only. */
class ThreadInventory(context: Context) {
    private val prefs = context.getSharedPreferences("threads", Context.MODE_PRIVATE)

    fun loadNeeded(): Set<String> = prefs.getStringSet(KEY, emptySet()).orEmpty().toSet()

    fun saveNeeded(keys: Set<String>) {
        prefs.edit().putStringSet(KEY, keys.toSet()).apply()
    }

    /** Skeins in the sewing box, by thread key (see ThreadUsage.key). */
    fun loadOwned(): Map<String, Int> = prefs.getStringSet(OWNED, emptySet()).orEmpty().mapNotNull { line ->
        val at = line.lastIndexOf('=')
        if (at <= 0) null else line.substring(at + 1).toIntOrNull()?.let { line.substring(0, at) to it }
    }.toMap()

    fun saveOwned(owned: Map<String, Int>) {
        prefs.edit().putStringSet(OWNED, owned.filterValues { it > 0 }.map { (k, v) -> "$k=$v" }.toSet()).apply()
    }

    private companion object {
        const val KEY = "needed"
        const val OWNED = "owned"
    }
}
