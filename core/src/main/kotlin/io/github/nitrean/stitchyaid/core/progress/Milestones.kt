package io.github.nitrean.stitchyaid.core.progress

/**
 * When to say "Well done": the whole pattern finished (every stitch of every kind, rule D2), or one
 * colour's full stitches finished. Compare the state before a change with the state after it.
 */
object Milestones {
    /** What is finished at one moment. */
    data class State(val finished: Boolean, val finishedColours: Set<Int>)

    sealed interface Event {
        data object PatternFinished : Event
        data class ColourFinished(val color: Int) : Event
    }

    fun state(tracker: ProgressTracker) = State(tracker.everythingDone, tracker.finishedColours())

    /**
     * The celebration a change from [before] to [after] earns, or null. Finishing the pattern wins;
     * a colour finished by the same tap isn't cheered separately.
     */
    fun after(before: State, after: State): Event? = when {
        after.finished && !before.finished -> Event.PatternFinished
        after.finished -> null
        else -> (after.finishedColours - before.finishedColours).minOrNull()?.let { Event.ColourFinished(it) }
    }
}
