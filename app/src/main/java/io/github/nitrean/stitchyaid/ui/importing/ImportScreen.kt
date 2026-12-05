package io.github.nitrean.stitchyaid.ui.importing

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.io.FileKind
import io.github.nitrean.stitchyaid.core.io.ImportFormat
import io.github.nitrean.stitchyaid.core.io.ImportFormats
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.AppScaffold
import io.github.nitrean.stitchyaid.ui.common.BigButton
import io.github.nitrean.stitchyaid.ui.theme.Sizes

/**
 * Import or start new: pick the kind of file, then the file. Whatever is picked,
 * the app still checks what the file really is, so a wrong choice can't hurt.
 */
@Composable
fun ImportScreen(vm: AppViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFile(uri)
    }

    AppScaffold(title = "Import or start new", onBack = vm::back, onHome = vm::home) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 300.dp),
            contentPadding = PaddingValues(Sizes.ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(Sizes.Gap),
            verticalArrangement = Arrangement.spacedBy(Sizes.Gap),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { Heading("Start something new") }
            item(span = { GridItemSpan(maxLineSpan) }) {
                BigButton(
                    text = "New pattern from a picture",
                    subtitle = "Use a photo or drawing, then adjust filters, colours and detail",
                    icon = Icons.Filled.AddPhotoAlternate,
                    onClick = { picker.launch(arrayOf("image/*")) },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Heading("Import a pattern file") }
            item(span = { GridItemSpan(maxLineSpan) }) {
                BigButton(
                    text = "Any file: let Needlework work it out",
                    subtitle = "Not sure what kind of file you have? Pick it here",
                    icon = Icons.Filled.FileOpen,
                    onClick = { picker.launch(arrayOf("*/*")) },
                )
            }
            items(ImportFormats.ALL, key = { it.kind.name }) { format ->
                FormatCard(format) {
                    // Android often labels pattern files as "binary data", so always allow every file
                    // alongside the format's own types; the app checks the contents anyway.
                    picker.launch((format.mimeTypes + "application/octet-stream").distinct().toTypedArray().let {
                        if (format.kind == FileKind.IMAGE || format.kind == FileKind.PDF) it else it + "*/*"
                    })
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
}

@Composable
private fun FormatCard(format: ImportFormat, onClick: () -> Unit) {
    val icon: ImageVector = when (format.kind) {
        FileKind.PDF -> Icons.Filled.PictureAsPdf
        FileKind.IMAGE -> Icons.Filled.Image
        FileKind.CSV_GRID -> Icons.Filled.GridOn
        FileKind.STITCHY_PROJECT -> Icons.Filled.Restore
        else -> if (format.readable) Icons.Filled.Description else Icons.Filled.SearchOff
    }
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (format.readable) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.background,
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(format.title, style = MaterialTheme.typography.titleMedium)
                Text(format.description, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
