package io.github.nitrean.stitchyaid.core.model

import io.github.nitrean.stitchyaid.core.progress.StitchFilter
import kotlinx.serialization.Serializable

/** Everything saved about one pattern the person is stitching. */
@Serializable
data class Project(
    val id: String,
    val pattern: Pattern,
    /** Finished full stitches, as a packed bit set (see [io.github.nitrean.stitchyaid.core.progress.CellSet]). */
    val doneCells: LongArray = LongArray(0),
    /** Finished backstitch lines, by index into [Pattern.backstitches]. */
    val doneBackstitches: LongArray = LongArray(0),
    /** Finished half, quarter and three-quarter stitches, by index into [Pattern.partials]. */
    val donePartials: LongArray = LongArray(0),
    val createdAt: Long,
    val updatedAt: Long,
    val view: ViewState = ViewState(),
    /** Palette index of the colour last worked on, or -1. */
    val lastColor: Int = -1,
    /** Cell indexes marked in the most recent session, newest last, to help people find their place. */
    val recentCells: List<Int> = emptyList(),
    /** Set when the project is in the Bin. */
    val deletedAt: Long? = null,
    val sourceFileName: String = "",
    /** How the stitcher wants to work through the pattern (the stitching plan). */
    val plan: io.github.nitrean.stitchyaid.core.plan.PlanSettings = io.github.nitrean.stitchyaid.core.plan.PlanSettings(),
    /** Stitches done by the end of each day something was stitched, oldest first: for progress over the weeks. */
    val history: List<DayProgress> = emptyList(),
    /** Stitches the stitcher wants to do each [goalPeriod]; 0 means no goal. */
    val dailyGoal: Int = 0,
    val goalPeriod: GoalPeriod = GoalPeriod.DAY,
    /** Finished French knots and beads, by index into [Pattern.knots]. */
    val doneKnots: LongArray = LongArray(0),
    /** When the last stitch was marked (milliseconds), or null while the pattern isn't finished. */
    val finishedAt: Long? = null,
    /** Little notes the stitcher pinned to squares of the chart. */
    val chartNotes: List<ChartNote> = emptyList(),
    /** Progress photos, oldest first. The pictures themselves are files kept next to the project. */
    val photos: List<ProgressPhoto> = emptyList(),
    /** When the pattern itself was last fixed or recoloured (milliseconds), or 0 for never. */
    val editedAt: Long = 0L,
    /** When squares last moved (mirrored, or rows or columns added or removed): progress can only be combined with a copy that has the same value. */
    val layoutAt: Long = 0L,
) {
    override fun equals(other: Any?): Boolean = other is Project && other.id == id && other.updatedAt == updatedAt
    override fun hashCode(): Int = id.hashCode() * 31 + updatedAt.hashCode()
}

/** Where the chart was scrolled and zoomed to, so the app reopens at the same place. */
@Serializable
data class ViewState(
    val centerX: Float = -1f,
    val centerY: Float = -1f,
    /** Cell size in density-independent pixels; 0 means "fit the whole chart". */
    val cellSizeDp: Float = 0f,
    /** Turn of the chart on screen in degrees, clockwise. */
    val rotation: Float = 0f,
    /** Palette index of the colour shown on its own, or -1 for all colours. */
    val highlight: Int = -1,
    /** Types of stitch hidden on the chart. */
    val hiddenTypes: List<StitchFilter> = emptyList(),
)

/**
 * How many stitches were done in total by the end of [day] (days since 1 January 1970, local time),
 * and how many minutes were spent stitching on that day.
 */
@Serializable
data class DayProgress(val day: Long, val done: Int, val minutes: Int = 0)

/** A reminder pinned to square ([x], [y]) of the chart. */
@Serializable
data class ChartNote(val x: Int, val y: Int, val text: String, val createdAt: Long = 0L)

/** A photo of the work so far. [file] is the picture's file name; [takenAt] is in milliseconds. */
@Serializable
data class ProgressPhoto(val file: String, val takenAt: Long, val caption: String = "")


/** The stretch of time a stitching goal covers. Weeks start on Monday; months on the 1st. */
@Serializable
enum class GoalPeriod(val label: String, val each: String, val now: String) {
    DAY("Per day", "a day", "Today"),
    WEEK("Per week", "a week", "This week"),
    MONTH("Per month", "a month", "This month"),
}
