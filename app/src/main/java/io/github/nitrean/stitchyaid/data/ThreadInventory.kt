package io.github.nitrean.stitchyaid.data

import android.content.Context

/** Which thread colours are ticked as "still need". Kept on the device only. */
class ThreadInventory(context: Context) {
    private val prefs = context.getSharedPreferences("threads", Context.MODE_PRIVATE)

    fun loadNeeded(): Set<String> = prefs.getStringSet(KEY, emptySet()).orEmpty().toSet()

    fun saveNeeded(keys: Set<String>) {
        prefs.edit().putStringSet(KEY, keys.toSet()).apply()
    }

    private companion object {
        const val KEY = "needed"
    }
}
