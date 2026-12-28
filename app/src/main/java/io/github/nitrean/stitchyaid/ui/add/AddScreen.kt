package io.github.nitrean.stitchyaid.ui.add

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.demo.DemoPatterns
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.chart.icon
import io.github.nitrean.stitchyaid.ui.common.MainScaffold
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.PatternThumbnail
import io.github.nitrean.stitchyaid.ui.common.SectionTitle
import io.github.nitrean.stitchyaid.ui.theme.Sizes
import io.github.nitrean.stitchyaid.ui.theme.fitsTwoPanes
import io.github.nitrean.stitchyaid.ui.theme.roomy
import kotlin.math.min
import kotlinx.coroutines.launch

/** One way to bring a pattern in: a big tile. Add another entry to [AddScreen]'s list for a new way. */
private class AddWay(val title: String, val text: String, val icon: ImageVector, val onClick: () -> Unit)

/**
 * Add a pattern: open a file, scan paper, or take one of the free patterns that come with
 * Needlework. It works out by itself what kind of file it is.
 */
@Composable
fun AddScreen(vm: AppViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importing.importFile(uri) }
    val ways = listOf(
        AddWay("Open a file", "A PDF or pattern file on this device", Icons.Filled.FileOpen) { picker.launch(arrayOf("*/*")) },
        AddWay("Scan a paper pattern", "With the camera, or from pictures of the chart", Icons.Filled.DocumentScanner) { vm.importing.openScanner() },
        AddWay("Turn a photo into a pattern", "Any picture, with real thread colours", Icons.Filled.AddPhotoAlternate) { vm.pictures.open() },
    )
    MainScaffold(vm.nav, "Add a pattern") {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val beside = fitsTwoPanes(maxWidth + 100.dp)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp.roomy()),
                contentPadding = PaddingValues(Sizes.ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(Sizes.Gap),
                verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (beside) {
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Sizes.Gap)) {
                            for (w in ways) WayTile(w, Modifier.weight(1f).fillMaxHeight())
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(Sizes.Gap)) { for (w in ways) WayTile(w, Modifier.fillMaxWidth()) }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Or try a free pattern") }
                items(DemoPatterns.ALL, key = { it.id }) { demo ->
                    Panel(onClick = { vm.importing.addDemo(demo.id) }, modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
                        PatternThumbnail(demo.pattern, key = demo.id, height = 120.dp)
                        Text(demo.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun WayTile(way: AddWay, modifier: Modifier) {
    Panel(onClick = way.onClick, modifier = modifier, color = MaterialTheme.colorScheme.primaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 72.dp)) {
            Icon(way.icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(way.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(way.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}
