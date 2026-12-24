package app.focustasks.domain.habits

import app.focustasks.data.Weekdays
import app.focustasks.data.db.HabitCheckInEntity
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitSchedule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** The unit that makes a habit's count mean minutes. */
const val MINUTES_UNIT = "min"

data class HabitStats(
    /** Scheduled days in a row, or weeks for "n times a week". */
    val currentStreak: Int,
    val bestStreak: Int,
    /** 0..1 of what was scheduled so far. */
    val completionRate: Float,
    /** Days the target was met. */
    val totalDone: Int,
)

object HabitRules {
    /** What was done on a day: counted by hand plus what linked focus time added. */
    fun dayCount(habit: HabitEntity, checkIn: HabitCheckInEntity?, millisPerMinute: Long): Int {
        if (checkIn == null) return 0
        return (checkIn.count + focusCount(habit, checkIn, millisPerMinute)).coerceAtLeast(0)
    }

    fun focusCount(habit: HabitEntity, checkIn: HabitCheckInEntity, millisPerMinute: Long): Int =
        (checkIn.focusMillis / (habit.focusMinutesPerCount.coerceAtLeast(1) * millisPerMinute)).toInt()

    fun doneDays(habit: HabitEntity, checkIns: List<HabitCheckInEntity>, millisPerMinute: Long): Set<LocalDate> =
        checkIns.filter { it.habitId == habit.id && dayCount(habit, it, millisPerMinute) >= habit.targetCount }
            .mapTo(mutableSetOf()) { it.date }

    fun isScheduled(habit: HabitEntity, day: LocalDate): Boolean =
        habit.schedule != HabitSchedule.WEEKDAYS || habit.weekdays.isEmpty || day.dayOfWeek in habit.weekdays

    fun weekStartOf(day: LocalDate, weekStart: DayOfWeek): LocalDate = day.with(TemporalAdjusters.previousOrSame(weekStart))

    /** How often a habit was done in the week of [day]. */
    fun doneInWeek(done: Set<LocalDate>, day: LocalDate, weekStart: DayOfWeek): Int {
        val start = weekStartOf(day, weekStart)
        return (0L..6L).count { start.plusDays(it) in done }
    }

    fun stats(habit: HabitEntity, done: Set<LocalDate>, today: LocalDate, weekStart: DayOfWeek): HabitStats {
        // Days filled in from before the habit was made count too.
        val start = minOf(habit.startDate, done.minOrNull() ?: habit.startDate)
        val periods = if (habit.schedule == HabitSchedule.TIMES_PER_WEEK) {
            weeks(habit, done, start, today, weekStart)
        } else {
            days(habit, done, start, today)
        }
        var best = 0
        var run = 0
        var got = 0
        var wanted = 0
        periods.forEach { period ->
            run = when {
                period.met -> run + 1
                period.open -> run
                else -> 0
            }
            best = maxOf(best, run)
            // The running day or week only counts once something was done in it.
            if (!period.open || period.done > 0) {
                got += minOf(period.done, period.target)
                wanted += period.target
            }
        }
        return HabitStats(run, best, if (wanted == 0) 0f else got.toFloat() / wanted, done.size)
    }

    private class Period(val done: Int, val target: Int, val open: Boolean) {
        val met get() = done >= target
    }

    private fun days(habit: HabitEntity, done: Set<LocalDate>, start: LocalDate, today: LocalDate): List<Period> =
        generateSequence(start) { it.plusDays(1) }
            .takeWhile { !it.isAfter(today) }
            .filter { isScheduled(habit, it) }
            .map { Period(if (it in done) 1 else 0, 1, open = it == today && it !in done) }
            .toList()

    private fun weeks(
        habit: HabitEntity,
        done: Set<LocalDate>,
        start: LocalDate,
        today: LocalDate,
        weekStart: DayOfWeek,
    ): List<Period> =
        generateSequence(weekStartOf(start, weekStart)) { it.plusWeeks(1) }
            .takeWhile { !it.isAfter(today) }
            .map { week ->
                // The first week can be too short for the full number.
                val available = (0L..6L).count { !week.plusDays(it).isBefore(start) }
                val target = habit.timesPerWeek.coerceIn(1, available.coerceAtLeast(1))
                val count = doneInWeek(done, week, weekStart)
                Period(count, target, open = count < target && week.plusWeeks(1).isAfter(today))
            }
            .toList()

    /** Keeps at least one day for a weekday schedule. */
    fun toggle(weekdays: Weekdays, day: DayOfWeek): Weekdays {
        val next = weekdays.with(day, day !in weekdays)
        return if (next.isEmpty) weekdays else next
    }
}
