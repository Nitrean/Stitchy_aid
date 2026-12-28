package io.github.nitrean.stitchyaid.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy
import kotlin.reflect.KProperty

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

/**
 * The choices on the Settings screen, saved the moment they change. One for the whole app
 * (see StitchyApp), because the automatic backup reads and writes them too.
 */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val kept = ArrayList<Kept<*>>()

    /** One setting, saved under [key]. It goes along in a backup when it [travels] to another device. */
    private inner class Kept<T>(
        val key: String,
        private val usual: T,
        val travels: Boolean,
        private val load: SharedPreferences.(String) -> T?,
        private val store: SharedPreferences.Editor.(String, T) -> Unit,
        private val fromText: (String) -> T?,
        private val toText: (T) -> String = { it.toString() },
    ) {
        private var value by mutableStateOf(if (prefs.contains(key)) prefs.load(key) ?: usual else usual)

        init { kept += this }

        operator fun getValue(owner: Any?, property: KProperty<*>): T = value
        operator fun setValue(owner: Any?, property: KProperty<*>, v: T) { value = v; prefs.edit().apply { store(key, v) }.apply() }

        fun text(): String? = if (value == usual) null else toText(value)
        fun take(text: String) { fromText(text)?.let { v -> value = v; prefs.edit().apply { store(key, v) }.apply() } }
    }

    private fun flag(key: String, usual: Boolean, travels: Boolean = true) =
        Kept(key, usual, travels, { getBoolean(it, usual) }, { k, v -> putBoolean(k, v) }, String::toBooleanStrictOrNull)

    private fun number(key: String) = Kept(key, 0, true, { getInt(it, 0) }, { k, v -> putInt(k, v) }, String::toIntOrNull)

    private fun time(key: String) = Kept(key, 0L, false, { getLong(it, 0L) }, { k, v -> putLong(k, v) }, String::toLongOrNull)

    private fun words(key: String) = Kept(key, "", false, { getString(it, "") }, { k, v -> putString(k, v) }, { it })

    private inline fun <reified T : Enum<T>> choice(key: String, usual: T): Kept<T> {
        val find = { name: String -> enumValues<T>().firstOrNull { it.name == name } }
        return Kept(key, usual, true, { getString(it, null)?.let(find) }, { k, v -> putString(k, v.name) }, find, { it.name })
    }

    /** The settings that differ from the usual ones, for a backup. */
    fun forBackup(): Map<String, String> = kept.filter { it.travels }.mapNotNull { k -> k.text()?.let { k.key to it } }.toMap()

    /** Takes over the settings in a backup; names or values this version doesn't know are left out. */
    fun takeFrom(backup: Map<String, String>) = kept.filter { it.travels }.forEach { k -> backup[k.key]?.let(k::take) }

    // ---- Easier to see ----------------------------------------------------

    var textSize by choice("textSize", TextSize.STANDARD)
        private set
    /** Every word in bold. */
    var boldText by flag("boldText", false)
        private set
    /** Black on white (or white on black) with strong edges round everything, on the chart too. */
    var highContrast by flag("highContrast", false)
        private set
    /** Chart symbols that fill their square. */
    var bigSymbols by flag("bigSymbols", false)
        private set
    /** Darker, thicker lines between all squares, not only every 10. */
    var strongGrid by flag("strongGrid", false)
        private set
    var squareSize by choice("squareSize", SquareSize.NORMAL)
        private set
    /** + and − buttons on the chart, for people who can't pinch easily. */
    var zoomButtons by flag("zoomButtons", false)
        private set
    /** The "How big should the words be?" page has been answered. */
    var seeingAsked by flag("seeingAsked", false, travels = false)
        private set

    fun changeTextSize(v: TextSize) { textSize = v }
    fun changeBoldText(v: Boolean) { boldText = v }
    fun changeHighContrast(v: Boolean) { highContrast = v }
    fun changeBigSymbols(v: Boolean) { bigSymbols = v }
    fun changeStrongGrid(v: Boolean) { strongGrid = v }
    fun changeSquareSize(v: SquareSize) { squareSize = v }
    fun changeZoomButtons(v: Boolean) { zoomButtons = v }
    fun changeSeeingAsked(v: Boolean) { seeingAsked = v }

    // ---- Look and stitching -----------------------------------------------

    var theme by choice("theme", ThemeChoice.SYSTEM)
        private set
    /** On wide screens, put the stitching panel on the left (handy for left-handed stitchers). */
    var panelLeft by flag("panelLeft", false)
        private set
    var keepScreenOn by flag("keepScreenOn", true)
        private set
    /** Ask how to stitch and where to start the first time a pattern is opened. */
    var askHowToStart by flag("askHowToStart", true)
        private set
    /** How new patterns are planned, remembered from the last choice. */
    var defaultStrategy by choice("strategy", PlanStrategy.BY_COLOUR)
        private set
    /** Open on the screen the app was last on, instead of offering to continue on Patterns. */
    var straightBack by flag("straightBack", false)
        private set

    /** Not-yet-stitched squares white with black symbols, like the printed chart (otherwise pale thread colour). */
    var paperLook by flag("paperLook", false)
        private set
    /** A short buzz when a stitch is marked, so you know it took without looking. */
    var vibrate by flag("vibrate", true)
        private set

    /** Helpers on the chart, each of which the stitcher can turn off. */
    var showGuide by flag("showGuide", true)
        private set
    var showNowCard by flag("showNowCard", true)
        private set
    var showParking by flag("showParking", true)
        private set
    var showRecent by flag("showRecent", true)
        private set
    var showTens by flag("showTens", true)
        private set
    var showRulers by flag("showRulers", true)
        private set
    var showCentre by flag("showCentre", true)
        private set
    var showWelcome by flag("showWelcome", true)
        private set

    /** Colour of the thick lines every 10 on the chart (0xRRGGBB), or 0 for the usual dark grey. */
    var lineColor by number("lineColor")
        private set

    fun changeTheme(v: ThemeChoice) { theme = v }
    fun changePanelLeft(v: Boolean) { panelLeft = v }
    fun changeKeepScreenOn(v: Boolean) { keepScreenOn = v }
    fun changeAskHowToStart(v: Boolean) { askHowToStart = v }
    fun changeDefaultStrategy(v: PlanStrategy) { defaultStrategy = v }
    fun changeStraightBack(v: Boolean) { straightBack = v }
    fun changePaperLook(v: Boolean) { paperLook = v }
    fun changeVibrate(v: Boolean) { vibrate = v }
    fun changeShowGuide(v: Boolean) { showGuide = v }
    fun changeShowNowCard(v: Boolean) { showNowCard = v }
    fun changeShowParking(v: Boolean) { showParking = v }
    fun changeShowRecent(v: Boolean) { showRecent = v }
    fun changeShowTens(v: Boolean) { showTens = v }
    fun changeShowRulers(v: Boolean) { showRulers = v }
    fun changeShowCentre(v: Boolean) { showCentre = v }
    fun changeShowWelcome(v: Boolean) { showWelcome = v }
    fun changeLineColor(v: Int) { lineColor = v }

    // ---- Backups (these stay on this device) --------------------------------

    /** When the last backup was saved by hand (milliseconds), or 0 for never. */
    var lastBackup by time("lastBackup")
        private set
    var autoBackup by flag("autoBackup", true, travels = false)
        private set
    /** The folder picked for automatic backups, as a document tree address, or empty for the usual place. */
    var backupFolder by words("backupFolder")
        private set
    /** When the last automatic backup was saved, or 0 for never. */
    var autoBackupAt by time("autoBackupAt")
        private set
    /** What was in it, so the same thing isn't saved twice (see AutoBackups). */
    var autoBackupMark by words("autoBackupMark")
        private set
    /** Why the last automatic backup didn't work, in plain words, or empty. */
    var autoBackupProblem by words("autoBackupProblem")
        private set
    /** The person has read [autoBackupProblem]. */
    var autoBackupProblemTold by flag("autoBackupProblemTold", false, travels = false)
        private set

    fun changeLastBackup(v: Long) { lastBackup = v }
    fun changeAutoBackup(v: Boolean) { autoBackup = v }
    fun changeBackupFolder(v: String) { backupFolder = v }
    fun autoBackupSaved(at: Long, mark: String) { autoBackupAt = at; autoBackupMark = mark }
    fun changeAutoBackupProblem(v: String) {
        if (v != autoBackupProblem) autoBackupProblemTold = false
        autoBackupProblem = v
    }
    fun autoBackupProblemRead() { autoBackupProblemTold = true }
}
