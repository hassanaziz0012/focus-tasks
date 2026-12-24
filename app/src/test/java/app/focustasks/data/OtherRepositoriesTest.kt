package app.focustasks.data

import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.AppJson
import app.focustasks.data.db.AppListType
import app.focustasks.data.db.DatabaseDump
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitSchedule
import app.focustasks.data.db.PlantEntity
import app.focustasks.data.db.RewardKind
import app.focustasks.data.db.SessionStatus
import app.focustasks.data.repo.goalOn
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.testing.TestContainer
import app.focustasks.testing.seedTestData
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OtherRepositoriesTest {
    private val test = TestContainer()
    private val container = test.app
    private val clock = test.clock
    private val today: LocalDate = LocalDate.of(2026, 1, 14)
    private val minute = 60_000L

    @After
    fun close() = test.close()

    private fun session(minutes: Long, runId: String? = null, status: SessionStatus = SessionStatus.COMPLETED) =
        FocusSessionEntity(
            runId = runId,
            startAt = clock.nowMillis(),
            endAt = clock.nowMillis() + minutes * minute,
            focusedMillis = minutes * minute,
            status = status,
            createdAt = clock.nowMillis(),
        )

    // Sessions

    @Test
    fun `a run is recorded once`() = runTest {
        val first = container.sessions.record(session(25, "run"), FocusLink.None)
        val second = container.sessions.record(session(25, "run"), FocusLink.None)
        assertEquals(first, second)
        assertEquals(1, container.sessions.getAll().size)
    }

    @Test
    fun `subtask sessions belong to the parent task`() = runTest {
        val data = container.seedTestData()
        val subtask = container.tasks.getTask(data.reportTask)!!.subtasks.first()
        val id = container.sessions.record(session(25), FocusLink(subtaskId = subtask.id))
        val saved = container.sessions.get(id)!!
        assertEquals(data.reportTask, saved.taskId)
        assertEquals("Collect numbers", saved.subtaskTitle)
        assertEquals("Client work", saved.projectName)
    }

    @Test
    fun `a link to something deleted does not break recording`() = runTest {
        val id = container.sessions.record(session(25), FocusLink(taskId = 999, projectId = 998))
        assertNull(container.sessions.get(id)!!.taskId)
    }

    @Test
    fun `totals leave out abandoned sessions and breaks`() = runTest {
        container.sessions.record(session(25), FocusLink.None)
        container.sessions.record(session(10, status = SessionStatus.PARTIAL), FocusLink.None)
        container.sessions.record(session(7, status = SessionStatus.ABANDONED), FocusLink.None)
        container.sessions.record(session(5).copy(kind = TimerPhase.SHORT_BREAK), FocusLink.None)
        val totals = container.sessions.observeTotals(today, today).first()
        assertEquals(35 * minute, totals.focusedMillis)
        assertEquals(1, totals.pomodoros)
        assertEquals(0, container.sessions.observeTotals(today.plusDays(1), today.plusDays(1)).first().pomodoros)
    }

    // Tags

    @Test
    fun `tag names are unique ignoring case`() = runTest {
        val id = container.tags.getOrCreate("#Home", 1)
        assertEquals(id, container.tags.getOrCreate("home ", 2))
        val other = container.tags.getOrCreate("work", 3)
        val tag = container.tags.observeTag(other).first()!!
        assertFalse(container.tags.update(tag.copy(name = "HOME")))
        assertTrue(container.tags.update(tag.copy(name = "Work")))
    }

    @Test
    fun `deleting a tag keeps its tasks`() = runTest {
        val data = container.seedTestData()
        assertEquals(1, container.tags.observeTagsWithCounts().first().single().openTasks)
        container.tags.delete(data.urgentTag)
        assertTrue(container.tasks.getTask(data.reportTask)!!.tags.isEmpty())
        assertTrue(container.tasks.observe(TaskScope.Tag(data.urgentTag)).first().isEmpty())
    }

    // Goals

    @Test
    fun `changing a goal leaves past days alone`() = runTest {
        container.goals.setGoal(GoalMetric.FOCUS_MINUTES, GoalPeriod.DAY, 60)
        clock.advanceMinutes(2 * 24 * 60)
        container.goals.setGoal(GoalMetric.FOCUS_MINUTES, GoalPeriod.DAY, 90)
        container.goals.setGoal(GoalMetric.FOCUS_MINUTES, GoalPeriod.DAY, 120)
        val goals = container.goals.observeGoals().first()
        fun on(day: LocalDate) = goals.goalOn(day, GoalMetric.FOCUS_MINUTES, GoalPeriod.DAY)
        assertNull(on(today.minusDays(1)))
        assertEquals(60, on(today.plusDays(1)))
        assertEquals(120, on(today.plusDays(2)))
        assertEquals(2, goals.size)
    }

    // Habits

    @Test
    fun `habits keep reminders and check-ins`() = runTest {
        val habits = container.habits
        val id = habits.save(
            HabitEntity(
                name = "Read",
                color = 0,
                schedule = HabitSchedule.WEEKDAYS,
                weekdays = Weekdays.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
                startDate = today,
                createdAt = 0,
            ),
            reminderMinutes = listOf(480, 480, 1200),
        )
        val saved = habits.getHabit(id)!!
        assertEquals(listOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), saved.habit.weekdays.days)
        assertEquals(2, saved.reminders.size)

        habits.updateCheckIn(id, today) { it.copy(count = it.count + 1) }
        habits.updateCheckIn(id, today) { it.copy(count = it.count + 1) }
        assertEquals(2, habits.observeCheckIns(id).first().single().count)
        habits.updateCheckIn(id, today) { it.copy(count = 0) }
        assertTrue(habits.observeCheckIns(id).first().isEmpty())

        habits.setArchived(id, true)
        assertTrue(habits.observeActive().first().isEmpty())
        assertEquals(1, habits.observeArchived().first().size)
    }

    // Rewards

    @Test
    fun `the same cause is rewarded and collected once`() = runTest {
        val rewards = container.rewards
        rewards.plant(PlantEntity(species = "oak", pointsToGrow = 100, plantedAt = 0))
        assertTrue(rewards.award("session:1", RewardKind.FOCUS, 25))
        assertFalse(rewards.award("session:1", RewardKind.FOCUS, 25))
        val entry = rewards.observeUncollected().first().single()
        val grow = { plant: PlantEntity, points: Int -> plant.copy(points = plant.points + points) }
        assertTrue(rewards.collect(entry.id, grow))
        assertFalse(rewards.collect(entry.id, grow))
        assertEquals(25, rewards.getGrowingPlant()!!.points)
        assertEquals(25, rewards.observeCollectedPoints().first())
        assertEquals(listOf(today), rewards.daysWith(RewardKind.FOCUS))
        assertTrue(rewards.unlock("first"))
        assertFalse(rewards.unlock("first"))
    }

    // Strict mode

    @Test
    fun `block and allow lists are separate`() = runTest {
        container.strictApps.set("com.example", "Example", AppListType.BLOCK, listed = true)
        assertEquals(1, container.strictApps.observe(AppListType.BLOCK).first().size)
        assertTrue(container.strictApps.observe(AppListType.ALLOW).first().isEmpty())
        container.strictApps.set("com.example", "Example", AppListType.BLOCK, listed = false)
        assertTrue(container.strictApps.observe(AppListType.BLOCK).first().isEmpty())
    }

    // Dump

    @Test
    fun `a dump restores the identical database`() = runTest {
        container.seedTestData()
        container.rewards.award("x", RewardKind.TASK_COMPLETED, 5)
        val dao = container.database.dumpDao()
        val before = dao.dump()
        val json = AppJson.encodeToString(DatabaseDump.serializer(), before)

        val other = TestContainer()
        other.app.database.dumpDao().replaceAll(AppJson.decodeFromString(DatabaseDump.serializer(), json))
        assertEquals(before, other.app.database.dumpDao().dump())
        other.close()
    }

    @Test
    fun `a broken dump changes nothing`() = runTest {
        container.seedTestData()
        val dao = container.database.dumpDao()
        val before = dao.dump()
        val broken = before.copy(projects = emptyList())
        assertThrows(SQLiteConstraintException::class.java) { kotlinx.coroutines.runBlocking { dao.replaceAll(broken) } }
        assertEquals(before, dao.dump())
    }
}
