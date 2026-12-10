package io.github.nitrean.stitchyaid.ui.app

import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf

/** The screens of the app. The back stack always starts with [Home]. */
sealed interface Screen {
    data object Home : Screen
    /** The free patterns that come with the app. */
    data object Demos : Screen
    /** One pattern: its progress, colours and weeks, with Continue stitching. */
    data class Project(val projectId: String) : Screen
    data object Settings : Screen
    /** The stitching view (called the Stitcher in the app). */
    data class Chart(val projectId: String) : Screen
    /** Threads: all projects, or one when [projectId] is set. */
    data class Library(val projectId: String? = null) : Screen
    /** The pattern scanner: photos, pictures or a PDF of an existing pattern. */
    data object Scan : Screen
    /** Fix or recolour: correct a pattern that was read wrongly, or use other threads. */
    data class Edit(val projectId: String) : Screen
}

/**
 * The back stack, and nothing else: which screen is showing and how to go back. The app reopens on
 * the screen it was last on. Whoever owns a screen's state is told when it is left ([onLeaving]),
 * so it can save and close.
 */
class Navigator(private val prefs: SharedPreferences) {
    val backStack = mutableStateListOf<Screen>(Screen.Home)
    val current: Screen get() = backStack.last()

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
        popWhile { it is Screen.Chart || it is Screen.Project || it is Screen.Demos || it is Screen.Edit }
        navigate(Screen.Project(id))
    }

    fun openDemos() = navigate(Screen.Demos)
    fun openSettings() = navigate(Screen.Settings)
    fun openLibrary(projectId: String? = null) = navigate(Screen.Library(projectId))

    /** Takes the top screen off without the usual leaving step (it was only passed through). */
    fun dropTop() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    /** The screen the app was on when it was last closed, as saved by [remember]. */
    val lastScreen: String? get() = prefs.getString(KEY_SCREEN, null)

    private fun remember(screen: Screen) {
        val value = when (screen) {
            Screen.Home, Screen.Demos, Screen.Scan -> "home"
            Screen.Settings -> "settings"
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
