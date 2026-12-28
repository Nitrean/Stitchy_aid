package io.github.nitrean.stitchyaid.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.ui.add.AddScreen
import io.github.nitrean.stitchyaid.ui.app.Screen
import io.github.nitrean.stitchyaid.ui.chart.ChartLook
import io.github.nitrean.stitchyaid.ui.chart.ChartScreen
import io.github.nitrean.stitchyaid.ui.chart.LocalChartLook
import io.github.nitrean.stitchyaid.ui.common.BusyDialog
import io.github.nitrean.stitchyaid.ui.common.ConfirmDialog
import io.github.nitrean.stitchyaid.ui.common.NoticeDialog
import io.github.nitrean.stitchyaid.ui.edit.EditScreen
import io.github.nitrean.stitchyaid.ui.home.HomeScreen
import io.github.nitrean.stitchyaid.ui.library.LibraryScreen
import io.github.nitrean.stitchyaid.ui.picture.PictureScreen
import io.github.nitrean.stitchyaid.ui.project.ProjectScreen
import io.github.nitrean.stitchyaid.ui.scan.ScanScreen
import io.github.nitrean.stitchyaid.ui.settings.SeeingWelcome
import io.github.nitrean.stitchyaid.ui.settings.SettingsScreen
import io.github.nitrean.stitchyaid.ui.theme.textRoom

@Composable
fun StitchyRoot(vm: AppViewModel) {
    // The tablet's own Back gesture does the same as the Back button on screen.
    BackHandler(enabled = vm.nav.backStack.size > 1) { vm.nav.back() }

    val s = vm.settings
    val look = ChartLook(s.paperLook, s.bigSymbols, s.strongGrid, s.highContrast, s.squareSize.dp, textRoom().coerceAtMost(2f))
    CompositionLocalProvider(LocalChartLook provides look) {
        when (val screen = vm.nav.current) {
            Screen.Home -> HomeScreen(vm)
            Screen.Add -> AddScreen(vm)
            is Screen.Settings -> SettingsScreen(vm, screen.section)
            is Screen.Project -> {
                if (vm.store.exists(screen.projectId)) ProjectScreen(vm, screen.projectId) else HomeScreen(vm)
            }
            is Screen.Library -> LibraryScreen(vm, screen.projectId)
            Screen.Scan -> {
                val session = vm.importing.scan
                if (session != null) ScanScreen(vm, session) else HomeScreen(vm)
            }
            Screen.Picture -> {
                val session = vm.pictures.session
                if (session != null) PictureScreen(vm, session) else HomeScreen(vm)
            }
            is Screen.Edit -> {
                val session = vm.editing.session
                if (session != null && session.project.id == screen.projectId) EditScreen(vm, session) else HomeScreen(vm)
            }
            is Screen.Chart -> {
                val session = vm.stitching.session
                if (session != null && session.project.id == screen.projectId) ChartScreen(vm, session) else HomeScreen(vm)
            }
        }
    }
    // Before anything else, once: words big enough to read.
    if (!s.seeingAsked) SeeingWelcome(s)

    vm.messages.busyText?.let { BusyDialog(it) }
    vm.messages.question?.let { q ->
        ConfirmDialog(
            q.title, q.text, q.yes, q.no,
            onConfirm = { vm.messages.question = null; q.onYes() },
            onCancel = { vm.messages.question = null; q.onNo() },
        )
    }
    vm.messages.notice?.let { n -> NoticeDialog(n.title, n.text) { vm.messages.notice = null } }
}
