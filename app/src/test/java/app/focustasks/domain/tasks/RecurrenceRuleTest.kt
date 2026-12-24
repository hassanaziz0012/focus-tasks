package app.focustasks.domain.tasks

import app.focustasks.data.Weekdays
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecurrenceRuleTest {
    private fun day(text: String) = LocalDate.parse(text)

    @Test
    fun `daily rules step by the interval`() {
        assertEquals(day("2026-01-17"), RecurrenceRule(RecurrenceUnit.DAY, interval = 3).next(day("2026-01-14")))
    }

    @Test
    fun `month ends keep the wished day`() {
        val rule = RecurrenceRule.Monthly.anchoredTo(day("2026-01-31"))
        val february = rule.next(day("2026-01-31"))!!
        assertEquals(day("2026-02-28"), february)
        assertEquals(day("2026-03-31"), rule.next(february))
    }

    @Test
    fun `29 February comes back in leap years`() {
        val rule = RecurrenceRule.Yearly.anchoredTo(day("2028-02-29"))
        assertEquals(day("2029-02-28"), rule.next(day("2028-02-29")))
        assertEquals(day("2032-02-29"), rule.next(day("2031-02-28")))
    }

    @Test
    fun `workdays skip the weekend`() {
        assertEquals(day("2026-01-19"), RecurrenceRule.Workdays.next(day("2026-01-16")))
    }

    @Test
    fun `chosen weekdays every second week`() {
        val rule = RecurrenceRule(
            RecurrenceUnit.WEEK,
            interval = 2,
            weekdays = Weekdays.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
        )
        assertEquals(day("2026-01-15"), rule.next(day("2026-01-12")))
        assertEquals(day("2026-01-26"), rule.next(day("2026-01-15")))
    }

    @Test
    fun `the week start decides which days belong together`() {
        val rule = RecurrenceRule(RecurrenceUnit.WEEK, interval = 2, weekdays = Weekdays.of(DayOfWeek.SUNDAY, DayOfWeek.MONDAY))
        // Sunday 18 January begins a week that starts on Sunday, but ends one that starts on Monday.
        assertEquals(day("2026-01-19"), rule.next(day("2026-01-18"), DayOfWeek.SUNDAY))
        assertEquals(day("2026-01-26"), rule.next(day("2026-01-18"), DayOfWeek.MONDAY))
    }

    @Test
    fun `an overdue task skips missed days`() {
        assertEquals(day("2026-01-14"), RecurrenceRule.Daily.nextAfterCompletion(day("2020-01-01"), day("2026-01-14")))
        assertEquals(day("2026-01-19"), RecurrenceRule.Weekly.nextAfterCompletion(day("2026-01-05"), day("2026-01-14")))
    }

    @Test
    fun `skipping missed days keeps the rhythm`() {
        val rule = RecurrenceRule(RecurrenceUnit.DAY, interval = 3)
        assertEquals(day("2026-01-16"), rule.nextAfterCompletion(day("2026-01-04"), day("2026-01-14")))
    }

    @Test
    fun `a task completed early moves to the following date`() {
        assertEquals(day("2026-01-21"), RecurrenceRule.Daily.nextAfterCompletion(day("2026-01-20"), day("2026-01-14")))
    }

    @Test
    fun `rules end`() {
        val rule = RecurrenceRule(RecurrenceUnit.DAY, until = day("2026-01-15"))
        assertEquals(day("2026-01-15"), rule.next(day("2026-01-14")))
        assertNull(rule.next(day("2026-01-15")))
        assertNull(rule.nextAfterCompletion(day("2026-01-01"), day("2026-01-16")))
    }
}
