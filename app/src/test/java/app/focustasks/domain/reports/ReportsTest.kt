package app.focustasks.domain.reports

import app.focustasks.data.db.SessionStatus
import app.focustasks.data.settings.ReportPeriod
import app.focustasks.domain.timer.TimerPhase
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportsTest {
    private val utc = ZoneId.of("UTC")
    private val berlin = ZoneId.of("Europe/Berlin")
    private val calendar = ReportCalendar(utc)
    private val today = LocalDate.of(2026, 1, 14)
    private val projects = mapOf(1L to ProjectInfo("Work", 0x111111), 2L to ProjectInfo("Home", 0x222222))

    private fun report(data: ReportData, period: ReportPeriod = ReportPeriod.WEEK, anchor: LocalDate = today, cal: ReportCalendar = calendar) =
        buildReport(data, cal, period, anchor, today)

    @Test
    fun emptyDataGivesAnEmptyReport() {
        for (period in ReportPeriod.entries) {
            val report = report(ReportData(), period)
            assertEquals(Totals(), report.totals)
            assertEquals(0L, report.dailyAverageMillis)
            assertTrue(report.byProject.isEmpty() && report.byTask.isEmpty() && report.timeline.rows.isEmpty())
            assertEquals(0L, report.trend.averageMillis)
        }
    }

    @Test
    fun aSessionOverMidnightIsSharedByBothDays() {
        val slices = splitByDay(session("2026-01-13T23:50", 30), calendar)
        assertEquals(listOf(today.minusDays(1), today), slices.map { it.day })
        assertEquals(listOf(10 * MINUTE, 20 * MINUTE), slices.map { it.focusedMillis })

        val data = ReportData(listOf(session("2026-01-13T23:50", 30)))
        assertEquals(20 * MINUTE, report(data, ReportPeriod.DAY).totals.focusedMillis)
        assertEquals(10 * MINUTE, report(data, ReportPeriod.DAY, today.minusDays(1)).totals.focusedMillis)
        // The pomodoro belongs to the day it started.
        assertEquals(0, report(data, ReportPeriod.DAY).totals.pomodoros)
        assertEquals(1, report(data, ReportPeriod.DAY, today.minusDays(1)).totals.pomodoros)
    }

    @Test
    fun theUsersDayStartDecidesTheSplit() {
        val night = ReportCalendar(utc, dayStartMinutes = 3 * 60)
        val late = ReportData(listOf(session("2026-01-14T01:00", 30)))
        assertEquals(0L, report(late, ReportPeriod.DAY, today, night).totals.focusedMillis)
        assertEquals(30 * MINUTE, report(late, ReportPeriod.DAY, today.minusDays(1), night).totals.focusedMillis)
        assertEquals(2, splitByDay(session("2026-01-14T02:45", 30), night).size)
    }

    /** Pauses make the focused time shorter than the span; the parts still add up. */
    @Test
    fun splitPartsAlwaysAddUp() {
        val paused = session("2026-01-13T23:00", 133, focused = 100 * MINUTE + 7)
        assertEquals(paused.focusedMillis, splitByDay(paused, calendar).sumOf { it.focusedMillis })
        val manyDays = session("2026-01-10T12:00", 3 * 24 * 60, focused = 1000)
        assertEquals(4, splitByDay(manyDays, calendar).size)
        assertEquals(1000L, splitByDay(manyDays, calendar).sumOf { it.focusedMillis })
        assertEquals(25 * MINUTE, splitByDay(session("2026-01-14T10:00", 0, focused = 25 * MINUTE), calendar).single().focusedMillis)
    }

    @Test
    fun clockChangeNights() {
        val germany = ReportCalendar(berlin)
        // 29 March 2026: 02:00 jumps to 03:00. 90 real minutes from 23:30 end at 02:00 -> 03:00.
        val spring = session("2026-03-28T23:30", 90, berlin)
        assertEquals(listOf(30 * MINUTE, 60 * MINUTE), splitByDay(spring, germany).map { it.focusedMillis })
        val autumn = session("2026-10-25T00:00", 25 * 60, berlin)
        assertEquals(1, splitByDay(autumn, germany).size)
    }

    @Test
    fun breaksAndAbandonedSessionsDoNotCount() {
        val data = ReportData(
            listOf(
                session("2026-01-14T08:00", 25),
                session("2026-01-14T08:30", 5).copy(kind = TimerPhase.SHORT_BREAK),
                session("2026-01-14T09:00", 25).copy(status = SessionStatus.ABANDONED),
                session("2026-01-14T10:00", 10).copy(status = SessionStatus.PARTIAL),
            ),
        )
        val report = report(data, ReportPeriod.DAY)
        assertEquals(Totals(35 * MINUTE, pomodoros = 1), report.totals)
    }

    @Test
    fun projectsUseCurrentNamesAndKeepDeletedOnes() {
        val data = ReportData(
            sessions = listOf(
                session("2026-01-12T08:00", 30).copy(projectId = 1, projectName = "Old name"),
                session("2026-01-13T08:00", 60).copy(projectName = "Gone", projectColor = 7),
                session("2026-01-14T08:00", 10),
            ),
            projects = projects,
        )
        val shares = report(data).byProject
        assertEquals(listOf("Gone", "Work", null), shares.map { it.name })
        assertEquals(listOf(true, false, false), shares.map { it.deleted })
        assertEquals(0.6f, shares[0].fraction)
        assertEquals(1f, shares.sumOf { it.fraction.toDouble() }.toFloat(), 0.001f)
    }

    @Test
    fun tasksAreRankedByTime() {
        val data = ReportData(
            sessions = listOf(
                session("2026-01-12T08:00", 25).copy(taskId = 5, taskTitle = "Before rename"),
                session("2026-01-13T08:00", 25).copy(taskId = 5, taskTitle = "Before rename"),
                session("2026-01-13T09:00", 40).copy(taskTitle = "Deleted task", projectName = "Work"),
                session("2026-01-13T10:00", 5),
            ),
            taskTitles = mapOf(5L to "Renamed"),
        )
        val shares = report(data).byTask
        assertEquals(listOf("Renamed", "Deleted task", null), shares.map { it.name })
        assertEquals(2, shares[0].pomodoros)
        assertTrue(shares[1].deleted)
    }

    @Test
    fun completedTasksAndPreviousPeriod() {
        val data = ReportData(
            sessions = listOf(session("2026-01-07T08:00", 50), session("2026-01-14T08:00", 25)),
            completed = listOf(CompletedTask(1, at("2026-01-14T12:00"), 1), CompletedTask(2, at("2026-01-06T12:00"), 1)),
        )
        val report = report(data)
        assertEquals(1, report.totals.tasks)
        assertEquals(Totals(50 * MINUTE, 1, 1), report.previous)
    }

    @Test
    fun averagesIgnoreDaysStillToCome() {
        // Monday to Wednesday have begun.
        val data = ReportData(listOf(session("2026-01-12T08:00", 90)))
        val report = report(data)
        assertEquals(30 * MINUTE, report.dailyAverageMillis)
        assertEquals(30 * MINUTE, report.trend.averageMillis)
        assertEquals(7, report.trend.buckets.size)
    }

    @Test
    fun trendBuckets() {
        assertEquals(14, report(ReportData(), ReportPeriod.DAY).trend.buckets.size)
        assertEquals(31, report(ReportData(), ReportPeriod.MONTH).trend.buckets.size)
        val year = report(ReportData(), ReportPeriod.YEAR).trend
        assertEquals(BucketUnit.MONTH, year.unit)
        assertEquals(12, year.buckets.size)
        val custom = DateRange(today.minusDays(99), today)
        val weeks = buildReport(ReportData(), calendar, ReportPeriod.CUSTOM, today, today, custom).trend
        assertEquals(BucketUnit.WEEK, weeks.unit)
        assertEquals(custom.from, weeks.buckets.first().days.from)
        assertEquals(custom.to, weeks.buckets.last().days.to)
        val sunday = ReportCalendar(utc, weekStart = DayOfWeek.SUNDAY)
        assertEquals(DayOfWeek.SUNDAY, report(ReportData(), cal = sunday).trend.buckets.first().days.from.dayOfWeek)
    }

    @Test
    fun filterByProjectAndTag() {
        val data = ReportData(
            sessions = listOf(
                session("2026-01-14T08:00", 25).copy(projectId = 1, taskId = 10),
                session("2026-01-14T09:00", 15).copy(projectId = 2, taskId = 20),
            ),
            completed = listOf(CompletedTask(10, at("2026-01-14T12:00"), 1), CompletedTask(20, at("2026-01-14T12:00"), 2)),
        )
        assertEquals(Totals(25 * MINUTE, 1, 1), report(ReportFilter(projectId = 1).apply(data)).totals)
        assertEquals(Totals(15 * MINUTE, 1, 1), report(ReportFilter(tagTaskIds = setOf(20)).apply(data)).totals)
    }

    @Test
    fun hourlyTimelineKeepsActiveHoursOnly() {
        val data = ReportData(listOf(session("2026-01-14T09:45", 30), session("2026-01-14T12:00", 25)))
        val timeline = report(data, ReportPeriod.DAY).timeline
        assertTrue(timeline.hourly)
        assertEquals(listOf("09", "10", "11", "12"), timeline.rows.map { calendar.localTime(it.hourStart!!).toString().substring(11, 13) })
        assertEquals(0.75f, timeline.rows[0].bars.single().start)
        assertEquals(0.25f, timeline.rows[1].bars.single().end)
        assertTrue(timeline.rows[2].bars.isEmpty())
    }

    @Test
    fun hourlyTimelineOnClockChangeDays() {
        val germany = ReportCalendar(berlin)
        fun rows(start: String, minutes: Long, day: LocalDate) = buildTimeline(
            ReportData(listOf(session(start, minutes, berlin))),
            germany,
            DateRange(day, day),
            day,
        ).rows.map { germany.localTime(it.hourStart!!).hour }

        assertEquals(listOf(1, 3), rows("2026-03-29T01:30", 60, LocalDate.of(2026, 3, 29)))
        assertEquals(listOf(1, 2, 2, 3), rows("2026-10-25T01:30", 170, LocalDate.of(2026, 10, 25)))
    }

    @Test
    fun dayRowsLineUpByClockTime() {
        val data = ReportData(listOf(session("2026-01-12T06:00", 360), session("2026-01-13T23:00", 120)))
        val rows = report(data).timeline.rows
        // Thursday onwards has not begun.
        assertEquals(3, rows.size)
        assertEquals(0.25f, rows[0].bars.single().start)
        assertEquals(0.5f, rows[0].bars.single().end)
        assertEquals(1f, rows[1].bars.single().end)
        assertEquals(1f / 24, rows[2].bars.single().end, 0.0001f)
        assertTrue(report(data, ReportPeriod.YEAR).timeline.rows.isEmpty())
    }
}
