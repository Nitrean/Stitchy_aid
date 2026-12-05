package io.github.nitrean.stitchyaid.ui.add

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.demo.DemoPattern
import io.github.nitrean.stitchyaid.core.demo.DemoPatterns
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.BigButton
import io.github.nitrean.stitchyaid.ui.common.PatternThumbnail
import io.github.nitrean.stitchyaid.ui.theme.Sizes

/**
 * Add new: one button for any pattern file (Needlework works out what kind it is,
 * so nobody needs to know about file types), one for pictures, and ready-made demos.
 */
@Composable
fun AddScreen(vm: AppViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFile(uri)
    }

    AppScaffold(title = "Add new", onBack = vm::back, onHome = vm::home) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 220.dp),
            contentPadding = PaddingValues(Sizes.ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(Sizes.Gap),
            verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                BigButton(
                    text = "Add a pattern",
                    subtitle = "Pick a pattern you downloaded or were sent, or a PDF. Needlework works out the rest.",
                    icon = Icons.Filled.FileOpen,
                    onClick = { picker.launch(arrayOf("*/*")) },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                BigButton(
                    text = "Make a pattern from a photo",
                    subtitle = "Pick a photo or drawing, then adjust how it looks",
                    icon = Icons.Filled.AddPhotoAlternate,
                    onClick = { picker.launch(arrayOf("image/*")) },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Or start with one of ours", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                    Text("Free patterns that come with Needlework. Tap one to start stitching.", style = MaterialTheme.typography.bodyMedium)
                }
            }
            items(DemoPatterns.ALL, key = { it.id }) { demo -> DemoTile(demo) { vm.addDemo(demo.id) } }
        }
    }
}

@Composable
private fun DemoTile(demo: DemoPattern, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PatternThumbnail(demo.pattern, key = demo.id, height = 150.dp)
            Text(demo.title, style = MaterialTheme.typography.titleMedium)
            Text(demo.description, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
