package io.github.nitrean.stitchyaid.ui.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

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

/** What the person was last working on: a pattern (in the Stitcher, or being fixed), or unfinished work, by its id. */
data class LastSession(val kind: Kind, val id: String) {
    enum class Kind { STITCHING, FIXING, PHOTO, SCAN }
}

/**
 * The back stack, and what was last on it: which screen is showing, how to go back, the last
 * [session] to offer again, and the [lastScreen] for when Android closed the app in the background. Whoever owns a screen's state is told when it is left ([onLeaving]),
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

    /** The last thing worked on; just looking round the app doesn't change it. */
    var session by mutableStateOf(readSession())
        private set

    /** Work on [id] has started or was taken up again. */
    fun working(kind: LastSession.Kind, id: String) {
        session = LastSession(kind, id)
        prefs.edit().putString(KEY_SESSION, "$kind:$id").apply()
        remember(current)
    }

    private fun readSession(): LastSession? {
        val saved = prefs.getString(KEY_SESSION, null) ?: return null
        val kind = LastSession.Kind.entries.firstOrNull { saved.startsWith("$it:") } ?: return null
        return LastSession(kind, saved.substringAfter(':'))
    }

    /** The screen the app was on when it was last closed, as saved by [remember]. [IN_SESSION] is that of the last [session]. */
    val lastScreen: String? get() = prefs.getString(KEY_SCREEN, null)

    private fun remember(screen: Screen) {
        val value = when (screen) {
            Screen.Home, Screen.Add -> "home"
            // Without a picture yet there is nothing to go back to.
            Screen.Picture -> if (session?.kind == LastSession.Kind.PHOTO) IN_SESSION else "home"
            Screen.Scan -> if (session?.kind == LastSession.Kind.SCAN) IN_SESSION else "home"
            is Screen.Settings -> "settings"
            is Screen.Library -> "library"
            is Screen.Project -> "project:${screen.projectId}"
            is Screen.Chart, is Screen.Edit -> IN_SESSION
        }
        prefs.edit().putString(KEY_SCREEN, value).apply()
    }

    companion object {
        const val IN_SESSION = "session"
        private const val KEY_SCREEN = "screen"
        private const val KEY_SESSION = "session"
    }
}
