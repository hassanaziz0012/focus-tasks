package app.focustasks.domain.reports

import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.SessionStatus
import app.focustasks.data.settings.ReportPeriod
import app.focustasks.domain.timer.TimerPhase
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Sessions that count as focus time: focus phases that were not abandoned. */
val FocusSessionEntity.counts: Boolean get() = kind == TimerPhase.FOCUS && status != SessionStatus.ABANDONED

/** The part of a session that falls on one day. */
data class DaySlice(val day: LocalDate, val from: Long, val to: Long, val focusedMillis: Long)

/**
 * Cuts [session] where the user's days change. Its focused time (without pauses, whose position is unknown) is
 * shared by the wall time on each side, and the parts always add up to the whole.
 */
fun splitByDay(session: FocusSessionEntity, calendar: ReportCalendar): List<DaySlice> {
    val start = session.startAt
    val span = session.endAt - start
    var day = calendar.dayOf(start)
    if (span <= 0) return listOf(DaySlice(day, start, start, session.focusedMillis))
    val slices = mutableListOf<DaySlice>()
    var from = start
    var given = 0L
    while (from < session.endAt) {
        val to = minOf(session.endAt, calendar.startOfDay(day.plusDays(1)))
        val upTo = Math.round(session.focusedMillis * ((to - start).toDouble() / span))
        slices += DaySlice(day, from, to, upTo - given)
        given = upTo
        from = to
        day = day.plusDays(1)
    }
    return slices
}

/** A finished task, for the completed counts. */
data class CompletedTask(val id: Long, val at: Long, val projectId: Long)

/** Current name and colour of a project or task; records keep their own copy for deleted ones. */
data class ProjectInfo(val name: String, val color: Int)

data class ReportData(
    val sessions: List<FocusSessionEntity> = emptyList(),
    val completed: List<CompletedTask> = emptyList(),
    val projects: Map<Long, ProjectInfo> = emptyMap(),
    val taskTitles: Map<Long, String> = emptyMap(),
)

/** Narrows a report to one project or to the tasks with one tag. */
data class ReportFilter(val projectId: Long? = null, val tagTaskIds: Set<Long>? = null) {
    fun apply(data: ReportData): ReportData = data.copy(
        sessions = data.sessions.filter {
            (projectId == null || it.projectId == projectId) && (tagTaskIds == null || it.taskId in tagTaskIds)
        },
        completed = data.completed.filter {
            (projectId == null || it.projectId == projectId) && (tagTaskIds == null || it.id in tagTaskIds)
        },
    )
}

data class Totals(val focusedMillis: Long = 0, val pomodoros: Int = 0, val tasks: Int = 0)

/** Focus time is split over days; a pomodoro belongs to the day it started. */
fun dailyTotals(data: ReportData, calendar: ReportCalendar): Map<LocalDate, Totals> {
    val days = HashMap<LocalDate, Totals>()
    fun add(day: LocalDate, millis: Long = 0, pomodoros: Int = 0, tasks: Int = 0) {
        val old = days[day] ?: Totals()
        days[day] = Totals(old.focusedMillis + millis, old.pomodoros + pomodoros, old.tasks + tasks)
    }
    data.sessions.filter { it.counts }.forEach { session ->
        splitByDay(session, calendar).forEach { add(it.day, millis = it.focusedMillis) }
        if (session.isPomodoro) add(calendar.dayOf(session.startAt), pomodoros = 1)
    }
    data.completed.forEach { add(calendar.dayOf(it.at), tasks = 1) }
    return days
}

fun Map<LocalDate, Totals>.sum(range: DateRange): Totals {
    var millis = 0L
    var pomodoros = 0
    var tasks = 0
    forEach { (day, totals) ->
        if (day in range) {
            millis += totals.focusedMillis
            pomodoros += totals.pomodoros
            tasks += totals.tasks
        }
    }
    return Totals(millis, pomodoros, tasks)
}

/** A row of a ranking. [name] is null for focus time without a project or task. */
data class Share(
    val key: String,
    val name: String?,
    /** ARGB of the project, or null. */
    val color: Int?,
    val millis: Long,
    val pomodoros: Int,
    val fraction: Float,
    val deleted: Boolean,
)

private class Label(val key: String, val name: String?, val color: Int?, val deleted: Boolean)

private fun projectLabel(session: FocusSessionEntity, data: ReportData): Label {
    val id = session.projectId
    if (id != null) {
        val live = data.projects[id]
        return Label("project:$id", live?.name ?: session.projectName, live?.color ?: session.projectColor, false)
    }
    val name = session.projectName ?: return Label("none", null, null, false)
    return Label("deleted:$name", name, session.projectColor, true)
}

private fun taskLabel(session: FocusSessionEntity, data: ReportData): Label {
    val color = projectLabel(session, data).color
    val id = session.taskId
    if (id != null) return Label("task:$id", data.taskTitles[id] ?: session.taskTitle, color, false)
    val name = session.taskTitle ?: return Label("none", null, null, false)
    return Label("deleted:$name:${session.projectName}", name, color, true)
}

