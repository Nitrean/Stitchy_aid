package io.github.nitrean.stitchyaid.ui.app

import androidx.compose.runtime.snapshotFlow
import io.github.nitrean.stitchyaid.core.io.Draft
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps one piece of unfinished work saved while its screen is open: [state] is read again after every
 * change (it must only read observable state), and is null while there is nothing to keep yet.
 */
class DraftKeeper(private val s: AppServices, private val kind: LastSession.Kind, val id: String = UUID.randomUUID().toString(), private val state: (id: String) -> Draft?) {
    private var job: Job? = null
    private var saved: Draft? = null
    private var told = false
    private var announced = false

    /** There is something to continue later. */
    val hasWork: Boolean get() = announced

    /** Starts saving: a moment after each change, and when [saveNow] is called. */
    fun start() {
        job?.cancel()
        saveNow()
        job = s.scope.launch {
            snapshotFlow { state(id) }.collectLatest {
                delay(SAVE_DELAY_MS)
                saveNow()
            }
        }
    }

    fun saveNow() {
        val now = state(id) ?: return
        if (now == saved) return
        saved = now
        if (!announced) s.nav.working(kind, id)
        announced = true
        s.scope.launch(NonCancellable, start = CoroutineStart.UNDISPATCHED) { attempt { s.drafts.save(now.copy(savedAt = System.currentTimeMillis())) } }
    }

    /** Keeps a picture or PDF beside the choices, under [name]. False when there is no room for it. */
    suspend fun keep(name: String, bytes: ByteArray): Boolean = attempt { s.drafts.putFile(id, name, bytes) }

    suspend fun drop(name: String) = s.drafts.deleteFile(id, name)

    private suspend fun attempt(write: suspend () -> Unit): Boolean {
        try {
            write()
            return true
        } catch (e: IOException) {
            saved = null
            if (!told) s.tellNoRoom()
            told = true
            return false
        }
    }

    /** The screen is being left: the work stays, to continue later. */
    fun close() {
        if (job != null) saveNow()
        job?.cancel()
        job = null
    }

    /** A pattern was made of it, or it was thrown away. */
    suspend fun discard() {
        job?.cancel()
        job = null
        s.drafts.delete(id)
    }

    private companion object {
        const val SAVE_DELAY_MS = 700L
    }
}
