package io.github.nitrean.stitchyaid.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nitrean.stitchyaid.data.AppSettings
import io.github.nitrean.stitchyaid.data.SquareSize
import io.github.nitrean.stitchyaid.data.TextSize
import io.github.nitrean.stitchyaid.data.ThemeChoice
import io.github.nitrean.stitchyaid.ui.common.BigButton
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.PickRow
import io.github.nitrean.stitchyaid.ui.common.SwitchRow
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import io.github.nitrean.stitchyaid.ui.theme.edge
import kotlin.math.max
import kotlin.math.min

/**
 * Everything for poor eyesight in one place, with a sample that changes as you pick. Shown the
 * first time the app opens and in Settings.
 */
@Composable
fun SeeingControls(s: AppSettings) {
    TextSizePicker(s)
    Panel(Modifier.fillMaxWidth()) {
        SwitchRow("Bold words", Icons.Filled.FormatBold, s.boldText, s::changeBoldText)
        SwitchRow("High contrast", Icons.Filled.Contrast, s.highContrast, s::changeHighContrast, help = "Pure black and white with clear edges")
        Text("Screen", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
        PickRow(ThemeChoice.entries, s.theme, { it.label }, s::changeTheme)
    }
}

/** Each size is written in that size, so the right one can be picked by looking. */
@Composable
private fun TextSizePicker(s: AppSettings) {
    Panel(Modifier.fillMaxWidth()) {
        Text("Size of the words", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (size in TextSize.entries) {
                val on = s.textSize == size
                Surface(
                    onClick = { s.changeTextSize(size) },
                    shape = MaterialTheme.shapes.small,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    border = if (on) null else edge(),
                    modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton; selected = on },
                ) {
                    Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            size.label, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                            fontSize = (20 * size.factor).sp, lineHeight = (27 * size.factor).sp,
                        )
                        if (on) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(32.dp))
                    }
                }
            }
        }
    }
}

/** What makes the chart itself easier to see, with a few squares drawn the way the chart draws them. */
@Composable
fun ChartSeeingControls(s: AppSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SwitchRow("Bigger symbols", Icons.Filled.FormatSize, s.bigSymbols, s::changeBigSymbols, help = "Symbols fill their square")
        SwitchRow("Stronger grid lines", Icons.Filled.GridOn, s.strongGrid, s::changeStrongGrid)
        SwitchRow("Black symbols on white", Icons.Filled.InvertColors, s.paperLook, s::changePaperLook, help = "Like the printed page")
        SwitchRow("+ and − buttons on the chart", Icons.Filled.ZoomIn, s.zoomButtons, s::changeZoomButtons, help = "If pinching is hard")
        Text("Squares when zoomed in", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
        PickRow(SquareSize.entries, s.squareSize, { it.label }, s::changeSquareSize)
    }
}

/** The first page ever shown: pick words you can read before anything else. */
@Composable
fun SeeingWelcome(s: AppSettings) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.weight(1f).widthIn(max = Sizes.ReadingWidth).verticalScroll(rememberScrollState()).padding(Sizes.ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
            ) {
                Text("Can you read this easily?", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                Text("Pick what looks best. You can change it any time in Settings.", style = MaterialTheme.typography.bodyLarge)
                SeeingControls(s)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.widthIn(max = Sizes.ReadingWidth).padding(Sizes.ScreenPadding)) {
                BigButton("I can read this", Icons.Filled.Check, { s.changeSeeingAsked(true) })
            }
        }
    }
}
