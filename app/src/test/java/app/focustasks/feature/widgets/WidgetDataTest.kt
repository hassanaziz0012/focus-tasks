package app.focustasks.feature.widgets

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.db.ProjectStatus
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.timer.FocusLink
import app.focustasks.testing.TestContainer
import app.focustasks.testing.seedTestData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetDataTest {
    private val test = TestContainer()
    private val app = test.app
    private val data = WidgetData(app)
    private val today = TaskScope.Smart(SmartList.TODAY).key

    @After
    fun close() = test.close()

    @Test
    fun todayHoldsDueAndOverdueOpenTasks() = runTest {
        val seed = app.seedTestData()
        val state = data.tasks(today).first()
        assertNull(state.projectName)
        assertEquals(listOf("Do the laundry", "Write the quarterly report"), state.tasks.map { it.title })
        assertTrue(state.tasks.first().overdue)

        app.tasks.setCompleted(setOf(seed.laundryTask), true)
        assertEquals(1, data.tasks(today).first().total)
    }

    @Test
    fun aProjectListShowsItsOpenTasksUntilItIsArchived() = runTest {
        val seed = app.seedTestData()
        val key = TaskScope.Project(seed.homeProject).key
        val state = data.tasks(key).first()
        assertEquals("Home", state.projectName)
        assertEquals(setOf("Do the laundry", "Plan the garden"), state.tasks.map { it.title }.toSet())

        app.projects.setStatus(seed.homeProject, ProjectStatus.ARCHIVED)
        assertTrue(data.tasks(key).first().missing)
    }

    @Test
    fun theNewDayBeginsAtTheChosenHour() = runTest {
        app.seedTestData()
        // 10:00 on the 14th is still the 13th for someone whose day starts at 11:00.
        test.clock.dayStart = 11 * 60
        assertTrue(data.tasks(today).first().tasks.none { it.title == "Write the quarterly report" })
    }

    @Test
    fun timerNamesTheLinkedTaskAndItsOwnLength() = runTest {
        val seed = app.seedTestData()
        assertEquals(25 * 60_000L, data.timer().first().idleMillis)

        app.tasks.update(seed.reportTask) { it.copy(pomodoroMinutes = 50) }
        app.focusController.linkTask(FocusLink(taskId = seed.reportTask))
        val state = data.timer().first()
        assertEquals("Write the quarterly report", state.taskTitle)
        assertEquals(50 * 60_000L, state.idleMillis)
    }

    @Test
    fun statsAddUpTodayAndTheMonthAgainstTheDailyGoal() = runTest {
        app.seedTestData()
        assertNull(data.stats().first().goal)
        app.goals.setGoal(GoalMetric.FOCUS_MINUTES, GoalPeriod.DAY, 120)

        val state = data.stats().first()
        assertEquals(75 * 60_000L, state.todayMillis)
        assertEquals(3, state.todayPomodoros)
        assertEquals(75 * 60_000L, state.monthMillis)
        assertEquals(GoalProgress(GoalMetric.FOCUS_MINUTES, 75, 120), state.goal)
        assertEquals(0.625f, state.goal!!.fraction)
    }
}
