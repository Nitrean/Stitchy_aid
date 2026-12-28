package io.github.nitrean.stitchyaid.ui.settings

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BorderOuter
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.core.io.AutoBackup
import io.github.nitrean.stitchyaid.core.io.Backup
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy
import io.github.nitrean.stitchyaid.data.AppSettings
import io.github.nitrean.stitchyaid.data.BackupPlace
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.app.MainPlace
import io.github.nitrean.stitchyaid.ui.app.SettingsSection
import io.github.nitrean.stitchyaid.ui.chart.icon
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.MainScaffold
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.PickRow
import io.github.nitrean.stitchyaid.ui.common.SwitchRow
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import io.github.nitrean.stitchyaid.ui.theme.fitsTwoPanes
import io.github.nitrean.stitchyaid.update.UpdateStatus
import java.text.DateFormat
import java.util.Date
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch

private val SettingsSection.icon: ImageVector
    get() = when (this) {
        SettingsSection.SEEING -> Icons.Filled.Visibility
        SettingsSection.STITCHING -> Icons.Filled.TouchApp
        SettingsSection.CHART -> Icons.Filled.GridOn
        SettingsSection.BACKUP -> Icons.Filled.Save
        SettingsSection.ABOUT -> Icons.Filled.Info
    }

/**
 * Settings: a short list of groups. On a phone a group opens on its own page; on an open foldable
 * or tablet the groups stay on the left and the picked one shows beside them.
 */
@Composable
fun SettingsScreen(vm: AppViewModel, section: SettingsSection?) {
    // Opened from inside a pattern: just that page, with Back to where the stitcher was.
    if (vm.nav.place != MainPlace.SETTINGS) {
        AppScaffold((section ?: SettingsSection.SEEING).label, onBack = vm.nav::back) { SectionPage(vm, section ?: SettingsSection.SEEING) }
        return
    }
    BoxWithConstraints {
        val wide = fitsTwoPanes(maxWidth)
        if (!wide && section != null) {
            AppScaffold(section.label, onBack = vm.nav::back) { SectionPage(vm, section) }
        } else {
            MainScaffold(vm.nav, "Settings") {
                if (wide) {
                    val shown = section ?: SettingsSection.SEEING
                    Row(Modifier.fillMaxSize()) {
                        SectionList(vm, shown, Modifier.weight(0.4f).widthIn(max = 380.dp)) { vm.nav.showSettingsBeside(it) }
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Box(Modifier.weight(0.6f)) { SectionPage(vm, shown) }
                    }
                } else {
                    SectionList(vm, null, Modifier.fillMaxWidth()) { vm.nav.openSettings(it) }
                }
            }
        }
    }
}

