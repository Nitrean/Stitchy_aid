package io.github.nitrean.stitchyaid.ui.add

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.demo.DemoPattern
import io.github.nitrean.stitchyaid.core.demo.DemoPatterns
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.Panel
import io.github.nitrean.stitchyaid.ui.common.PatternThumbnail
import io.github.nitrean.stitchyaid.ui.theme.Sizes

/** The free patterns that come with Needlework (original designs). Tap one to add it. */
@Composable
fun DemosScreen(vm: AppViewModel) {
    AppScaffold(title = "Free patterns", onBack = vm::back, onHome = null) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 240.dp),
            contentPadding = PaddingValues(Sizes.ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(Sizes.Gap),
            verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Patterns that come with Needlework, free to stitch. Tap one to add it to your patterns.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(DemoPatterns.ALL, key = { it.id }) { demo -> DemoTile(demo) { vm.addDemo(demo.id) } }
        }
    }
}

@Composable
private fun DemoTile(demo: DemoPattern, onClick: () -> Unit) {
    Panel(onClick = onClick, modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PatternThumbnail(demo.pattern, key = demo.id, height = 160.dp)
            Text(demo.title, style = MaterialTheme.typography.titleMedium)
            Text(demo.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
