package app.focustasks.domain.reports

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A bar of the Gantt chart. [start] and [end] are fractions (0..1) of its row. */
data class TimelineBar(
    val start: Float,
    val end: Float,
    val from: Long,
    val to: Long,
    val color: Int?,
    val project: String?,
    val task: String?,
)

/** A row is one hour of a day ([hourStart] set) or a whole day. */
data class TimelineRow(val day: LocalDate, val hourStart: Long?, val bars: List<TimelineBar>)

/** [hourly]: rows are the hours of one day. Otherwise rows are days and bars are placed by time of day. */
data class Timeline(val hourly: Boolean, val rows: List<TimelineRow>)

/** Longer ranges have no room for one row per day. */
const val TIMELINE_MAX_DAYS = 62

private const val HOUR = 3_600_000L

private class Piece(val slice: DaySlice, val color: Int?, val project: String?, val task: String?)

fun buildTimeline(data: ReportData, calendar: ReportCalendar, range: DateRange, today: LocalDate): Timeline {
    val oneDay = range.dayCount == 1
    if (range.dayCount > TIMELINE_MAX_DAYS) return Timeline(oneDay, emptyList())
    val pieces = data.sessions.filter { it.counts }.sortedBy { it.startAt }.flatMap { session ->
        val project = session.projectId?.let { data.projects[it] }
        splitByDay(session, calendar).filter { it.day in range && it.to > it.from }.map {
            Piece(
                slice = it,
                color = project?.color ?: session.projectColor,
                project = project?.name ?: session.projectName,
                task = session.taskId?.let { id -> data.taskTitles[id] } ?: session.taskTitle,
            )
        }
    }
    if (pieces.isEmpty()) return Timeline(oneDay, emptyList())
    return if (oneDay) Timeline(true, hourRows(pieces, calendar, range.from)) else {
        val byDay = pieces.groupBy { it.slice.day }
        // Days still to come are left out.
        val days = range.days.filter { !it.isAfter(today) || it in byDay }
        Timeline(false, days.map { day -> TimelineRow(day, null, byDay[day].orEmpty().map { it.onClock(calendar, day) }) })
    }
}

/**
 * Real hours from the start of the day, so a day with a clock change has 23 or 25 rows. Only the stretch from the
 * first to the last hour with focus is kept.
 */
private fun hourRows(pieces: List<Piece>, calendar: ReportCalendar, day: LocalDate): List<TimelineRow> {
    val start = calendar.startOfDay(day)
    val end = calendar.startOfDay(day.plusDays(1))
    val rows = generateSequence(start) { it + HOUR }.takeWhile { it < end }.map { hour ->
        val bars = pieces.filter { it.slice.from < hour + HOUR && it.slice.to > hour }.map { piece ->
            val from = maxOf(piece.slice.from, hour)
            val to = minOf(piece.slice.to, hour + HOUR)
            TimelineBar(
                start = (from - hour).toFloat() / HOUR,
                end = (to - hour).toFloat() / HOUR,
                from = piece.slice.from,
                to = piece.slice.to,
                color = piece.color,
                project = piece.project,
                task = piece.task,
            )
        }
        TimelineRow(day, hour, bars)
    }.toList()
    val first = rows.indexOfFirst { it.bars.isNotEmpty() }
    val last = rows.indexOfLast { it.bars.isNotEmpty() }
    return if (first < 0) emptyList() else rows.subList(first, last + 1)
}

/** Placed by what the clock showed, so that the same time lines up across days. */
private fun Piece.onClock(calendar: ReportCalendar, day: LocalDate): TimelineBar {
    val dayStart = day.atStartOfDay().plusMinutes(calendar.dayStartMinutes.toLong())
    fun fraction(millis: Long) = ChronoUnit.SECONDS.between(dayStart, calendar.localTime(millis)) / 86_400f
    val start = fraction(slice.from).coerceIn(0f, 1f)
    var end = fraction(slice.to).coerceIn(0f, 1f)
    // The clock went back during the session: use its real length.
    if (end <= start) end = (start + (slice.to - slice.from) / 86_400_000f).coerceAtMost(1f)
    return TimelineBar(start, end, slice.from, slice.to, color, project, task)
}
