package app.focustasks.domain.reports

import app.focustasks.data.db.GoalEntity
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalsTest {
    private val today = LocalDate.of(2026, 1, 14)
    private val calendar = ReportCalendar(ZoneId.of("UTC"))

    private fun goal(target: Int, from: LocalDate, metric: GoalMetric = GoalMetric.FOCUS_MINUTES, period: GoalPeriod = GoalPeriod.DAY) =
        GoalEntity(metric = metric, period = period, target = target, effectiveFrom = from, createdAt = 0)

    private fun minutes(vararg byDaysAgo: Pair<Int, Int>) =
        byDaysAgo.associate { today.minusDays(it.first.toLong()) to Totals(it.second * MINUTE) }

    @Test
    fun aDayIsMetAgainstTheGoalItHad() {
        val goals = listOf(goal(30, today.minusDays(10)), goal(60, today))
        val daily = minutes(0 to 45, 1 to 45)
        assertTrue(goalDay(goals, daily, today.minusDays(1)).met)
        assertFalse(goalDay(goals, daily, today).met)
        assertEquals(0.75f, goalDay(goals, daily, today).fraction)
        assertNull(goalDay(goals, daily, today.minusDays(20)).fraction)
    }

    @Test
    fun allDailyGoalsMustBeReached() {
        val goals = listOf(goal(30, today), goal(2, today, GoalMetric.TASKS))
        val day = goalDay(goals, mapOf(today to Totals(30 * MINUTE, tasks = 1)), today)
        assertFalse(day.met)
        assertEquals(0.75f, day.fraction)
    }

    @Test
    fun switchedOffGoalsDoNotCount() {
        assertNull(goalDay(listOf(goal(30, today.minusDays(5)), goal(0, today)), minutes(), today).fraction)
    }

    @Test
    fun streakIsNotBrokenByAnUnfinishedToday() {
        val goals = listOf(goal(30, today.minusDays(30)))
        assertEquals(2, goalStreak(goals, minutes(1 to 30, 2 to 40, 4 to 50), today))
        assertEquals(3, goalStreak(goals, minutes(0 to 30, 1 to 30, 2 to 40), today))
        assertEquals(0, goalStreak(goals, minutes(2 to 40), today))
        assertEquals(0, goalStreak(emptyList(), minutes(0 to 40), today))
    }

    @Test
    fun weekAndMonthProgress() {
        val goals = listOf(
            goal(100, today.minusDays(30), period = GoalPeriod.WEEK),
            goal(1000, today.minusDays(30), period = GoalPeriod.MONTH),
        )
        // Sunday belongs to the week before, but to the same month.
        val progress = goalProgress(goals, minutes(0 to 30, 2 to 40, 3 to 500), calendar, today)
        assertEquals(listOf(70, 570), progress.map { it.done })
        assertEquals(listOf(GoalPeriod.WEEK, GoalPeriod.MONTH), progress.map { it.period })
    }
}
