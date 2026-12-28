package io.github.nitrean.stitchyaid.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy

/** Light or dark screen. */
enum class ThemeChoice(val label: String) { SYSTEM("Same as the phone"), LIGHT("Light"), DARK("Dark") }

/** How big every word in the app is. This comes on top of the phone's own font size setting. */
enum class TextSize(val label: String, val factor: Float) {
    STANDARD("Standard", 1f),
    LARGE("Large", 1.2f),
    LARGER("Extra large", 1.4f),
    LARGEST("Largest", 1.65f),
}

/** How big a square becomes when a tap or "Show me" zooms in on it, in dp. */
enum class SquareSize(val label: String, val dp: Float) { NORMAL("Normal", 40f), BIG("Big", 58f), BIGGEST("Biggest", 80f) }

/** The choices on the Settings screen. Kept on the device only. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private inline fun <reified T : Enum<T>> stored(key: String, usual: T): T =
        runCatching { enumValueOf<T>(prefs.getString(key, null) ?: "") }.getOrDefault(usual)

    // ---- Easier to see ----------------------------------------------------

    var textSize by mutableStateOf(stored("textSize", TextSize.STANDARD))
        private set
    /** Every word in bold. */
    var boldText by mutableStateOf(prefs.getBoolean("boldText", false))
        private set
    /** Black on white (or white on black) with strong edges round everything, on the chart too. */
    var highContrast by mutableStateOf(prefs.getBoolean("highContrast", false))
        private set
    /** Chart symbols that fill their square. */
    var bigSymbols by mutableStateOf(prefs.getBoolean("bigSymbols", false))
        private set
    /** Darker, thicker lines between all squares, not only every 10. */
    var strongGrid by mutableStateOf(prefs.getBoolean("strongGrid", false))
        private set
    var squareSize by mutableStateOf(stored("squareSize", SquareSize.NORMAL))
        private set
    /** + and − buttons on the chart, for people who can't pinch easily. */
    var zoomButtons by mutableStateOf(prefs.getBoolean("zoomButtons", false))
        private set
    /** The "How big should the words be?" page has been answered. */
    var seeingAsked by mutableStateOf(prefs.getBoolean("seeingAsked", false))
        private set

    fun changeTextSize(v: TextSize) { textSize = v; prefs.edit().putString("textSize", v.name).apply() }
    fun changeBoldText(v: Boolean) { boldText = v; prefs.edit().putBoolean("boldText", v).apply() }
    fun changeHighContrast(v: Boolean) { highContrast = v; prefs.edit().putBoolean("highContrast", v).apply() }
    fun changeBigSymbols(v: Boolean) { bigSymbols = v; prefs.edit().putBoolean("bigSymbols", v).apply() }
    fun changeStrongGrid(v: Boolean) { strongGrid = v; prefs.edit().putBoolean("strongGrid", v).apply() }
    fun changeSquareSize(v: SquareSize) { squareSize = v; prefs.edit().putString("squareSize", v.name).apply() }
    fun changeZoomButtons(v: Boolean) { zoomButtons = v; prefs.edit().putBoolean("zoomButtons", v).apply() }
    fun changeSeeingAsked(v: Boolean) { seeingAsked = v; prefs.edit().putBoolean("seeingAsked", v).apply() }

    // ---- Look and stitching -----------------------------------------------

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

    /** Helpers on the chart, each of which the stitcher can turn off. */
    var showGuide by mutableStateOf(prefs.getBoolean("showGuide", true))
        private set
    var showNowCard by mutableStateOf(prefs.getBoolean("showNowCard", true))
        private set
    var showParking by mutableStateOf(prefs.getBoolean("showParking", true))
        private set
    var showRecent by mutableStateOf(prefs.getBoolean("showRecent", true))
        private set
    var showTens by mutableStateOf(prefs.getBoolean("showTens", true))
        private set
    var showRulers by mutableStateOf(prefs.getBoolean("showRulers", true))
        private set
    var showCentre by mutableStateOf(prefs.getBoolean("showCentre", true))
        private set
    var showWelcome by mutableStateOf(prefs.getBoolean("showWelcome", true))
        private set

    /** Colour of the thick lines every 10 on the chart (0xRRGGBB), or 0 for the usual dark grey. */
    var lineColor by mutableStateOf(prefs.getInt("lineColor", 0))
        private set

    fun changeLineColor(v: Int) { lineColor = v; prefs.edit().putInt("lineColor", v).apply() }

    /** When the last backup was saved (milliseconds), or 0 for never. */
    var lastBackup by mutableStateOf(prefs.getLong("lastBackup", 0L))
        private set

    fun changeLastBackup(v: Long) { lastBackup = v; prefs.edit().putLong("lastBackup", v).apply() }

    fun changeShowGuide(v: Boolean) { showGuide = v; prefs.edit().putBoolean("showGuide", v).apply() }
    fun changeShowNowCard(v: Boolean) { showNowCard = v; prefs.edit().putBoolean("showNowCard", v).apply() }
    fun changeShowParking(v: Boolean) { showParking = v; prefs.edit().putBoolean("showParking", v).apply() }
    fun changeShowRecent(v: Boolean) { showRecent = v; prefs.edit().putBoolean("showRecent", v).apply() }
    fun changeShowTens(v: Boolean) { showTens = v; prefs.edit().putBoolean("showTens", v).apply() }
    fun changeShowRulers(v: Boolean) { showRulers = v; prefs.edit().putBoolean("showRulers", v).apply() }
    fun changeShowCentre(v: Boolean) { showCentre = v; prefs.edit().putBoolean("showCentre", v).apply() }
    fun changeShowWelcome(v: Boolean) { showWelcome = v; prefs.edit().putBoolean("showWelcome", v).apply() }

    fun changePaperLook(v: Boolean) { paperLook = v; prefs.edit().putBoolean("paperLook", v).apply() }
    fun changeVibrate(v: Boolean) { vibrate = v; prefs.edit().putBoolean("vibrate", v).apply() }
    fun changeTheme(v: ThemeChoice) { theme = v; prefs.edit().putString("theme", v.name).apply() }
    fun changePanelLeft(v: Boolean) { panelLeft = v; prefs.edit().putBoolean("panelLeft", v).apply() }
    fun changeKeepScreenOn(v: Boolean) { keepScreenOn = v; prefs.edit().putBoolean("keepScreenOn", v).apply() }
    fun changeAskHowToStart(v: Boolean) { askHowToStart = v; prefs.edit().putBoolean("askHowToStart", v).apply() }
    fun changeDefaultStrategy(v: PlanStrategy) { defaultStrategy = v; prefs.edit().putString("strategy", v.name).apply() }
}
