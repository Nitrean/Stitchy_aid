package io.github.nitrean.stitchyaid.core.progress

import io.github.nitrean.stitchyaid.core.model.DayProgress
import io.github.nitrean.stitchyaid.core.model.GoalPeriod

/** Progress over the weeks, from the daily totals saved with a project. */
object History {
    /** Today as a day number (days since 1 January 1970 in local time), the way the history counts days. */
    fun today(now: Long = System.currentTimeMillis(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long =
        Math.floorDiv(now + zone.getOffset(now), 86_400_000L)

    /**
     * Keeps today's total up to date, adding a new day when needed, and adds [addMinutes] of stitching
     * time to today. Every day is kept, so the history never resets.
     */
    fun record(history: List<DayProgress>, day: Long, done: Int, addMinutes: Int = 0): List<DayProgress> {
        val last = history.lastOrNull()
        val extra = addMinutes.coerceAtLeast(0)
        return when {
            last == null -> if (done == 0 && extra == 0) history else listOf(DayProgress(day, done, extra))
            last.day == day -> if (last.done == done && extra == 0) history else history.dropLast(1) + DayProgress(day, done, last.minutes + extra)
            last.day < day -> if (last.done == done && extra == 0) history else history + DayProgress(day, done, extra)
            else -> history // The clock went back; leave the record alone.
        }
    }

    /** Minutes spent stitching in total. */
    fun totalMinutes(history: List<DayProgress>): Int = history.sumOf { it.minutes }

    /** Minutes spent stitching on [day]. */
    fun minutesOn(history: List<DayProgress>, day: Long): Int = history.lastOrNull { it.day == day }?.minutes ?: 0

    /** The first day anything was stitched or timed, or null. */
    fun firstDay(history: List<DayProgress>): Long? = history.firstOrNull { it.done > 0 || it.minutes > 0 }?.day

    /**
     * Stitches per calendar day lately: what was done over the last [window] days (or since the
     * first day, if that is more recent) divided by those days. 0 when nothing was done.
     */
    fun recentPace(history: List<DayProgress>, today: Long, window: Int = 28): Double {
        val first = firstDay(history) ?: return 0.0
        val from = maxOf(first - 1, today - window)
        val days = (today - from).coerceAtLeast(1)
        val done = (doneBy(history, today) - doneBy(history, from)).coerceAtLeast(0)
        return done.toDouble() / days
    }

    /**
     * The day the pattern should be finished at the recent pace, or null when there is no pace yet
     * (or it's already finished). [left] is the stitches still to do.
     */
    fun estimatedFinish(history: List<DayProgress>, today: Long, left: Int): Long? {
        if (left <= 0) return null
        val pace = recentPace(history, today)
        if (pace <= 0.0) return null
        val days = kotlin.math.ceil(left / pace).toLong()
        if (days > 365L * 100) return null
        return today + days
    }

    /** Stitches an hour, from the days with time recorded; 0 when no time has been recorded. */
    fun stitchesPerHour(history: List<DayProgress>): Int {
        var minutes = 0
        var stitches = 0
        var prev = 0
        for (d in history) {
            if (d.minutes > 0) {
                minutes += d.minutes
                stitches += (d.done - prev).coerceAtLeast(0)
            }
            prev = d.done
        }
        return if (minutes < 10) 0 else (stitches * 60L / minutes).toInt()
    }

    /** Stitches done on each day of the month holding [anyDay], from the 1st: for the stitching calendar. */
    fun month(history: List<DayProgress>, anyDay: Long): List<Int> {
        val first = java.time.LocalDate.ofEpochDay(anyDay).withDayOfMonth(1)
        val start = first.toEpochDay()
        return (0 until first.lengthOfMonth()).map { doneOn(history, start + it) }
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

    /**
     * Days in a row with some stitching, ending today, or yesterday while nothing is stitched yet
     * today, so the count doesn't drop to 0 every morning.
     */
    fun streak(history: List<DayProgress>, today: Long): Int {
        var n = 0
        var day = if (doneOn(history, today) > 0) today else today - 1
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

    /** First day of the day, week (Monday) or month that holds [day]. */
    fun periodStart(day: Long, period: GoalPeriod): Long = when (period) {
        GoalPeriod.DAY -> day
        GoalPeriod.WEEK -> day - Math.floorMod(day + 3, 7L) // 1 January 1970 was a Thursday.
        GoalPeriod.MONTH -> java.time.LocalDate.ofEpochDay(day).withDayOfMonth(1).toEpochDay()
    }

    /** Stitches done so far in the day, week or month that holds [today]. */
    fun doneInPeriod(history: List<DayProgress>, today: Long, period: GoalPeriod): Int =
        (doneBy(history, today) - doneBy(history, periodStart(today, period) - 1)).coerceAtLeast(0)

    /**
     * Days, weeks or months in a row the [goal] was met. The current one counts once it's met;
     * until then the run up to the last one still stands, so the count doesn't drop every morning.
     */
    fun goalStreak(history: List<DayProgress>, today: Long, goal: Int, period: GoalPeriod = GoalPeriod.DAY): Int {
        if (goal <= 0) return 0
        var end = today
        if (doneInPeriod(history, end, period) < goal) end = periodStart(end, period) - 1
        var n = 0
        while (n < 3650 && doneInPeriod(history, end, period) >= goal) {
            n++
            end = periodStart(end, period) - 1
        }
        return n
    }
}
