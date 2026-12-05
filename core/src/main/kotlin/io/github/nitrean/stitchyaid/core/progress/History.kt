package io.github.nitrean.stitchyaid.core.progress

import io.github.nitrean.stitchyaid.core.model.DayProgress

/** Progress over the weeks, from the daily totals saved with a project. */
object History {
    /** Keeps today's total up to date, adding a new day when needed. At most about two years are kept. */
    fun record(history: List<DayProgress>, day: Long, done: Int): List<DayProgress> {
        val last = history.lastOrNull()
        val updated = when {
            last == null -> if (done == 0) history else listOf(DayProgress(day, done))
            last.day == day -> if (last.done == done) history else history.dropLast(1) + DayProgress(day, done)
            last.day < day -> if (last.done == done) history else history + DayProgress(day, done)
            else -> history // The clock went back; leave the record alone.
        }
        return if (updated.size > 800) updated.takeLast(800) else updated
    }

    /** Total done at the end of [day]: the last record on or before it. */
    fun doneBy(history: List<DayProgress>, day: Long): Int = history.lastOrNull { it.day <= day }?.done ?: 0

    /**
     * Stitches done in each of the last [weeks] weeks, oldest first, the last one being the
     * 7 days up to and including [today]. Unpicked stitches can make a week negative; it shows as 0.
     */
    fun weekly(history: List<DayProgress>, today: Long, weeks: Int = 8): List<Int> =
        (weeks - 1 downTo 0).map { w ->
            val end = today - w * 7L
            (doneBy(history, end) - doneBy(history, end - 7)).coerceAtLeast(0)
        }

    /** Days in a row, up to today, with some stitching. */
    fun streak(history: List<DayProgress>, today: Long): Int {
        var n = 0
        var day = today
        while (doneBy(history, day) > doneBy(history, day - 1)) { n++; day-- }
        return n
    }

    /** Days with any stitching in total. */
    fun daysStitched(history: List<DayProgress>): Int {
        var prev = 0; var n = 0
        for (d in history) { if (d.done > prev) n++; prev = d.done }
        return n
    }

    /** Stitches done on [day] alone. */
    fun doneOn(history: List<DayProgress>, day: Long): Int = (doneBy(history, day) - doneBy(history, day - 1)).coerceAtLeast(0)

    /**
     * Days in a row the daily [goal] was met. Today counts once it's met; until then the run
     * up to yesterday still stands, so the count doesn't drop to 0 every morning.
     */
    fun goalStreak(history: List<DayProgress>, today: Long, goal: Int): Int {
        if (goal <= 0) return 0
        var day = if (doneOn(history, today) >= goal) today else today - 1
        var n = 0
        while (doneOn(history, day) >= goal && n < 3650) { n++; day-- }
        return n
    }
}
