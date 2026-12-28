package io.github.nitrean.stitchyaid.ui.chart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.ProjectSummary
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.common.LabelButton
import java.text.NumberFormat
import kotlin.math.min

/** "50% · 73 to go · +12 today": the same figures as Patterns and the pattern's page, following marks not saved yet. */
@Composable
internal fun progressLine(session: ChartSession): String {
    @Suppress("UNUSED_VARIABLE") val v = session.version // redraw on change
    val nf = NumberFormat.getIntegerInstance()
    val s = chartSummary(session)
    return "${s.percent}% · ${nf.format(s.left)} to go" + if (s.doneToday > 0) " · +${nf.format(s.doneToday)} today" else ""
}

internal fun chartSummary(session: ChartSession) =
    ProjectSummary(session.project, History.today(), session.tracker, doneAtStart = session.startDone)

/** The stitching timer: time spent this time, with Pause or Go on. */
@Composable
internal fun TimerRow(vm: AppViewModel, session: ChartSession) {
    val secs = session.seconds
    val running = session.timerOn && !session.timerIdle
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Filled.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f)) {
            Text(if (secs < 3600) "${secs / 60} min" else "${secs / 3600} h ${(secs / 60) % 60} min", style = MaterialTheme.typography.titleSmall)
            Text(
                when {
                    !session.timerOn -> "Paused"
                    session.timerIdle -> "Stopped, no touch for a while"
                    else -> "Stitching this time"
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
        LabelButton(if (running) "Pause" else "Go on", if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, vm.stitching::toggleTimer, outlined = true)
    }
}
