package io.github.nitrean.stitchyaid.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy

/** Light or dark screen. */
enum class ThemeChoice(val label: String) { SYSTEM("Same as the phone"), LIGHT("Light"), DARK("Dark") }

/** The choices on the Settings screen. Kept on the device only. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var theme by mutableStateOf(runCatching { ThemeChoice.valueOf(prefs.getString("theme", null) ?: "") }.getOrDefault(ThemeChoice.SYSTEM))
        private set
    /** On wide screens, put the stitching panel on the left (handy for left-handed stitchers). */
    var panelLeft by mutableStateOf(prefs.getBoolean("panelLeft", false))
        private set
    var keepScreenOn by mutableStateOf(prefs.getBoolean("keepScreenOn", true))
        private set
    /** Ask how to stitch and where to start the first time a pattern is opened. */
    var askHowToStart by mutableStateOf(prefs.getBoolean("askHowToStart", true))
        private set
    /** How new patterns are planned, remembered from the last choice. */
    var defaultStrategy by mutableStateOf(runCatching { PlanStrategy.valueOf(prefs.getString("strategy", null) ?: "") }.getOrDefault(PlanStrategy.BY_COLOUR))
        private set

    /** Not-yet-stitched squares white with black symbols, like the printed chart (otherwise pale thread colour). */
    var paperLook by mutableStateOf(prefs.getBoolean("paperLook", false))
        private set
    /** A short buzz when a stitch is marked, so you know it took without looking. */
    var vibrate by mutableStateOf(prefs.getBoolean("vibrate", true))
        private set

    fun changePaperLook(v: Boolean) { paperLook = v; prefs.edit().putBoolean("paperLook", v).apply() }
    fun changeVibrate(v: Boolean) { vibrate = v; prefs.edit().putBoolean("vibrate", v).apply() }
    fun changeTheme(v: ThemeChoice) { theme = v; prefs.edit().putString("theme", v.name).apply() }
    fun changePanelLeft(v: Boolean) { panelLeft = v; prefs.edit().putBoolean("panelLeft", v).apply() }
    fun changeKeepScreenOn(v: Boolean) { keepScreenOn = v; prefs.edit().putBoolean("keepScreenOn", v).apply() }
    fun changeAskHowToStart(v: Boolean) { askHowToStart = v; prefs.edit().putBoolean("askHowToStart", v).apply() }
    fun changeDefaultStrategy(v: PlanStrategy) { defaultStrategy = v; prefs.edit().putString("strategy", v.name).apply() }
}
