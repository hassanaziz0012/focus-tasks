package app.focustasks.domain.reports

import app.focustasks.data.settings.ReportPeriod
import app.focustasks.testing.FakeTimeSource
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ReportCalendarTest {
    private val utc = ZoneId.of("UTC")
    private val berlin = ZoneId.of("Europe/Berlin")
    private val wednesday = LocalDate.of(2026, 1, 14)

    @Test
    fun weekFollowsTheChosenStart() {
        assertEquals(DateRange(LocalDate.of(2026, 1, 12), LocalDate.of(2026, 1, 18)), ReportCalendar(utc).weekOf(wednesday))
        val sunday = ReportCalendar(utc, weekStart = DayOfWeek.SUNDAY)
        assertEquals(DateRange(LocalDate.of(2026, 1, 11), LocalDate.of(2026, 1, 17)), sunday.weekOf(wednesday))
        val saturday = ReportCalendar(utc, weekStart = DayOfWeek.SATURDAY)
        assertEquals(LocalDate.of(2026, 1, 10), saturday.weekOf(wednesday).from)
    }

    @Test
    fun rangesAndShifts() {
        val calendar = ReportCalendar(utc)
        assertEquals(31, calendar.range(ReportPeriod.MONTH, wednesday).dayCount)
        assertEquals(365, calendar.range(ReportPeriod.YEAR, wednesday).dayCount)
        assertEquals(366, calendar.range(ReportPeriod.YEAR, LocalDate.of(2028, 3, 1)).dayCount)
        // Shifting a month from the 31st does not skip February.
        assertEquals(LocalDate.of(2026, 2, 1), calendar.shift(ReportPeriod.MONTH, LocalDate.of(2026, 1, 31), 1))
        val month = calendar.range(ReportPeriod.MONTH, LocalDate.of(2026, 3, 5))
        assertEquals(DateRange(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28)), calendar.previous(ReportPeriod.MONTH, month))
        val custom = DateRange(wednesday, wednesday.plusDays(9))
        assertEquals(DateRange(wednesday.minusDays(10), wednesday.minusDays(1)), calendar.previous(ReportPeriod.CUSTOM, custom))
    }

    @Test
    fun dayStartMovesTheBoundary() {
        val calendar = ReportCalendar(utc, dayStartMinutes = 4 * 60)
        assertEquals(wednesday.minusDays(1), calendar.dayOf(at("2026-01-14T03:59")))
        assertEquals(wednesday, calendar.dayOf(at("2026-01-14T04:00")))
    }

    @Test
    fun daysWithClockChangesAreShorterAndLonger() {
        val calendar = ReportCalendar(berlin)
        fun hours(day: LocalDate) = (calendar.startOfDay(day.plusDays(1)) - calendar.startOfDay(day)) / 3_600_000
        assertEquals(23, hours(LocalDate.of(2026, 3, 29)))
        assertEquals(25, hours(LocalDate.of(2026, 10, 25)))
    }

    /** Also when the day starts inside the skipped or repeated hour. */
    @Test
    fun dayOfAndStartOfDayAgree() {
        for (dayStart in listOf(0, 150, 180)) {
            val calendar = ReportCalendar(berlin, dayStart)
            for (date in listOf(LocalDate.of(2026, 3, 29), LocalDate.of(2026, 10, 25))) {
                var time = calendar.startOfDay(date.minusDays(1))
                while (time < calendar.startOfDay(date.plusDays(2))) {
                    val day = calendar.dayOf(time)
                    assert(time >= calendar.startOfDay(day) && time < calendar.startOfDay(day.plusDays(1))) { "$dayStart $date $time" }
                    time += 15 * MINUTE
                }
            }
        }
    }

    @Test
    fun matchesTheTimeSource() {
        val clock = FakeTimeSource(zoneId = berlin).apply { dayStart = 180 }
        val calendar = ReportCalendar(berlin, 180)
        assertEquals(clock.startOfDay(wednesday), calendar.startOfDay(wednesday))
        assertEquals(clock.today(), calendar.dayOf(clock.nowMillis()))
    }
}
