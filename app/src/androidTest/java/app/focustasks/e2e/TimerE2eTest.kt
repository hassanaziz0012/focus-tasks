package app.focustasks.e2e

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.focustasks.core.SystemEvent
import app.focustasks.core.nav.TopLevel
import app.focustasks.core.notifications.NotificationIds
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.SessionStatus
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStatus
import app.focustasks.feature.timer.TimerTags
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The real timer on a device: service, alarms and notifications. A "minute" takes 200 ms, so a pomodoro 5 s. */
class TimerE2eTest : E2eTest() {
    private val timer get() = container.focusController
    private var task = 0L

    override suspend fun prepare() {
        timer.setMode(TimerMode.POMODORO)
        timer.linkTask(FocusLink.None)
        container.settings.update { it.copy(timer = it.timer.copy(autoStartBreaks = true, autoStartPomodoros = false)) }
        task = container.tasks.create(NewTask("Water the plants"))
    }

    private fun tap(tag: String) {
        waitForTag(tag)
        compose.onNodeWithTag(tag).performClick()
    }

    private fun await(timeoutMillis: Long = 20_000, what: (TimerState) -> Boolean) = runBlocking { withTimeout(timeoutMillis) { timer.state.first(what) } }

    private fun sessions(): List<FocusSessionEntity> = runBlocking {
        container.timerModule.awaitDelivered()
        container.sessions.getAll()
    }

    private fun notification(id: Int): Notification? =
        context.getSystemService<NotificationManager>()!!.activeNotifications.firstOrNull { it.id == id }?.notification

    private fun openTimer() = tap(TopLevel.TIMER.testTag)

    @Test
    fun aFullCycleForATask() {
        openTimer()
        tap(TimerTags.TASK)
        tap(TimerTags.pickTask(task))
        compose.waitUntil(15_000) { timer.state.value.link.taskId == task }
        tap(TimerTags.START)
        await { it.isFocusing }
        await { it.isRunning && it.phase == TimerPhase.SHORT_BREAK }
        await { it.status == TimerStatus.AWAITING_NEXT && it.isFocus }
        val records = sessions()
        assertEquals(listOf(TimerPhase.FOCUS, TimerPhase.SHORT_BREAK), records.map { it.kind })
        assertEquals("Water the plants", records.first().taskTitle)
        assertEquals(SessionStatus.COMPLETED, records.first().status)
        compose.waitUntil(15_000) { notification(NotificationIds.TIMER_DONE) != null }
    }

    /** Pomodoro, short break, pomodoro, long break, each starting by itself and in view as a notification. */
    @Test
    fun aCycleEndsWithALongBreak() {
        runBlocking {
            container.settings.update {
                // Earlier tests may have left the cycle half done.
                it.copy(timer = it.timer.copy(longBreakEvery = timer.state.value.completedInCycle + 2, shortBreakMinutes = 10, longBreakMinutes = 60, autoStartPomodoros = true))
            }
        }
        openTimer()
        tap(TimerTags.START)
        await { it.isFocusing }
        compose.waitUntil(15_000) { notification(NotificationIds.TIMER) != null }
        await(60_000) { it.isRunning && it.phase == TimerPhase.LONG_BREAK }
        compose.waitUntil(15_000) { notification(NotificationIds.TIMER_DONE) != null }
        assertEquals(listOf(TimerPhase.FOCUS, TimerPhase.SHORT_BREAK, TimerPhase.FOCUS), sessions().map { it.kind })
        assertTrue(notification(NotificationIds.TIMER) != null)
        tap(TimerTags.SKIP)
        await { it.isFocusing && it.completedInCycle == 0 }
        assertEquals(2, sessions().count { it.isPomodoro })
    }

    @Test
    fun pauseHoldsTheTimeAndStopKeepsIt() {
        // Long enough not to end on a slow emulator.
        runBlocking { container.settings.update { it.copy(timer = it.timer.copy(pomodoroMinutes = 240)) } }
        openTimer()
        tap(TimerTags.START)
        tap(TimerTags.PAUSE)
        val paused = await { it.isPaused }
        tap(TimerTags.RESUME)
        await { it.isRunning && it.accumulatedMillis == paused.accumulatedMillis }
        tap(TimerTags.STOP)
        tap(TimerTags.STOP_KEEP)
        await { it.status == TimerStatus.IDLE }
        assertEquals(SessionStatus.PARTIAL, sessions().single().status)
    }

