package app.focustasks.domain.tasks

import app.focustasks.data.LocalDateSerializer
import app.focustasks.data.Weekdays
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.Serializable

enum class RecurrenceUnit { DAY, WEEK, MONTH, YEAR }

/**
 * "Every [interval] [unit]s". [weekdays] only applies to weekly rules; empty means "the weekday it was due".
 * [dayOfMonth] keeps the wished day for monthly and yearly rules, so 31 Jan -> 28 Feb -> 31 Mar.
 */
@Serializable
data class RecurrenceRule(
    val unit: RecurrenceUnit,
    val interval: Int = 1,
    val weekdays: Weekdays = Weekdays.None,
    val dayOfMonth: Int? = null,
    @Serializable(with = LocalDateSerializer::class) val until: LocalDate? = null,
) {
    init {
        require(interval >= 1) { "interval must be at least 1" }
    }

    /** The first occurrence strictly after [date], which is itself an occurrence. Null when the rule has ended. */
    fun next(date: LocalDate, weekStart: DayOfWeek = DayOfWeek.MONDAY): LocalDate? {
        val step = interval.toLong()
        val next = when (unit) {
            RecurrenceUnit.DAY -> date.plusDays(step)
            RecurrenceUnit.WEEK -> nextWeekly(date, weekStart)
            RecurrenceUnit.MONTH -> onWishedDay(YearMonth.from(date).plusMonths(step), date)
            RecurrenceUnit.YEAR -> onWishedDay(YearMonth.from(date).plusYears(step), date)
        }
        return next.takeIf { until == null || !it.isAfter(until) }
    }

    /**
     * The occurrence a task moves to when it is completed on [today]: the next one that is not already in
     * the past, so an overdue daily task does not leave a trail of overdue copies.
     */
    fun nextAfterCompletion(due: LocalDate, today: LocalDate, weekStart: DayOfWeek = DayOfWeek.MONDAY): LocalDate? {
        var next = next(due, weekStart) ?: return null
        while (next.isBefore(today)) {
            // Jump close to today first: an old daily task may be years overdue.
            next = if (unit == RecurrenceUnit.DAY) {
                val missed = ChronoUnit.DAYS.between(next, today)
                next.plusDays(maxOf(1, (missed + interval - 1) / interval) * interval)
                    .takeIf { until == null || !it.isAfter(until) } ?: return null
            } else {
                next(next, weekStart) ?: return null
            }
        }
        return next
    }

    /** Returns a rule that remembers the wished day of the month of its first [due] date. */
    fun anchoredTo(due: LocalDate): RecurrenceRule = when (unit) {
        RecurrenceUnit.MONTH, RecurrenceUnit.YEAR -> copy(dayOfMonth = due.dayOfMonth)
        else -> copy(dayOfMonth = null)
    }

    private fun nextWeekly(date: LocalDate, weekStart: DayOfWeek): LocalDate {
        if (weekdays.isEmpty) return date.plusWeeks(interval.toLong())
        val thisWeek = date.with(TemporalAdjusters.previousOrSame(weekStart))
        val nextWeek = thisWeek.plusWeeks(1)
        generateSequence(date.plusDays(1)) { it.plusDays(1) }
            .takeWhile { it.isBefore(nextWeek) }
            .firstOrNull { it.dayOfWeek in weekdays }
            ?.let { return it }
        return generateSequence(thisWeek.plusWeeks(interval.toLong())) { it.plusDays(1) }.first { it.dayOfWeek in weekdays }
    }

    private fun onWishedDay(month: YearMonth, from: LocalDate): LocalDate =
        month.atDay(minOf(dayOfMonth ?: from.dayOfMonth, month.lengthOfMonth()))

    companion object {
        val Daily = RecurrenceRule(RecurrenceUnit.DAY)
        val Workdays = RecurrenceRule(RecurrenceUnit.WEEK, weekdays = Weekdays.Workdays)
        val Weekly = RecurrenceRule(RecurrenceUnit.WEEK)
        val Monthly = RecurrenceRule(RecurrenceUnit.MONTH)
        val Yearly = RecurrenceRule(RecurrenceUnit.YEAR)
    }
}
