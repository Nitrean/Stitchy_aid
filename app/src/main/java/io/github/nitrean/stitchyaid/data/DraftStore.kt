package io.github.nitrean.stitchyaid.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.io.Draft
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Unfinished work: photos being turned into a pattern, and scans. One folder each, with the pictures as
 * they were opened and the choices made so far, until a pattern is made of it or it is thrown away.
 */
class DraftStore(private val dir: File) {
    /** Newest first. */
    var all by mutableStateOf<List<Draft>>(emptyList())
        private set

    private val lock = Mutex()
    private val gone = HashSet<String>()

    operator fun get(id: String): Draft? = all.firstOrNull { it.id == id }

    private fun file(id: String, name: String) = File(File(dir, id), name)

    suspend fun load() {
        all = withContext(Dispatchers.IO) {
            dir.listFiles().orEmpty().mapNotNull { folder ->
                val f = File(folder, CHOICES)
                // A picture without choices: the app was closed at the moment it was opened.
                if (!f.exists()) { folder.deleteRecursively(); null } else runCatching { f.readText() }.getOrNull()?.let(Draft::decode)
            }.sortedByDescending { it.savedAt }
        }
    }

    /** Throws an IOException when there is no room for it. */
    suspend fun putFile(id: String, name: String, bytes: ByteArray) = lock.withLock {
        if (id !in gone) withContext(Dispatchers.IO) { writeWhole(file(id, name), bytes) }
    }

    suspend fun readFile(id: String, name: String): ByteArray? = withContext(Dispatchers.IO) { runCatching { file(id, name).readBytes() }.getOrNull() }

    suspend fun deleteFile(id: String, name: String) = lock.withLock { withContext(Dispatchers.IO) { file(id, name).delete() } }

    /** Throws an IOException when it can't be written. */
    @Throws(IOException::class)
    suspend fun save(draft: Draft) = lock.withLock {
        if (draft.id in gone) return@withLock
        withContext(Dispatchers.IO) { writeWhole(file(draft.id, CHOICES), Draft.encode(draft).toByteArray()) }
        all = listOf(draft) + all.filterNot { it.id == draft.id }
    }

    /** Throws unfinished work away. A save still on its way doesn't bring it back. */
    suspend fun delete(id: String) = lock.withLock {
        gone += id
        all = all.filterNot { it.id == id }
        withContext(Dispatchers.IO) { File(dir, id).deleteRecursively() }
    }

    private companion object {
        const val CHOICES = "draft.json"
    }
}
