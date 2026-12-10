package io.github.nitrean.stitchyaid.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.ui.chart.ChartScreen
import io.github.nitrean.stitchyaid.ui.common.BusyDialog
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.NoticeDialog
import io.github.nitrean.stitchyaid.ui.home.HomeScreen
import io.github.nitrean.stitchyaid.ui.add.DemosScreen
import io.github.nitrean.stitchyaid.ui.project.ProjectScreen
import io.github.nitrean.stitchyaid.ui.settings.SettingsScreen
import io.github.nitrean.stitchyaid.ui.library.LibraryScreen
import io.github.nitrean.stitchyaid.ui.scan.ScanScreen

@Composable
fun StitchyRoot(vm: AppViewModel) {
    // The tablet's own Back gesture does the same as the Back button on screen.
    BackHandler(enabled = vm.backStack.size > 1) { vm.back() }

    Box(Modifier.fillMaxSize()) {
        when (val screen = vm.current) {
            Screen.Home -> HomeScreen(vm)
            Screen.Demos -> DemosScreen(vm)
            Screen.Settings -> SettingsScreen(vm)
            is Screen.Project -> {
                if (vm.projects.any { it.id == screen.projectId && it.deletedAt == null }) ProjectScreen(vm, screen.projectId) else HomeScreen(vm)
            }
            is Screen.Library -> LibraryScreen(vm, screen.projectId)
            Screen.Scan -> {
                val session = vm.scan
                if (session != null) ScanScreen(vm, session) else HomeScreen(vm)
            }
            is Screen.Chart -> {
                val session = vm.chart
                if (session != null && session.project.id == screen.projectId) ChartScreen(vm, session) else HomeScreen(vm)
            }
        }

    }

    vm.busyText?.let { BusyDialog(it) }
    val context = androidx.compose.ui.platform.LocalContext.current
    vm.notice?.let { n ->
        val report = n.report
        NoticeDialog(
            n.title, n.text,
            onReport = if (report == null) null else { { vm.notice = null; io.github.nitrean.stitchyaid.ui.common.ReportLink.open(context, report) } },
        ) { vm.notice = null }
    }
}