    @Test
    fun theNotificationControlsTheTimerInTheBackground() {
        runBlocking { container.settings.update { it.copy(timer = it.timer.copy(pomodoroMinutes = 240)) } }
        openTimer()
        tap(TimerTags.START)
        await { it.isFocusing }
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        fun press(label: String) {
            compose.waitUntil(20_000) { notification(NotificationIds.TIMER)?.actions?.any { it.title == label } == true }
            notification(NotificationIds.TIMER)!!.actions.first { it.title == label }.actionIntent.send()
        }
        assertTrue(notification(NotificationIds.TIMER)?.let { it.flags and Notification.FLAG_FOREGROUND_SERVICE != 0 } ?: true)
        press("Pause")
        await { it.isPaused }
        press("Resume")
        await { it.isRunning }
        press("Stop")
        await { it.status == TimerStatus.IDLE }
        compose.waitUntil(15_000) { notification(NotificationIds.TIMER) == null }
        assertEquals(1, sessions().size)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    @Test
    fun aPhaseEndsInTheBackground() {
        openTimer()
        tap(TimerTags.START)
        await { it.isFocusing }
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        await { it.phase == TimerPhase.SHORT_BREAK || it.status == TimerStatus.AWAITING_NEXT }
        runBlocking { container.onSystemEvent(SystemEvent.BOOT) }
        assertEquals(1, sessions().count { it.kind == TimerPhase.FOCUS })
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    @Test
    fun theEndIsSetAsAnAlarmClock() {
        runBlocking {
            container.settings.update { it.copy(timer = it.timer.copy(pomodoroMinutes = 240)) }
            timer.start()
        }
        val end = System.currentTimeMillis() + timer.state.value.remainingMillis(container.time.stamp())
        val alarms = context.getSystemService<AlarmManager>()!!
        compose.waitUntil(15_000) { alarms.nextAlarmClock?.let { abs(it.triggerTime - end) < 2_000 } == true }
    }

    @Test
    fun leavingTheAppShowsASmallWindow() {
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))
        runBlocking {
            container.settings.update { it.copy(timer = it.timer.copy(pomodoroMinutes = 240, pictureInPicture = true)) }
        }
        openTimer()
        tap(TimerTags.START)
        await { it.isFocusing }
        waitForTag(TimerTags.PAUSE)
        val activity = compose.activity
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressHome()
        compose.waitUntil(20_000) { activity.isInPictureInPictureMode }
    }

    @Test
    fun theFloatingTimerShowsOverOtherApps() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        fun overlays() = WindowInspector.getGlobalWindowViews().count {
            (it.layoutParams as? WindowManager.LayoutParams)?.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }
        runBlocking {
            container.settings.update { it.copy(timer = it.timer.copy(pomodoroMinutes = 240, floatingTimer = true)) }
            timer.start()
        }
        assertEquals(0, overlays())
        device.pressHome()
        compose.waitUntil(20_000) { overlays() == 1 }
        runBlocking { timer.stop() }
        compose.waitUntil(20_000) { overlays() == 0 }
    }

    @Test
    fun theMiniTimerFollowsAndFullScreenOpens() {
        runBlocking {
            container.settings.update { it.copy(timer = it.timer.copy(pomodoroMinutes = 240)) }
            timer.start()
        }
        waitForTag(TimerTags.MINI)
        tap(TimerTags.MINI_TOGGLE)
        await { it.isPaused }
        tap(TimerTags.MINI)
        compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag(TimerTags.PHASE) and hasText("Paused")).fetchSemanticsNodes().isNotEmpty() }
        tap(TimerTags.FULL_SCREEN)
        waitForTag(TimerTags.EXIT_FULL_SCREEN)
        tap(TimerTags.EXIT_FULL_SCREEN)
        waitForTag(TimerTags.SETTINGS)
    }
}
