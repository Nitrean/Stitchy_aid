package io.github.nitrean.stitchyaid.core.io

import io.github.nitrean.stitchyaid.core.model.DayProgress
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.progress.CellSet
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker

/**
 * What opening a backup does to the projects already here (docs/ARCHITECTURE.md, rule S3): nothing
 * stitched, noted or photographed in either copy is lost.
 */
object BackupMerge {
    /**
     * [projects] is the whole list afterwards and [changed] the ones to save. [copies] gives the new id of
     * a backup's project that had to be kept beside the one here.
     */
    class Result(val projects: List<Project>, val changed: List<Project>, val added: Int, val updated: Int, val unchanged: Int, val copies: Map<String, String>)

    /**
     * Brings [incoming] projects into [existing]. A project that isn't here yet is added. For one that is,
     * the stitches done in both copies are put together. When squares have moved in one of them (rows
     * removed, say) that can't be done, and the backup's copy becomes a pattern of its own.
     */
    fun merge(existing: List<Project>, incoming: List<Project>): Result {
        val byId = LinkedHashMap<String, Project>()
        for (p in existing) byId[p.id] = p
        val changed = LinkedHashSet<String>()
        val copies = HashMap<String, String>()
        var added = 0; var updated = 0; var unchanged = 0
        for (theirs in incoming) {
            val ours = byId[theirs.id]
            if (ours == null) {
                byId[theirs.id] = theirs.copy(deletedAt = null)
                changed += theirs.id
                added++
                continue
            }
            val merged = when {
                sameLayout(ours, theirs) -> combine(ours, theirs)
                // Nothing would be lost by leaving the other copy out, or by taking it over.
                stitchesDone(theirs) == 0 && theirs.updatedAt <= ours.updatedAt -> withPhotosOf(ours, theirs)
                stitchesDone(ours) == 0 && theirs.updatedAt > ours.updatedAt -> withPhotosOf(theirs, ours)
                else -> {
                    val id = "${theirs.id}-${theirs.updatedAt.toString(36)}"
                    copies[theirs.id] = id
                    if (id !in byId) {
                        byId[id] = theirs.copy(id = id, deletedAt = null, pattern = theirs.pattern.copy(title = "${theirs.pattern.title} (from backup)"))
                        changed += id
                        added++
                    } else unchanged++
                    continue
                }
            }
            if (sameContent(ours, merged)) unchanged++
            else {
                byId[theirs.id] = merged.copy(deletedAt = null, updatedAt = maxOf(ours.updatedAt, theirs.updatedAt) + 1)
                changed += theirs.id
                updated++
            }
        }
        return Result(byId.values.toList(), changed.map(byId::getValue), added, updated, unchanged, copies)
    }

    private fun stitchesDone(p: Project) = listOf(p.doneCells, p.donePartials, p.doneBackstitches, p.doneKnots).sumOf { CellSet(it).count() }

    /** Whether a square means the same stitch in both copies. */
    private fun sameLayout(a: Project, b: Project): Boolean {
        val p = a.pattern; val q = b.pattern
        if (a.layoutAt != b.layoutAt || p.width != q.width || p.height != q.height) return false
        // Copies from before [Project.layoutAt] was kept may still have been mirrored: then the colours don't line up.
        val pairs = HashMap<Pair<Int, Int>, Int>()
        for (i in p.cells.indices) if (p.cells[i] >= 0 || q.cells[i] >= 0) pairs.merge(p.cells[i] to q.cells[i], 1, Int::plus)
        val all = pairs.values.sum()
        val agreeing = pairs.entries.groupBy { it.key.first }.filterKeys { it >= 0 }.values.sumOf { of -> of.filter { it.key.second >= 0 }.maxOfOrNull { it.value } ?: 0 }
        return agreeing >= all * 0.9
    }

