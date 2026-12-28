package io.github.nitrean.stitchyaid.core.io

import java.time.LocalDate

/** The rules of the automatic backup: when one is due, what it is called, and which old ones go. */
object AutoBackup {
    private const val NAME = "Needlework automatic"

    /** On one day the backup is made again at most this often, so a day of stitching isn't at risk until tomorrow. */
    private const val AGAIN_AFTER_MS = 4 * 60 * 60 * 1000L

    /** Old backups go once there are more than [KEEP], or together they take more than [KEEP_BYTES]. The newest [KEEP_ALWAYS] stay. */
    private const val KEEP = 7
    private const val KEEP_ALWAYS = 2
    private const val KEEP_BYTES = 500L * 1024 * 1024

    /** One automatic backup where backups are kept. [ref] is how the app finds it again. */
    data class Saved<T>(val ref: T, val name: String, val at: Long, val bytes: Long)

    fun fileName(day: LocalDate): String = "$NAME $day.${Backup.EXTENSION}"

    /** Whether the app made the file by itself; it never deletes any other. */
    fun isOne(name: String): Boolean = name.startsWith("$NAME ") && name.endsWith(".${Backup.EXTENSION}")

    fun due(lastAt: Long, now: Long, dayOf: (Long) -> Long): Boolean =
        lastAt <= 0L || now < lastAt || now - lastAt >= AGAIN_AFTER_MS || dayOf(now) != dayOf(lastAt)

    /** What to delete after a new backup was saved: earlier ones of the same day, then the oldest. */
    fun <T> outdated(saved: List<Saved<T>>, dayOf: (Long) -> Long): List<Saved<T>> {
        val newestFirst = saved.filter { isOne(it.name) }.sortedByDescending { it.at }
        val days = newestFirst.distinctBy { dayOf(it.at) }
        var total = 0L
        val keep = days.filterIndexed { i, s ->
            total += s.bytes
            i < KEEP_ALWAYS || i < KEEP && total <= KEEP_BYTES
        }
        return newestFirst - keep.toSet()
    }
}
