package io.github.nitrean.stitchyaid.data

import android.content.Context
import org.json.JSONObject

/** How many skeins of each thread are already in the sewing box. Kept on the device only. */
class ThreadInventory(context: Context) {
    private val prefs = context.getSharedPreferences("threads", Context.MODE_PRIVATE)

    fun load(): Map<String, Int> {
        val json = prefs.getString(KEY, null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(json)
            o.keys().asSequence().associateWith { o.getInt(it) }.filterValues { it > 0 }
        }.getOrDefault(emptyMap())
    }

    fun save(owned: Map<String, Int>) {
        val o = JSONObject()
        owned.filterValues { it > 0 }.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString(KEY, o.toString()).apply()
    }

    private companion object {
        const val KEY = "owned"
    }
}