@Composable
private fun SectionList(vm: AppViewModel, shown: SettingsSection?, modifier: Modifier, onPick: (SettingsSection) -> Unit) {
    val s = vm.settings
    Column(modifier.verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (section in SettingsSection.entries) {
            val on = section == shown
            val value = when (section) {
                SettingsSection.SEEING -> "Words: ${s.textSize.label.lowercase()}" + if (s.highContrast) ", high contrast" else ""
                SettingsSection.STITCHING -> s.defaultStrategy.label
                SettingsSection.CHART -> "Lines, numbers and helpers"
                SettingsSection.BACKUP -> if (s.autoBackup) autoBackupText(s) else lastBackupText(s.lastBackup)
                SettingsSection.ABOUT -> "Free and open source"
            }
            Panel(
                Modifier.fillMaxWidth().semantics { selected = on }, onClick = { onPick(section) }, padding = 14.dp,
                color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(section.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(section.label, style = MaterialTheme.typography.titleSmall)
                        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (shown == null || on) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}

private fun lastBackupText(at: Long) = if (at == 0L) "Never saved" else "Saved " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))

private fun autoBackupText(s: AppSettings) = when {
    s.autoBackupProblem.isNotEmpty() -> "Automatic: needs a look"
    s.autoBackupAt == 0L -> "Automatic"
    else -> "Automatic, last " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(s.autoBackupAt))
}

@Composable
private fun SectionPage(vm: AppViewModel, section: SettingsSection) {
    val s = vm.settings
    // A new group starts at its top.
    key(section) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = Sizes.ReadingWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Sizes.Gap)) {
                when (section) {
                    SettingsSection.SEEING -> {
                        SeeingControls(s)
                        Panel(Modifier.fillMaxWidth()) {
                            Text("The chart", style = MaterialTheme.typography.titleMedium)
                            ChartSeeingControls(s)
                        }
                    }
                    SettingsSection.STITCHING -> {
                        Panel(Modifier.fillMaxWidth()) {
                            SwitchRow("Ask how to start", Icons.Filled.Flag, s.askHowToStart, s::changeAskHowToStart, help = "The first time you open a pattern")
                            SwitchRow("Go straight back in", Icons.Filled.Restore, s.straightBack, s::changeStraightBack, help = "Open where you were, without asking")
                            SwitchRow("Keep the screen on", Icons.Filled.LightMode, s.keepScreenOn, s::changeKeepScreenOn)
                            SwitchRow("Buzz on each mark", Icons.Filled.Vibration, s.vibrate, s::changeVibrate)
                            SwitchRow("Panel on the left", Icons.Filled.VerticalSplit, s.panelLeft, s::changePanelLeft, help = "On an open foldable or tablet")
                        }
                        Panel(Modifier.fillMaxWidth()) {
                            Text("New patterns: work by", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
                            PickRow(PlanStrategy.entries, s.defaultStrategy, { it.label }, s::changeDefaultStrategy, icon = { it.icon })
                        }
                    }
                    SettingsSection.CHART -> {
                        Panel(Modifier.fillMaxWidth()) {
                            SwitchRow("Stitching guide", Icons.Filled.Route, s.showGuide, s::changeShowGuide, help = "Dots on the next stitches")
                            SwitchRow("\"Now\" line", Icons.Filled.PlayArrow, s.showNowCard, s::changeShowNowCard, help = "What to stitch next, in words")
                            SwitchRow("P flags", Icons.Filled.LocalParking, s.showParking, s::changeShowParking, help = "Where threads are parked")
                            SwitchRow("Orange border on last stitches", Icons.Filled.BorderOuter, s.showRecent, s::changeShowRecent)
                            SwitchRow("Row and column numbers", Icons.Filled.Numbers, s.showRulers, s::changeShowRulers)
                            SwitchRow("Centre mark", Icons.Filled.CenterFocusStrong, s.showCentre, s::changeShowCentre)
                            SwitchRow("Welcome back note", Icons.Filled.WavingHand, s.showWelcome, s::changeShowWelcome)
                        }
                        Panel(Modifier.fillMaxWidth()) {
                            SwitchRow("Thick line every 10", Icons.Filled.GridOn, s.showTens, s::changeShowTens)
                            if (s.showTens) PickRow(LINE_COLOURS, LINE_COLOURS.firstOrNull { it.second == s.lineColor }, { it.first }, { s.changeLineColor(it.second) })
                        }
                    }
                    SettingsSection.BACKUP -> BackupPage(vm)
                    SettingsSection.ABOUT -> {
                        UpdatePanel()
                        Panel(Modifier.fillMaxWidth()) {
                            Text("Needlework", style = MaterialTheme.typography.titleMedium)
                            Text("Free and open source (GNU GPL). No adverts, accounts or subscriptions.", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}

private val LINE_COLOURS = listOf("Usual" to 0, "Black" to 0x010101, "Blue" to 0x1565C0, "Red" to 0xC62828, "Green" to 0x2E7D32, "Orange" to 0xEF6C00)

@Composable
private fun BackupPage(vm: AppViewModel) {
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Backup.MIME)) { uri -> if (uri != null) vm.backups.writeBackup(uri) }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importing.importFile(uri) }
    AutoBackupPanel(vm)
    Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Your own backup", style = MaterialTheme.typography.titleMedium)
            Text(lastBackupText(vm.settings.lastBackup), style = MaterialTheme.typography.bodyLarge)
            Text("One file with every pattern, your progress, notes, photos, sewing box and settings. Keep it safe, or open it on another phone or tablet to carry on there.", style = MaterialTheme.typography.bodyLarge)
            LabelButton("Save a backup", Icons.Filled.Save, { saveBackup.launch(vm.backups.backupName()) }, modifier = Modifier.fillMaxWidth())
            LabelButton("Open a backup", Icons.Filled.FolderOpen, { openBackup.launch(arrayOf("*/*")) }, outlined = true, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** The backup that makes itself: on or off, where it goes, and putting one back. */
@Composable
private fun AutoBackupPanel(vm: AppViewModel) {
    val s = vm.settings
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree -> if (tree != null) vm.backups.pickAutoFolder(tree) }
    var choosing by remember { mutableStateOf(false) }
    val place by produceState<BackupPlace?>(null, s.backupFolder) { value = vm.backups.autoPlace() }
    val saved by produceState(emptyList<AutoBackup.Saved<Uri>>(), s.autoBackupAt, s.backupFolder) { value = vm.backups.autoSaved() }
    Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SwitchRow("Automatic backup", Icons.Filled.Backup, s.autoBackup, vm.backups::turnAuto, help = "Every day you stitch, after you leave the app")
            if (s.autoBackup) {
                place?.let { p ->
                    val last = if (s.autoBackupAt == 0L) "None yet." else "Last: ${dayAndTime(s.autoBackupAt)}."
                    Text("$last Saved in ${p.label}.", style = MaterialTheme.typography.bodyLarge)
                    if (!p.outlivesApp) Text("These go when Needlework is removed. Pick a folder to keep them safe.", style = MaterialTheme.typography.bodyLarge)
                }
                if (s.autoBackupProblem.isNotEmpty()) Text(s.autoBackupProblem, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                LabelButton("Pick another folder", Icons.Filled.FolderOpen, {
                    runCatching { pickFolder.launch(null) }.onFailure { vm.messages.tell("Can't pick a folder", "This device has no app to pick folders with.") }
                }, outlined = true, modifier = Modifier.fillMaxWidth())
            }
            if (saved.isNotEmpty()) LabelButton("Put back an automatic backup", Icons.Filled.Restore, { choosing = true }, outlined = true, modifier = Modifier.fillMaxWidth())
        }
    }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text("Which one?", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Your stitches since then are kept.", style = MaterialTheme.typography.bodyLarge)
                for (b in saved) LabelButton(dayAndTime(b.at), null, { choosing = false; vm.importing.importFile(b.ref) }, outlined = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { LabelButton("Close", null, { choosing = false }) },
    )
}

private fun dayAndTime(at: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(at))

/** Shows which build is installed and checks GitHub for a newer one when tapped. */
@Composable
private fun UpdatePanel() {
    val updater = (LocalContext.current.applicationContext as StitchyApp).updater
    val scope = rememberCoroutineScope()
    val installed = remember { runCatching { updater.installedVersion }.getOrDefault(0L) }
    val (state, action) = when (val st = updater.status) {
        UpdateStatus.Idle -> "Build $installed" to "Check for updates"
        UpdateStatus.Checking -> "Checking…" to null
        is UpdateStatus.Downloading -> "Downloading build ${st.build}: ${st.percent}%" to null
        is UpdateStatus.UpToDate -> "Up to date (build ${st.build})" to "Check again"
        is UpdateStatus.Ready -> "Build ${st.build} is ready" to "Install update"
        UpdateStatus.Failed -> "Couldn't check. Is there internet?" to "Try again"
    }
    Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(state, style = MaterialTheme.typography.titleMedium)
            if (action != null) LabelButton(action, Icons.Filled.SystemUpdate, {
                if (updater.status is UpdateStatus.Ready) updater.askAgain() else scope.launch { updater.checkNow() }
            }, modifier = Modifier.fillMaxWidth())
        }
    }
}