private fun shares(
    data: ReportData,
    range: DateRange,
    calendar: ReportCalendar,
    label: (FocusSessionEntity, ReportData) -> Label,
): List<Share> {
    class Sum(var label: Label, var millis: Long = 0, var pomodoros: Int = 0)

    val sums = LinkedHashMap<String, Sum>()
    data.sessions.filter { it.counts }.sortedBy { it.startAt }.forEach { session ->
        val millis = splitByDay(session, calendar).filter { it.day in range }.sumOf { it.focusedMillis }
        val pomodoros = if (session.isPomodoro && calendar.dayOf(session.startAt) in range) 1 else 0
        if (millis == 0L && pomodoros == 0) return@forEach
        val own = label(session, data)
        val sum = sums.getOrPut(own.key) { Sum(own) }
        sum.label = own // The latest session has the latest name.
        sum.millis += millis
        sum.pomodoros += pomodoros
    }
    val total = sums.values.sumOf { it.millis }
    return sums.values
        .map {
            Share(
                key = it.label.key,
                name = it.label.name,
                color = it.label.color,
                millis = it.millis,
                pomodoros = it.pomodoros,
                fraction = if (total == 0L) 0f else it.millis.toFloat() / total,
                deleted = it.label.deleted,
            )
        }
        .sortedWith(compareByDescending<Share> { it.millis }.thenBy { it.name.orEmpty() })
}

enum class BucketUnit { DAY, WEEK, MONTH }

/** One bar of a trend chart. [days] is cut to the chart's range. */
data class Bucket(val days: DateRange, val totals: Totals)

data class Trend(
    val unit: BucketUnit,
    val buckets: List<Bucket>,
    /** Per bucket that has begun; days still to come do not pull it down. */
    val averageMillis: Long,
    val averageTasks: Float,
)

/** The days a trend shows: the report's range, but a single day is shown with the 13 before it. */
fun trendRange(period: ReportPeriod, range: DateRange): DateRange =
    if (period == ReportPeriod.DAY) DateRange(range.to.minusDays(13), range.to) else range

private fun trend(
    daily: Map<LocalDate, Totals>,
    range: DateRange,
    calendar: ReportCalendar,
    today: LocalDate,
    unit: BucketUnit,
): Trend {
    val spans = mutableListOf<DateRange>()
    var from = range.from
    while (!from.isAfter(range.to)) {
        val end = when (unit) {
            BucketUnit.DAY -> from
            BucketUnit.WEEK -> calendar.weekOf(from).to
            BucketUnit.MONTH -> from.withDayOfMonth(from.lengthOfMonth())
        }
        spans += DateRange(from, minOf(end, range.to))
        from = end.plusDays(1)
    }
    val buckets = spans.map { Bucket(it, daily.sum(it)) }
    val begun = buckets.filter { !it.days.from.isAfter(today) }
    return Trend(
        unit = unit,
        buckets = buckets,
        averageMillis = if (begun.isEmpty()) 0 else begun.sumOf { it.totals.focusedMillis } / begun.size,
        averageTasks = if (begun.isEmpty()) 0f else begun.sumOf { it.totals.tasks }.toFloat() / begun.size,
    )
}

private fun unitFor(period: ReportPeriod, range: DateRange): BucketUnit = when {
    period == ReportPeriod.YEAR || range.dayCount > 366 -> BucketUnit.MONTH
    range.dayCount > 62 -> BucketUnit.WEEK
    else -> BucketUnit.DAY
}

data class Report(
    val period: ReportPeriod,
    val range: DateRange,
    val totals: Totals,
    val previous: Totals,
    /** Focus time per day of the range that has begun. */
    val dailyAverageMillis: Long,
    val byProject: List<Share>,
    val byTask: List<Share>,
    val trend: Trend,
    val daily: Map<LocalDate, Totals>,
    val timeline: Timeline,
)

fun buildReport(
    data: ReportData,
    calendar: ReportCalendar,
    period: ReportPeriod,
    anchor: LocalDate,
    today: LocalDate,
    custom: DateRange? = null,
): Report {
    val range = calendar.range(period, anchor, custom)
    val daily = dailyTotals(data, calendar)
    val totals = daily.sum(range)
    val begunDays = if (range.from.isAfter(today)) 0 else ChronoUnit.DAYS.between(range.from, minOf(range.to, today)) + 1
    val trendDays = trendRange(period, range)
    return Report(
        period = period,
        range = range,
        totals = totals,
        previous = daily.sum(calendar.previous(period, range)),
        dailyAverageMillis = if (begunDays == 0L) 0 else totals.focusedMillis / begunDays,
        byProject = shares(data, range, calendar, ::projectLabel),
        byTask = shares(data, range, calendar, ::taskLabel),
        trend = trend(daily, trendDays, calendar, today, unitFor(period, trendDays)),
        daily = daily.filterKeys { it in range },
        timeline = buildTimeline(data, calendar, range, today),
    )
}
