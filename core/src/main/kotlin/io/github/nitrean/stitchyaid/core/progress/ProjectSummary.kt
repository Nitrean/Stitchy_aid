package io.github.nitrean.stitchyaid.core.progress

import io.github.nitrean.stitchyaid.core.model.Project

/**
 * Every figure shown about a project's progress, worked out in one place so Home, the project
 * page and the Stitcher always agree (docs/ARCHITECTURE.md, "Progress figures").
 *
 * [today] is a day number as [History] counts days. [tracker] may be passed when the project is
 * open in the Stitcher, so the figures follow marks that aren't saved yet.
 */
class ProjectSummary(
    project: Project,
    val today: Long,
    tracker: ProgressTracker = ProgressTracker(project),
    /** Full stitches done when the Stitcher was opened: "today" for a project with no history yet. */
    doneAtStart: Int = 0,
) {
    private val history = project.history

    // ---- Full stitches (rule D2: "stitches") ----
    val total: Int = tracker.totalStitches
    val done: Int = tracker.doneStitches
    val left: Int get() = total - done
    val percent: Int = if (total == 0) 0 else (done * 100L / total).toInt().coerceIn(0, 100)
    val fraction: Float get() = percent / 100f
    val colours: List<ColorProgress> = tracker.colorProgress().filter { it.total > 0 }
    val coloursFinished: Int = colours.count { it.isFinished }
    val coloursLeft: Int get() = colours.size - coloursFinished

    // ---- The other kinds of stitch ----
    val parts: Int = project.pattern.partials.size
    val partsDone: Int = tracker.donePartialCount
    val lines: Int = project.pattern.backstitches.size
    val linesDone: Int = tracker.doneBackstitchCount
    val knots: Int = project.pattern.knots.size
    val knotsDone: Int = tracker.doneKnotCount

    /** Every stitch of every kind ticked (rule D2: "finished"). */
    val finished: Boolean = tracker.everythingDone

    /** Nothing ticked yet, of any kind. */
    val notStarted: Boolean = done == 0 && partsDone == 0 && linesDone == 0 && knotsDone == 0

    /** Which list on the Patterns screen it belongs in. */
    val stage: Stage get() = when {
        finished -> Stage.FINISHED
        notStarted -> Stage.NOT_STARTED
        else -> Stage.STITCHING
    }

    enum class Stage { STITCHING, NOT_STARTED, FINISHED }

    // ---- Over time ----
    /** Full stitches done today: now, less what was done by the end of yesterday. */
    val doneToday: Int = (done - if (history.isEmpty()) doneAtStart else History.doneBy(history, today - 1)).coerceAtLeast(0)
    /** Stitches in each of the last 8 weeks, oldest first; the last is the 7 days up to today. */
    val weeks: List<Int> = History.weekly(history, today, 8)
    val thisWeek: Int get() = weeks.last()
    val streak: Int = History.streak(history, today)
    val daysStitched: Int = History.daysStitched(history)
    val periodDone: Int = History.doneInPeriod(history, today, project.goalPeriod)
    val goalStreak: Int = History.goalStreak(history, today, project.dailyGoal, project.goalPeriod)
    val minutes: Int = History.totalMinutes(history)
    val minutesToday: Int = History.minutesOn(history, today)
    val perHour: Int = History.stitchesPerHour(history)
    val firstDay: Long? = History.firstDay(history)
    val finishBy: Long? = History.estimatedFinish(history, today, left)
}
