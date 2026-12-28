package io.github.nitrean.stitchyaid.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The sewing box: threads owned, and threads ticked as "still need", by thread key (see ThreadUsage.key). */
class ThreadInventory(context: Context) {
    private val prefs = context.getSharedPreferences("threads", Context.MODE_PRIVATE)

    var needed by mutableStateOf(prefs.getStringSet(KEY, emptySet()).orEmpty().toSet())
        private set

    /** Skeins in the sewing box. */
    var owned by mutableStateOf(
        prefs.getStringSet(OWNED, emptySet()).orEmpty().mapNotNull { line ->
            val at = line.lastIndexOf('=')
            if (at <= 0) null else line.substring(at + 1).toIntOrNull()?.let { line.substring(0, at) to it }
        }.toMap(),
    )
        private set

    fun saveNeeded(keys: Set<String>) {
        needed = keys.toSet()
        prefs.edit().putStringSet(KEY, needed).apply()
    }

    fun saveOwned(skeins: Map<String, Int>) {
        owned = skeins.filterValues { it > 0 }
        prefs.edit().putStringSet(OWNED, owned.map { (k, v) -> "$k=$v" }.toSet()).apply()
    }

    private companion object {
        const val KEY = "needed"
        const val OWNED = "owned"
    }
}
