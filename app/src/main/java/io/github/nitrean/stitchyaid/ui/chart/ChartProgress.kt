package io.github.nitrean.stitchyaid.ui.chart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.ProjectSummary
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.chart.ChartSession
import io.github.nitrean.stitchyaid.ui.home.ThinProgress
import java.text.NumberFormat

@Composable
internal fun ProgressSummary(vm: AppViewModel, session: ChartSession, compact: Boolean = false) {
    @Suppress("UNUSED_VARIABLE") val v = session.version // redraw on change
    val nf = NumberFormat.getIntegerInstance()
    // The same figures as Home and the project page, following marks not saved yet.
    val s = ProjectSummary(session.project, History.today(), session.tracker, doneAtStart = session.startDone)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ThinProgress(s.fraction)
        Text(
            if (compact) "${s.percent}% done · ${nf.format(s.left)} stitches to go"
            else "${nf.format(s.done)} of ${nf.format(s.total)} stitches done (${s.percent}%)",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            if (compact) "${if (s.doneToday > 0) "+${s.doneToday} today · " else ""}${s.coloursLeft} colours to go"
            else "${nf.format(s.left)} to go · ${s.coloursLeft} colours left" + if (s.doneToday > 0) " · +${s.doneToday} today" else "",
            style = MaterialTheme.typography.bodyMedium,
        )
        TimerRow(vm, session)
    }
}

/** The stitching timer: time spent this time, with a big Pause / Go on button. */
@Composable
internal fun TimerRow(vm: AppViewModel, session: ChartSession) {
    val secs = session.seconds
    val text = if (secs < 3600) "${secs / 60} minutes" else "${secs / 3600} hours ${(secs / 60) % 60} minutes"
    val running = session.timerOn && !session.timerIdle
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            (if (secs < 3600) "${secs / 60} min" else "${secs / 3600} h ${(secs / 60) % 60} min") +
                when {
                    !session.timerOn -> " · paused"
                    session.timerIdle -> " · stopped (no touch for a while)"
                    else -> " this time"
                },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).semantics { contentDescription = "Stitching time $text" },
        )
        OutlinedButton(
            onClick = vm.stitching::toggleTimer,
            modifier = Modifier.heightIn(min = 56.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) {
            Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (running) "Pause" else "Go on", style = MaterialTheme.typography.labelLarge)
        }
    }
}
