package app.focustasks.domain.habits

import app.focustasks.data.Weekdays
import app.focustasks.data.db.HabitCheckInEntity
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitSchedule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class HabitRulesTest {
    // Wednesday
    private val today = LocalDate.of(2026, 1, 14)

    private fun habit(
        schedule: HabitSchedule = HabitSchedule.DAILY,
        weekdays: Weekdays = Weekdays.All,
        perWeek: Int = 3,
        target: Int = 1,
        start: LocalDate = today.minusDays(20),
    ) = HabitEntity(
        id = 1, name = "Read", color = 0, schedule = schedule, weekdays = weekdays, timesPerWeek = perWeek,
        targetCount = target, startDate = start, createdAt = 0,
    )

    private fun daysAgo(vararg ago: Long) = ago.map { today.minusDays(it) }.toSet()

    private fun stats(habit: HabitEntity, done: Set<LocalDate>) = HabitRules.stats(habit, done, today, DayOfWeek.MONDAY)

    @Test
    fun anUnfinishedTodayDoesNotBreakTheStreak() {
        val stats = stats(habit(), daysAgo(1, 2, 3, 6, 7, 8, 9))
        assertEquals(3, stats.currentStreak)
        assertEquals(4, stats.bestStreak)
        assertEquals(7, stats.totalDone)
        assertEquals(7f / 20, stats.completionRate)
    }

    @Test
    fun aMissedDayEndsTheStreakAndTodayExtendsIt() {
        assertEquals(0, stats(habit(), daysAgo(2, 3)).currentStreak)
        assertEquals(2, stats(habit(), daysAgo(0, 1)).currentStreak)
    }

    @Test
    fun unscheduledDaysAreSkippedByWeekdayHabits() {
        val habit = habit(HabitSchedule.WEEKDAYS, Weekdays.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY))
        // Mon 12, Fri 9, Wed 7 done; today (Wed) still open.
        val stats = stats(habit, daysAgo(2, 5, 7))
        assertEquals(3, stats.currentStreak)
    }

    @Test
    fun weeklyHabitsCountWeeks() {
        val habit = habit(HabitSchedule.TIMES_PER_WEEK, perWeek = 2, start = today.minusDays(16))
        // Two full earlier weeks met, one day so far this week.
        val stats = stats(habit, daysAgo(1, 3, 4, 8, 10, 12))
        assertEquals(2, stats.currentStreak)
        assertEquals(2, stats.bestStreak)
        assertEquals(5f / 6, stats.completionRate)
        assertEquals("an empty week breaks it", 0, stats(habit, daysAgo(8, 10)).currentStreak)
    }

    @Test
    fun daysFilledInBeforeTheStartCount() {
        assertEquals(3, stats(habit(start = today), daysAgo(0, 1, 2)).currentStreak)
    }

    @Test
    fun focusTimeAddsToTheCount() {
        val habit = habit(target = 4).copy(focusMinutesPerCount = 25)
        val checkIn = HabitCheckInEntity(1, today, count = 1, focusMillis = 60 * 60_000L, updatedAt = 0)
        assertEquals(3, HabitRules.dayCount(habit, checkIn, 60_000))
        assertEquals("never below zero", 0, HabitRules.dayCount(habit, checkIn.copy(count = -5), 60_000))
    }

    @Test
    fun aWeekdayScheduleKeepsOneDay() {
        val monday = Weekdays.of(DayOfWeek.MONDAY)
        assertEquals(monday, HabitRules.toggle(monday, DayOfWeek.MONDAY))
    }

    private fun millis(day: LocalDate, hour: Int, minute: Int = 0) =
        LocalDateTime.of(day.year, day.month, day.dayOfMonth, hour, minute).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()

    private fun next(habit: HabitEntity, minute: Int, now: Long, dayStart: Int = 0, skip: Set<LocalDate> = emptySet()) =
        ReminderTimes.next(habit, minute, now, ZoneId.of("UTC"), dayStart, skip)

    @Test
    fun remindersGoToTheNextOpenScheduledDay() {
        val now = millis(today, 10)
        assertEquals(millis(today, 18), next(habit(), 18 * 60, now))
        assertEquals(millis(today.plusDays(1), 9), next(habit(), 9 * 60, now))
        assertEquals(millis(today.plusDays(1), 18), next(habit(), 18 * 60, now, skip = setOf(today)))
        val fridays = habit(HabitSchedule.WEEKDAYS, Weekdays.of(DayOfWeek.FRIDAY))
        assertEquals(millis(today.plusDays(2), 18), next(fridays, 18 * 60, now))
    }

    @Test
    fun aNightReminderBelongsToTheDayBefore() {
        // The day starts at 4:00, so 1:00 on Friday is still Thursday.
        val thursdays = habit(HabitSchedule.WEEKDAYS, Weekdays.of(DayOfWeek.THURSDAY))
        assertEquals(millis(today.plusDays(2), 1), next(thursdays, 60, millis(today, 10), dayStart = 4 * 60))
    }
}
