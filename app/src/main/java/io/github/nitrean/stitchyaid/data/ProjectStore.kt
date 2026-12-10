package io.github.nitrean.stitchyaid.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.nitrean.stitchyaid.core.model.Project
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

    /** Saves are written one after another, in the order they were asked for, so an older copy never lands last. */
    private val writing = Mutex()
    private suspend fun save(project: Project) = writing.withLock { repo.save(project) }

    /** Patterns to show, newest first. */
    val active: List<Project> get() = all.filter { it.deletedAt == null }.sortedByDescending { it.updatedAt }

    operator fun get(id: String): Project? = all.firstOrNull { it.id == id }
    fun exists(id: String): Boolean = all.any { it.id == id && it.deletedAt == null }

    suspend fun load() {
        // There is no Bin any more: anything left in the old one is deleted.
        repo.emptyBin()
        all = repo.loadAll()
        loaded = true
    }

    /** Adds or replaces [project] and saves it. */
    fun put(project: Project) {
        all = if (all.any { it.id == project.id }) all.map { if (it.id == project.id) project else it } else all + project
        scope.launch(NonCancellable, start = CoroutineStart.UNDISPATCHED) { save(project) }
    }

    /** Saves and waits: for a new project that is about to be opened. */
    suspend fun putNow(project: Project) {
        save(project)
        all = if (all.any { it.id == project.id }) all.map { if (it.id == project.id) project else it } else all + project
    }

    /** Changes project [id], if it exists, and saves it. */
    fun update(id: String, change: (Project) -> Project): Project? {
        val old = get(id) ?: return null
        return change(old).also { put(it) }
    }

    /** Replaces the whole list after a backup is opened; [changed] are saved. */
    suspend fun replaceAll(projects: List<Project>, changed: List<Project>) {
        for (p in changed) save(p)
        all = projects
    }

    /** Deletes a pattern, its progress and its photos for good. */
    fun delete(id: String) {
        all = all.filterNot { it.id == id }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { writing.withLock { repo.deleteForever(id) }; photos.deleteAll(id) }
    }
}
