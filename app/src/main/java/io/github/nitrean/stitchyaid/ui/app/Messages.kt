package io.github.nitrean.stitchyaid.ui.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A short message shown in a big, clear box that stays until the person taps OK. */
data class Notice(val title: String, val text: String)

/** Something to choose, with the safe choice as [no]. Tapping outside the box is the same as [no]. */
data class Question(val title: String, val text: String, val yes: String, val no: String, val onNo: () -> Unit = {}, val onYes: () -> Unit)

/** What the app tells the person: a notice to read, or what it is busy doing (design rule D-Tell). */
class Messages {
    var notice by mutableStateOf<Notice?>(null)
    var question by mutableStateOf<Question?>(null)
    var busyText by mutableStateOf<String?>(null)

    fun tell(title: String, text: String) { notice = Notice(title, text) }

    /** Shows [text] while [work] runs, and clears it after, even when the work fails. */
    suspend fun <T> busy(text: String, work: suspend () -> T): T {
        busyText = text
        try {
            return work()
        } finally {
            busyText = null
        }
    }

    /** Changes the busy text while a longer piece of work moves on to its next step. */
    fun step(text: String) { busyText = text }
}
