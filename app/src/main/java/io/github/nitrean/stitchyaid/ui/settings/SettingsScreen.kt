package io.github.nitrean.stitchyaid.ui.settings

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.core.plan.PlanStrategy
import io.github.nitrean.stitchyaid.data.ThemeChoice
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.Fold
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.SectionTitle
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import io.github.nitrean.stitchyaid.update.UpdateStatus
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/** Settings, each group folded away until opened. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun SettingsScreen(vm: AppViewModel) {
    val s = vm.settings
    val saveBackup = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(io.github.nitrean.stitchyaid.core.io.Backup.MIME),
    ) { uri -> if (uri != null) vm.backups.writeBackup(uri) }
    val openBackup = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) vm.importing.importFile(uri) }
    AppScaffold(title = "Settings", onBack = vm.nav::back, onHome = null) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Fold("Stitching", Icons.Filled.TouchApp) {
                    SwitchRow("Ask how to start", Icons.Filled.Flag, s.askHowToStart, s::changeAskHowToStart)
                    SwitchRow("Keep screen on", Icons.Filled.LightMode, s.keepScreenOn, s::changeKeepScreenOn)
                    SwitchRow("Buzz on each mark", Icons.Filled.Vibration, s.vibrate, s::changeVibrate)
                    SwitchRow("Panel on the left", Icons.Filled.VerticalSplit, s.panelLeft, s::changePanelLeft)
                }
                Fold("On the chart", Icons.Filled.Visibility) {
                    SwitchRow("Stitching guide (next stitches)", Icons.Filled.Route, s.showGuide, s::changeShowGuide)
                    SwitchRow("\"Now\" card", Icons.Filled.PlayArrow, s.showNowCard, s::changeShowNowCard)
                    SwitchRow("P flags (parking)", Icons.Filled.LocalParking, s.showParking, s::changeShowParking)
                    SwitchRow("Orange border on last stitches", Icons.Filled.History, s.showRecent, s::changeShowRecent)
                    SwitchRow("Thick line every 10", Icons.Filled.GridOn, s.showTens, s::changeShowTens)
                    SwitchRow("Row and column numbers", Icons.Filled.Numbers, s.showRulers, s::changeShowRulers)
                    SwitchRow("Centre mark", Icons.Filled.CenterFocusStrong, s.showCentre, s::changeShowCentre)
                    SwitchRow("Welcome back note", Icons.Filled.WavingHand, s.showWelcome, s::changeShowWelcome)
                }
                Fold("New patterns", Icons.Filled.Route, value = s.defaultStrategy.label) { close ->
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (st in PlanStrategy.entries) Chip(st.label, s.defaultStrategy == st) { s.changeDefaultStrategy(st); close() }
                    }
                }
                Fold("Look", Icons.Filled.Palette, value = s.theme.label) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (t in ThemeChoice.entries) Chip(t.label, s.theme == t) { s.changeTheme(t) }
                    }
                    SwitchRow("Chart like the printed page", Icons.Filled.GridOn, s.paperLook, s::changePaperLook)
                    Text("Lines every 10", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((name, rgb) in listOf("Usual" to 0, "Black" to 0x010101, "Blue" to 0x1565C0, "Red" to 0xC62828, "Green" to 0x2E7D32, "Orange" to 0xEF6C00)) {
                            Chip(name, s.lineColor == rgb) { s.changeLineColor(rgb) }
                        }
                    }
                }
                val last = s.lastBackup
                Fold("Backup", Icons.Filled.Backup, value = if (last == 0L) "Never saved" else "Last saved " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(last))) {
                    Text(
                        "One file with every pattern, your progress, time, notes and photos. Keep it safe, or open it on another phone or tablet to carry on there. Opening it again later brings the newer progress across.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    LabelButton("Save a backup", Icons.Filled.Save, { saveBackup.launch(vm.backups.backupName()) }, outlined = false, modifier = Modifier.fillMaxWidth())
                    LabelButton("Open a backup", Icons.Filled.FolderOpen, { openBackup.launch(arrayOf("*/*")) }, outlined = true, modifier = Modifier.fillMaxWidth())
                }
                Fold("Free patterns", Icons.Outlined.Spa) {
                    LabelButton("Open free patterns", Icons.Outlined.Spa, vm.nav::openDemos, outlined = true)
                }
                UpdatePanel()
                Fold("About", Icons.Filled.Info) {
                    Text("Needlework · free and open source (GNU GPL) · no adverts, accounts or subscriptions", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun Divider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, style = MaterialTheme.typography.labelLarge) },
        modifier = Modifier.heightIn(min = 56.dp),
    )
}

@Composable
private fun SwitchRow(title: String, icon: ImageVector, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        // The row handles the tap, so the switch only shows the state.
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun LinkRow(title: String, text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Shows which build is installed and checks GitHub for a newer one when tapped. */
@Composable
private fun UpdatePanel() {
    val updater = (LocalContext.current.applicationContext as StitchyApp).updater
    val scope = rememberCoroutineScope()
    val installed = remember { runCatching { updater.installedVersion }.getOrDefault(0L) }
    val (title, subtitle) = when (val st = updater.status) {
        UpdateStatus.Idle -> "Check for updates" to "Build $installed"
        UpdateStatus.Checking -> "Checking…" to "Build $installed"
        is UpdateStatus.Downloading -> "Downloading… ${st.percent}%" to "Build ${st.build}"
        is UpdateStatus.UpToDate -> "Up to date" to "Build ${st.build}"
        is UpdateStatus.Ready -> "Install update" to "Build ${st.build}"
        UpdateStatus.Failed -> "Couldn't check" to "No internet? Tap to try again"
    }
    Panel(modifier = Modifier.fillMaxWidth(), padding = 4.dp) {
        LinkRow(title, subtitle, Icons.Filled.SystemUpdate) {
            if (updater.status is UpdateStatus.Ready) updater.askAgain() else scope.launch { updater.checkNow() }
        }
    }
}
