package app.focustasks.domain.reports

import app.focustasks.data.db.GoalEntity
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.repo.goalOn
import java.time.LocalDate

fun Totals.of(metric: GoalMetric): Int = when (metric) {
    GoalMetric.FOCUS_MINUTES -> (focusedMillis / 60_000).toInt()
    GoalMetric.POMODOROS -> pomodoros
    GoalMetric.TASKS -> tasks
}

/** Progress towards a goal. */
data class GoalProgress(val metric: GoalMetric, val period: GoalPeriod, val done: Int, val target: Int) {
    val met: Boolean get() = done >= target
    val fraction: Float get() = if (target <= 0) 0f else (done.toFloat() / target).coerceIn(0f, 1f)
}

/** The goals in force on [today], with what the day, week or month around it has reached. */
fun goalProgress(
    goals: List<GoalEntity>,
    daily: Map<LocalDate, Totals>,
    calendar: ReportCalendar,
    today: LocalDate,
): List<GoalProgress> = GoalPeriod.entries.flatMap { period ->
    val range = when (period) {
        GoalPeriod.DAY -> DateRange(today, today)
        GoalPeriod.WEEK -> calendar.weekOf(today)
        GoalPeriod.MONTH -> DateRange(today.withDayOfMonth(1), today.withDayOfMonth(today.lengthOfMonth()))
    }
    val totals = daily.sum(range)
    GoalMetric.entries.mapNotNull { metric ->
        goals.goalOn(today, metric, period)?.let { GoalProgress(metric, period, totals.of(metric), it) }
    }
}

/** A day in the goal calendar. [fraction] is the average over the daily goals that applied; null when none did. */
data class GoalDay(val day: LocalDate, val fraction: Float?, val met: Boolean, val totals: Totals)

/** A day is met when every daily goal that applied then was reached. */
fun goalDay(goals: List<GoalEntity>, daily: Map<LocalDate, Totals>, day: LocalDate): GoalDay {
    val totals = daily[day] ?: Totals()
    val progress = GoalMetric.entries.mapNotNull { metric ->
        goals.goalOn(day, metric, GoalPeriod.DAY)?.let { GoalProgress(metric, GoalPeriod.DAY, totals.of(metric), it) }
    }
    return GoalDay(
        day = day,
        fraction = if (progress.isEmpty()) null else progress.map { it.fraction }.average().toFloat(),
        met = progress.isNotEmpty() && progress.all { it.met },
        totals = totals,
    )
}

/** Met days in a row up to today. Today only counts once it is met, and does not break the streak before that. */
fun goalStreak(goals: List<GoalEntity>, daily: Map<LocalDate, Totals>, today: LocalDate): Int {
    var day = if (goalDay(goals, daily, today).met) today else today.minusDays(1)
    var streak = 0
    while (goalDay(goals, daily, day).met) {
        streak++
        day = day.minusDays(1)
    }
    return streak
}
