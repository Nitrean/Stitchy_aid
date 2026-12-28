package io.github.nitrean.stitchyaid.data

import io.github.nitrean.stitchyaid.core.io.PatternReadException
import io.github.nitrean.stitchyaid.core.io.ProjectCodec
import io.github.nitrean.stitchyaid.core.model.Project
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Stores each project as one JSON file in the app's private storage. Patterns never leave the device. */
class ProjectRepository(private val dir: File) {
    private val lock = Mutex()

    private fun fileFor(id: String) = File(dir, "$id.json")

    /** Every project that could be read, and the ids of those whose file is damaged. */
    class Loaded(val projects: List<Project>, val damaged: List<String>)

    /** Reads every project. There is no Bin any more: what an older version left in it is deleted. */
    suspend fun loadAll(): Loaded = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val damaged = ArrayList<String>()
        val projects = dir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { f ->
            try {
                ProjectCodec.decode(f.readText()).takeIf { it.deletedAt == null }.also { if (it == null) f.delete() }
            } catch (e: IOException) {
                if (f.exists()) damaged += f.nameWithoutExtension
                null
            } catch (e: PatternReadException) {
                damaged += f.nameWithoutExtension
                null
            }
        }
        Loaded(projects, damaged)
    }

    /** Throws an IOException when it can't be written (the device is full, say); the copy saved before is then still there. */
    suspend fun save(project: Project) = withContext(Dispatchers.IO) {
        lock.withLock { writeWhole(fileFor(project.id), ProjectCodec.encode(project).toByteArray()) }
    }

    suspend fun deleteForever(id: String) = withContext(Dispatchers.IO) {
        lock.withLock { fileFor(id).delete() }
    }

    /** Takes a damaged project out of the way without throwing it out, so it isn't reported again. */
    suspend fun setAside(id: String) = withContext(Dispatchers.IO) {
        lock.withLock { fileFor(id).renameTo(File(dir, "$id.damaged")) }
    }
}
