package io.github.nitrean.stitchyaid.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.model.Project
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The one source of truth for projects in memory (docs/ARCHITECTURE.md, rule S1): the list the
 * screens show, kept in step with the files on the device. Every change to a project goes
 * through [put], which updates the list and saves.
 */
class ProjectStore(private val repo: ProjectRepository, private val photos: PhotoStore, private val scope: CoroutineScope) {
    var all by mutableStateOf<List<Project>>(emptyList())
        private set
    var loaded by mutableStateOf(false)
        private set

    /** Ids of projects whose file couldn't be read, until something is done about them. */
    var damaged by mutableStateOf<List<String>>(emptyList())
        private set

    /** Told when a save fails, once until everything is saved again. */
    var onSaveFailed: () -> Unit = {}

    /** Projects whose newest changes are only in memory, because saving failed. */
    private val unsaved = LinkedHashSet<String>()

    /** Saves are written one after another, in the order they were asked for, so an older copy never lands last. */
    private val writing = Mutex()

    /** False when it couldn't be written; the project then stays in memory and [saveAgain] tries again. */
    private suspend fun save(project: Project): Boolean = writing.withLock {
        try {
            repo.save(project)
            unsaved -= project.id
            true
        } catch (e: IOException) {
            if (unsaved.isEmpty()) onSaveFailed()
            unsaved += project.id
            false
        }
    }

    /** Patterns to show, newest first. */
    val active: List<Project> get() = all.filter { it.deletedAt == null }.sortedByDescending { it.updatedAt }

    operator fun get(id: String): Project? = all.firstOrNull { it.id == id }
    fun exists(id: String): Boolean = all.any { it.id == id && it.deletedAt == null }

    suspend fun load() {
        val read = repo.loadAll()
        all = read.projects
        damaged = read.damaged
        loaded = true
    }

    private fun show(project: Project) {
        all = if (all.any { it.id == project.id }) all.map { if (it.id == project.id) project else it } else all + project
    }

    /** Adds or replaces [project] and saves it. */
    fun put(project: Project) {
        show(project)
        scope.launch(NonCancellable, start = CoroutineStart.UNDISPATCHED) { save(project) }
    }

    /** Saves and waits: for a new project that is about to be opened. False when it is only in memory. */
    suspend fun putNow(project: Project): Boolean {
        show(project)
        return save(project)
    }

    /** Tries again to save what couldn't be saved before. */
    fun saveAgain() = unsaved.toList().mapNotNull(::get).forEach(::put)

    /** Changes project [id], if it exists, and saves it. */
    fun update(id: String, change: (Project) -> Project): Project? {
        val old = get(id) ?: return null
        return change(old).also { put(it) }
    }

    /** Replaces the whole list after a backup is opened; [changed] are saved. */
    suspend fun replaceAll(projects: List<Project>, changed: List<Project>) {
        all = projects
        for (p in changed) if (save(p)) damaged = damaged - p.id
    }

    /** Puts the files of damaged projects aside; [mended] copies take their place. */
    suspend fun settleDamaged(ids: Collection<String>, mended: List<Project> = emptyList()) {
        for (id in ids) repo.setAside(id)
        damaged = damaged - ids.toSet()
        for (p in mended) putNow(p)
    }

    /** Deletes a pattern, its progress and its photos for good. */
    fun delete(id: String) {
        all = all.filterNot { it.id == id }
        unsaved -= id
        scope.launch(start = CoroutineStart.UNDISPATCHED) { writing.withLock { repo.deleteForever(id); unsaved -= id }; photos.deleteAll(id) }
    }
}
