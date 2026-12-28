package io.github.nitrean.stitchyaid.ui.app

import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf

/** The screens of the app. The back stack always starts with [Home]. */
sealed interface Screen {
    data object Home : Screen
    /** Add a pattern: open a file, scan paper, or take one of the free patterns. */
    data object Add : Screen
    /** One pattern: its progress, colours and weeks, with Continue stitching. */
    data class Project(val projectId: String) : Screen
    /** Settings: the list of groups, or one group's page when [section] is set. */
    data class Settings(val section: SettingsSection? = null) : Screen
    /** The stitching view (called the Stitcher in the app). */
    data class Chart(val projectId: String) : Screen
    /** Threads: all projects, or one when [projectId] is set. */
    data class Library(val projectId: String? = null) : Screen
    /** The pattern scanner: photos, pictures or a PDF of an existing pattern. */
    data object Scan : Screen
    /** A photo or drawing being turned into a pattern. */
    data object Picture : Screen
    /** Fix or recolour: correct a pattern that was read wrongly, or use other threads. */
    data class Edit(val projectId: String) : Screen
}

/** The groups on the Settings screen, the one for poor eyesight first. */
enum class SettingsSection(val label: String) {
    SEEING("Easier to see"),
    STITCHING("Stitching"),
    CHART("On the chart"),
    BACKUP("Backup"),
    ABOUT("Updates and about"),
}

/** The four places in the bar at the bottom (or down the side on a wide screen). */
enum class MainPlace(val label: String) { PATTERNS("Patterns"), ADD("Add"), THREADS("Threads"), SETTINGS("Settings") }

/**
 * The back stack, and nothing else: which screen is showing and how to go back. The app reopens on
 * the screen it was last on. Whoever owns a screen's state is told when it is left ([onLeaving]),
 * so it can save and close.
 */
class Navigator(private val prefs: SharedPreferences) {
    val backStack = mutableStateListOf<Screen>(Screen.Home)
    val current: Screen get() = backStack.last()

    /** Which of the main places is showing, or null on a page opened from one (those have a Back button instead). */
    val place: MainPlace? get() {
        val second = backStack.getOrNull(1) ?: return MainPlace.PATTERNS
        return when {
            second is Screen.Settings -> MainPlace.SETTINGS
            backStack.size > 2 -> null
            second is Screen.Add -> MainPlace.ADD
            second is Screen.Library && second.projectId == null -> MainPlace.THREADS
            else -> null
        }
    }

    /** Goes to one of the main places. Back from there always leads to Patterns. */
    fun go(to: MainPlace) {
        home()
        when (to) {
            MainPlace.PATTERNS -> Unit
            MainPlace.ADD -> navigate(Screen.Add)
            MainPlace.THREADS -> navigate(Screen.Library())
            MainPlace.SETTINGS -> navigate(Screen.Settings())
        }
    }

    /** Called just before a screen leaves the stack. */
    var onLeaving: (Screen) -> Unit = {}

    fun navigate(screen: Screen) {
        backStack.add(screen)
        remember(screen)
    }

    fun back() {
        if (backStack.size > 1) {
            onLeaving(backStack.last())
            backStack.removeAt(backStack.lastIndex)
            remember(backStack.last())
        }
    }

    fun home() {
        while (backStack.size > 1) {
            onLeaving(backStack.last())
            backStack.removeAt(backStack.lastIndex)
        }
        remember(Screen.Home)
    }

    /** Goes back while the screen on top is one of [kinds]. */
    fun popWhile(test: (Screen) -> Boolean) {
        while (backStack.size > 1 && test(current)) back()
    }

    /** Shows a pattern's page, closing the Stitcher, the editor or another pattern's page on the way. */
    fun openProject(id: String) {
        popWhile { it is Screen.Chart || it is Screen.Project || it is Screen.Add || it is Screen.Edit }
        navigate(Screen.Project(id))
    }

    fun openAdd() = go(MainPlace.ADD)
    fun openSettings(section: SettingsSection? = null) = navigate(Screen.Settings(section))

    /** On a wide screen the groups and one group's page sit side by side: swap the page, don't stack it. */
    fun showSettingsBeside(section: SettingsSection) {
        if (current is Screen.Settings) backStack[backStack.lastIndex] = Screen.Settings(section)
    }

    fun openLibrary(projectId: String? = null) = navigate(Screen.Library(projectId))

    /** Takes the top screen off without the usual leaving step (it was only passed through). */
    fun dropTop() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    /** The screen the app was on when it was last closed, as saved by [remember]. */
    val lastScreen: String? get() = prefs.getString(KEY_SCREEN, null)

    private fun remember(screen: Screen) {
        val value = when (screen) {
            Screen.Home, Screen.Add, Screen.Scan, Screen.Picture -> "home"
            is Screen.Settings -> "settings"
            is Screen.Library -> "library"
            is Screen.Project -> "project:${screen.projectId}"
            is Screen.Chart -> "chart:${screen.projectId}"
            is Screen.Edit -> "project:${screen.projectId}"
        }
        prefs.edit().putString(KEY_SCREEN, value).apply()
    }

    private companion object {
        const val KEY_SCREEN = "screen"
    }
}
