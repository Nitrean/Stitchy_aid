package io.github.nitrean.stitchyaid.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.ui.add.DemosScreen
import io.github.nitrean.stitchyaid.ui.app.Screen
import io.github.nitrean.stitchyaid.ui.chart.ChartScreen
import io.github.nitrean.stitchyaid.ui.common.BusyDialog
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.NoticeDialog
import io.github.nitrean.stitchyaid.ui.edit.EditScreen
import io.github.nitrean.stitchyaid.ui.home.HomeScreen
import io.github.nitrean.stitchyaid.ui.library.LibraryScreen
import io.github.nitrean.stitchyaid.ui.project.ProjectScreen
import io.github.nitrean.stitchyaid.ui.scan.ScanScreen
import io.github.nitrean.stitchyaid.ui.settings.SettingsScreen

@Composable
fun StitchyRoot(vm: AppViewModel) {
    // The tablet's own Back gesture does the same as the Back button on screen.
    BackHandler(enabled = vm.nav.backStack.size > 1) { vm.nav.back() }

    Box(Modifier.fillMaxSize()) {
        when (val screen = vm.nav.current) {
            Screen.Home -> HomeScreen(vm)
            Screen.Demos -> DemosScreen(vm)
            Screen.Settings -> SettingsScreen(vm)
            is Screen.Project -> {
                if (vm.store.exists(screen.projectId)) ProjectScreen(vm, screen.projectId) else HomeScreen(vm)
            }
            is Screen.Library -> LibraryScreen(vm, screen.projectId)
            Screen.Scan -> {
                val session = vm.importing.scan
                if (session != null) ScanScreen(vm, session) else HomeScreen(vm)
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

    vm.messages.busyText?.let { BusyDialog(it) }
    vm.messages.notice?.let { n -> NoticeDialog(n.title, n.text) { vm.messages.notice = null } }
}
