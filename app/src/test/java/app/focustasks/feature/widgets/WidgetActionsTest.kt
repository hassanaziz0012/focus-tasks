package app.focustasks.feature.widgets

import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.appContainer
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.timer.TimerState
import app.focustasks.testing.TestContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Widget actions run against the application's own container, as after a cold start by a tap. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WidgetActionsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val app get() = context.appContainer
    private val id = object : GlanceId {}

    private fun taskId(value: Long): ActionParameters = actionParametersOf(TaskIdKey to value)

    @Test
    fun tickingATaskCompletesIt() = runBlocking {
        val task = app.tasks.create(NewTask("Water the plants"))
        CompleteTaskAction().onAction(context, id, taskId(task))
        assertTrue(app.tasks.getTask(task)!!.task.isCompleted)
    }

    @Test
    fun playStartsFocusOnTheTaskAndTheTimerButtonsDriveIt() = runBlocking {
        val task = app.tasks.create(NewTask("Water the plants"))
        val state = app.focusController.state

        FocusTaskAction().onAction(context, id, taskId(task))
        assertTrue(state.value.isFocusing)
        assertEquals(task, state.value.link.taskId)

        PauseTimerAction().onAction(context, id, actionParametersOf())
        assertTrue(state.value.isPaused)
        ResumeTimerAction().onAction(context, id, actionParametersOf())
        assertTrue(state.value.isRunning)

        app.focusController.stop()
        StartTimerAction().onAction(context, id, actionParametersOf())
        assertTrue(state.value.isRunning)
        app.focusController.stop()
    }

    @Test
    fun aBurstOfChangesRedrawsOnce() = runTest {
        val test = TestContainer(dispatcher = UnconfinedTestDispatcher(testScheduler))
        var redraws = 0
        val module = test.app.widgetsModule
        module.redraw = { redraws++ }
        // Straight to the observers: database writes would let virtual time pass between them.
        module.taskObservers.single().onTasksChanged(setOf(1L))
        module.taskObservers.single().onTasksChanged(setOf(2L))
        module.focusObservers.single().onStateChanged(TimerState())
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, redraws)
        assertEquals(1, module.revision.first())
        test.close()
    }

    @Test
    fun anAlarmIsSetForTheStartOfTheNextDay() = runBlocking {
        app.widgetsModule.refreshNow()
        val alarm = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single()
        val time = app.time
        assertEquals(time.startOfDay(time.today().plusDays(1)) + 1_000, alarm.triggerAtMs)
    }

    @Test
    fun threeWidgetsAreOfferedToTheLauncher() {
        val registered = context.packageManager
            .queryBroadcastReceivers(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(context.packageName), 0)
            .map { it.activityInfo.name }
        listOf(TasksWidgetReceiver::class, TimerWidgetReceiver::class, StatsWidgetReceiver::class)
            .forEach { assertTrue(it.java.name in registered) }
        assertNotNull(context.packageManager.getActivityInfo(ComponentName(context, WidgetConfigActivity::class.java), 0))
    }
}
