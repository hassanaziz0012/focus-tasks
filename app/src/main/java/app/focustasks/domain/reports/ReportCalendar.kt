package app.focustasks.domain.reports

import app.focustasks.data.settings.ReportPeriod
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Days from [from] to [to], both included. */
data class DateRange(val from: LocalDate, val to: LocalDate) {
    val dayCount: Int get() = ChronoUnit.DAYS.between(from, to).toInt() + 1
    val days: List<LocalDate> get() = List(dayCount) { from.plusDays(it.toLong()) }
    operator fun contains(day: LocalDate): Boolean = !day.isBefore(from) && !day.isAfter(to)
}

/**
 * The user's days: they start [dayStartMinutes] after midnight, in [zone], so one can be 23 or 25 hours long.
 * Agrees with `TimeSource.startOfDay`.
 */
data class ReportCalendar(
    val zone: ZoneId,
    val dayStartMinutes: Int = 0,
    val weekStart: DayOfWeek = DayOfWeek.MONDAY,
) {
    fun startOfDay(day: LocalDate): Long =
        day.atStartOfDay().plusMinutes(dayStartMinutes.toLong()).atZone(zone).toInstant().toEpochMilli()

    /** The day whose span contains [millis]. */
    fun dayOf(millis: Long): LocalDate {
        var day = localTime(millis).minusMinutes(dayStartMinutes.toLong()).toLocalDate()
        while (millis < startOfDay(day)) day = day.minusDays(1)
        while (millis >= startOfDay(day.plusDays(1))) day = day.plusDays(1)
        return day
    }

    fun localTime(millis: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)

    fun weekOf(day: LocalDate): DateRange {
        val start = day.with(TemporalAdjusters.previousOrSame(weekStart))
        return DateRange(start, start.plusDays(6))
    }

    /** The period that contains [anchor]. A custom range is chosen by the user, see [custom]. */
    fun range(period: ReportPeriod, anchor: LocalDate, custom: DateRange? = null): DateRange = when (period) {
        ReportPeriod.DAY -> DateRange(anchor, anchor)
        ReportPeriod.WEEK -> weekOf(anchor)
        ReportPeriod.MONTH -> DateRange(anchor.withDayOfMonth(1), anchor.withDayOfMonth(anchor.lengthOfMonth()))
        ReportPeriod.YEAR -> DateRange(anchor.withDayOfYear(1), anchor.withDayOfYear(anchor.lengthOfYear()))
        ReportPeriod.CUSTOM -> custom ?: weekOf(anchor)
    }

    /** The anchor [steps] periods later (earlier when negative). A custom range moves by its own length. */
    fun shift(period: ReportPeriod, anchor: LocalDate, steps: Int, custom: DateRange? = null): LocalDate = when (period) {
        ReportPeriod.DAY -> anchor.plusDays(steps.toLong())
        ReportPeriod.WEEK -> anchor.plusWeeks(steps.toLong())
        ReportPeriod.MONTH -> anchor.withDayOfMonth(1).plusMonths(steps.toLong())
        ReportPeriod.YEAR -> anchor.withDayOfYear(1).plusYears(steps.toLong())
        ReportPeriod.CUSTOM -> anchor.plusDays(steps.toLong() * range(period, anchor, custom).dayCount)
    }

    /** The range of the same kind directly before [range]. */
    fun previous(period: ReportPeriod, range: DateRange): DateRange = when (period) {
        ReportPeriod.CUSTOM -> DateRange(range.from.minusDays(range.dayCount.toLong()), range.from.minusDays(1))
        else -> this.range(period, shift(period, range.from, -1))
    }
}