    private fun combine(ours: Project, theirs: Project): Project {
        // The pattern as it was last fixed or recoloured; failing that, the copy used last.
        val theirsLeads = compareValuesBy(theirs, ours, Project::editedAt, Project::updatedAt) > 0
        val base = if (theirsLeads) theirs else ours
        val other = if (theirsLeads) ours else theirs
        val p = base.pattern; val q = other.pattern
        val full = CellSet(base.doneCells)
        CellSet(other.doneCells).forEach { if (p.cells.getOrElse(it) { Pattern.EMPTY } >= 0) full.set(it, true) }
        val out = base.copy(
            doneCells = full.toWords(),
            donePartials = combineList(p.partials, base.donePartials, q.partials, other.donePartials) { listOf(it.x, it.y, it.kind) },
            doneBackstitches = combineList(p.backstitches, base.doneBackstitches, q.backstitches, other.doneBackstitches) { listOf(it.x1, it.y1, it.x2, it.y2) },
            doneKnots = combineList(p.knots, base.doneKnots, q.knots, other.doneKnots) { listOf(it.x, it.y, it.kind) },
            createdAt = minOf(base.createdAt, other.createdAt),
            history = combineHistory(base.history, other.history, full.count()),
            chartNotes = (base.chartNotes + other.chartNotes).distinctBy { Triple(it.x, it.y, it.text) },
        )
        val finished = ProgressTracker(out).everythingDone
        return withPhotosOf(out.copy(finishedAt = if (finished) listOfNotNull(base.finishedAt, other.finishedAt).minOrNull() ?: maxOf(base.updatedAt, other.updatedAt) else null), other)
    }

    private fun withPhotosOf(p: Project, other: Project): Project =
        p.copy(photos = (p.photos + other.photos).distinctBy { it.file }.sortedBy { it.takenAt })

    /** Done marks are kept by place in a list, and the two lists may differ after a fix: stitches are matched by where they are. */
    private fun <T> combineList(items: List<T>, done: LongArray, otherItems: List<T>, otherDone: LongArray, place: (T) -> Any): LongArray {
        // Two stitches can share a place: the first here is the first there.
        fun keys(list: List<T>): List<Any> {
            val seen = HashMap<Any, Int>()
            return list.map { item -> place(item).let { k -> k to seen.merge(k, 1, Int::plus) } }
        }
        val out = CellSet(done)
        val theirs = CellSet(otherDone)
        val doneThere = keys(otherItems).filterIndexedTo(HashSet()) { i, _ -> i in theirs }
        keys(items).forEachIndexed { i, k -> if (k in doneThere) out.set(i, true) }
        return out.toWords()
    }

    /**
     * Each day keeps the higher of the two totals. Stitches done apart on two devices add up to [done];
     * they are counted on the last day in the record, so they don't show as done today.
     */
    private fun combineHistory(a: List<DayProgress>, b: List<DayProgress>, done: Int): List<DayProgress> {
        val days = (a + b).map { it.day }.distinct().sorted().map { day ->
            DayProgress(day, maxOf(History.doneBy(a, day), History.doneBy(b, day)), maxOf(History.minutesOn(a, day), History.minutesOn(b, day)))
        }
        val last = days.lastOrNull() ?: return days
        return if (last.done < done) days.dropLast(1) + last.copy(done = done) else days
    }

    /** Whether the two hold the same things, whenever they were saved. */
    private fun sameContent(a: Project, b: Project): Boolean =
        (a.pattern === b.pattern || a.editedAt == b.editedAt && ProjectCodec.samePattern(a.pattern, b.pattern)) &&
            sameBits(a.doneCells, b.doneCells) && sameBits(a.donePartials, b.donePartials) &&
            sameBits(a.doneBackstitches, b.doneBackstitches) && sameBits(a.doneKnots, b.doneKnots) &&
            a.view == b.view && a.plan == b.plan && a.history == b.history && a.chartNotes == b.chartNotes && a.photos == b.photos &&
            a.dailyGoal == b.dailyGoal && a.goalPeriod == b.goalPeriod && a.finishedAt == b.finishedAt

    private fun sameBits(a: LongArray, b: LongArray) = CellSet(a).toWords().contentEquals(CellSet(b).toWords())
}
