package io.github.nitrean.stitchyaid.ui.settings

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SystemUpdate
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
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.SectionTitle
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import io.github.nitrean.stitchyaid.update.UpdateStatus
import kotlinx.coroutines.launch

/** Settings: how stitching works, how the app looks, the Bin, free patterns, updates and about. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun SettingsScreen(vm: AppViewModel) {
    val s = vm.settings
    AppScaffold(title = "Settings", onBack = vm::back, onHome = null) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Stitching")
                Panel(modifier = Modifier.fillMaxWidth(), padding = 4.dp) {
                    SwitchRow("Ask how to stitch a new pattern", "When you start a pattern, choose row, column, block or colour, and where to begin.", s.askHowToStart, s::changeAskHowToStart)
                    Divider()
                    SwitchRow("Keep the screen on while stitching", "The screen won't dim or lock while the pattern is open.", s.keepScreenOn, s::changeKeepScreenOn)
                    Divider()
                    SwitchRow("Stitching panel on the left", "On a tablet or open foldable. Handy if you hold the needle in your left hand.", s.panelLeft, s::changePanelLeft)
                    Divider()
                    SwitchRow("Buzz when a stitch is marked", "A short vibration tells you the mark took, without looking up from your work.", s.vibrate, s::changeVibrate)
                    Divider()
                    SwitchRow("Chart like the printed page", "Stitches still to do are white with black symbols, as on paper. Off: pale thread colour behind each symbol.", s.paperLook, s::changePaperLook)
                }
                Panel(modifier = Modifier.fillMaxWidth()) {
                    Text("New patterns are stitched", style = MaterialTheme.typography.titleSmall)
                    Text("Changes whenever you choose another way in a pattern.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.size(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (st in PlanStrategy.entries) Chip(st.label, s.defaultStrategy == st) { s.changeDefaultStrategy(st) }
                    }
                }

                SectionTitle("Look")
                Panel(modifier = Modifier.fillMaxWidth()) {
                    Text("Light or dark", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.size(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (t in ThemeChoice.entries) Chip(t.label, s.theme == t) { s.changeTheme(t) }
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(
                        "To make all text bigger, use the phone's own font size setting. Needlework follows it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                SectionTitle("Patterns")
                Panel(modifier = Modifier.fillMaxWidth(), padding = 4.dp) {
                    LinkRow("Free patterns", "Patterns that come with Needlework", Icons.Outlined.Spa, vm::openDemos)
                    Divider()
                    val bin = vm.binned.size
                    LinkRow(if (bin == 0) "Bin" else "Bin ($bin)", "Removed patterns are kept here for 30 days", Icons.Filled.Delete, vm::openBin)
                }

                SectionTitle("Updates")
                UpdatePanel()

                SectionTitle("About")
                Panel(modifier = Modifier.fillMaxWidth()) {
                    Text("Needlework", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "A free and open cross stitch helper, made to be easy to read and easy to use. " +
                            "It is open source under the GNU GPL licence: free to use, share and improve, with no adverts, accounts or subscriptions.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
private fun SwitchRow(title: String, text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        // The row handles the tap, so the switch only shows the state.
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun LinkRow(title: String, text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(32.dp))
    }
}

/** Shows which build is installed and checks GitHub for a newer one when tapped. */
@Composable
private fun UpdatePanel() {
    val updater = (LocalContext.current.applicationContext as StitchyApp).updater
    val scope = rememberCoroutineScope()
    val installed = remember { runCatching { updater.installedVersion }.getOrDefault(0L) }
    val (title, subtitle) = when (val st = updater.status) {
        UpdateStatus.Idle -> "Check for updates" to "You have build $installed"
        UpdateStatus.Checking -> "Checking for updates…" to "You have build $installed"
        is UpdateStatus.Downloading -> "Downloading build ${st.build}… ${st.percent}%" to "You'll be asked to install it when it's ready"
        is UpdateStatus.UpToDate -> "You have the newest version" to "Build ${st.build}. Tap to check again."
        is UpdateStatus.Ready -> "Install update (build ${st.build})" to "Downloaded and ready. Tap to install."
        UpdateStatus.Failed -> "Couldn't check for updates" to "Check the internet connection, then tap to try again"
    }
    Panel(modifier = Modifier.fillMaxWidth(), padding = 4.dp) {
        LinkRow(title, subtitle, Icons.Filled.SystemUpdate) {
            if (updater.status is UpdateStatus.Ready) updater.askAgain() else scope.launch { updater.checkNow() }
        }
    }
}
