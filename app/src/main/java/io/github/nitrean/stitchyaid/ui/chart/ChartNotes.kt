package io.github.nitrean.stitchyaid.ui.chart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.chart.ChartSession
import io.github.nitrean.stitchyaid.ui.common.LabelButton

/** The notes pinned to the chart: show one, delete one, or pin a new one. */
@Composable
internal fun NotesList(vm: AppViewModel, session: ChartSession, viewport: ChartViewport, onViewChanged: () -> Unit, modifier: Modifier, onDone: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = session.version
    val notes = session.project.chartNotes
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (notes.isEmpty()) Text("Pin a reminder to a square, such as \"1 strand here\".", style = MaterialTheme.typography.bodyMedium)
        for (n in notes) {
            Surface(shape = RoundedCornerShape(12.dp), color = NOTE_YELLOW, contentColor = Color.Black, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(n.text, style = MaterialTheme.typography.bodyLarge)
                        Text("Column ${n.x + 1}, row ${n.y + 1}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = {
                        viewport.zoomToCell(n.x + 0.5f, n.y + 0.5f, COMFORTABLE_CELL_DP)
                        onViewChanged()
                        onDone()
                    }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Show", color = Color.Black) }
                    TextButton(onClick = { session.noteCell = session.project.pattern.index(n.x, n.y) }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Edit", color = Color.Black) }
                }
            }
        }
        LabelButton("Pin a note", Icons.Filled.EditNote, { vm.stitching.startNote(); onDone() }, outlined = false)
    }
}

/** Write (or change, or remove) the note for the square that was tapped. */
@Composable
internal fun NoteDialog(vm: AppViewModel, session: ChartSession) {
    val cell = session.noteCell
    val p = session.project.pattern
    val x = cell % p.width
    val y = cell / p.width
    val existing = session.project.chartNotes.firstOrNull { it.x == x && it.y == y }
    var text by remember(cell) { mutableStateOf(existing?.text ?: "") }
    AlertDialog(
        onDismissRequest = { session.noteCell = -1 },
        title = { Text(if (existing == null) "New note" else "Note", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Column ${x + 1}, row ${y + 1}", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(500) },
                    textStyle = MaterialTheme.typography.titleMedium,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { vm.stitching.saveNote(cell, text) }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Save", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (existing != null) {
                    OutlinedButton(onClick = { vm.stitching.saveNote(cell, "") }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Delete", style = MaterialTheme.typography.labelLarge) }
                }
                OutlinedButton(onClick = { session.noteCell = -1 }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Cancel", style = MaterialTheme.typography.labelLarge) }
            }
        },
    )
}

/** The colour of notes on the chart and in the list, like a paper sticky note. */
internal val NOTE_YELLOW = Color(0xFFFFE680)
