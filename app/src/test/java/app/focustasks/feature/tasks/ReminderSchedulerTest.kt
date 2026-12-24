package app.focustasks.feature.tasks

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.R
import app.focustasks.core.SystemEvent
import app.focustasks.core.appContainer
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.notifications.Channels
import app.focustasks.core.notifications.NotificationIds
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.testing.FakeTimeSource
import app.focustasks.testing.TestContainer
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(AndroidJUnit4::class)
class ReminderSchedulerTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val test = TestContainer()
    private val container = test.app
    private val clock: FakeTimeSource = test.clock
    private val scheduler = container.tasksModule.reminders
    private val today: LocalDate = LocalDate.of(2026, 1, 14)
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val alarms get() = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        Channels.createAll(context)
    }

    @After
    fun close() = test.close()

    private fun alarm(action: String) = alarms.scheduledAlarms.singleOrNull { shadowOf(it.operation).savedIntent.action == action }
    private fun millis(at: LocalDateTime) = at.atZone(clock.zone()).toInstant().toEpochMilli()
    private fun shown(taskId: Long): Notification? =
        manager.activeNotifications.singleOrNull { it.tag == ReminderScheduler.TAG && it.id == taskId.toInt() }?.notification
    private fun daily(id: Int) = manager.activeNotifications.singleOrNull { it.tag == null && it.id == id }?.notification
    private fun title(notification: Notification?) = notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    private fun text(notification: Notification?) = notification?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
    private suspend fun task(vararg at: LocalDateTime, repeat: RecurrenceRule? = null) =
        container.tasks.create(NewTask("Call Mara", dueDate = today, recurrence = repeat, reminders = at.toList()))

    @Test
    fun `the alarm is exact, wakes in Doze, and follows the earliest reminder`() = runBlocking {
        task(today.atTime(15, 0))
        assertEquals(millis(today.atTime(15, 0)), alarm(ReminderScheduler.ACTION_REMINDERS)!!.triggerAtMs)
        val early = task(today.atTime(11, 30))
        val armed = alarm(ReminderScheduler.ACTION_REMINDERS)!!
        assertEquals(millis(today.atTime(11, 30)), armed.triggerAtMs)
        assertEquals(AlarmManager.RTC_WAKEUP, armed.type)
        assertTrue(armed.isAllowWhileIdle)
        assertEquals(0L, armed.windowLengthMs)
        container.tasks.setCompleted(setOf(early), true)
        assertEquals(millis(today.atTime(15, 0)), alarm(ReminderScheduler.ACTION_REMINDERS)!!.triggerAtMs)
    }

    @Test
    fun `without the exact alarm permission it still arms an alarm that works in Doze`() = runBlocking {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        task(today.atTime(15, 0))
        assertTrue(alarm(ReminderScheduler.ACTION_REMINDERS)!!.isAllowWhileIdle)
        assertEquals(listOf(app.focustasks.core.AppPermission.EXACT_ALARMS), missingReminderAccess(context))
    }

    @Test
    fun `it shows the task at its time, opens it, and arms the next one`() = runBlocking {
        val id = task(today.atTime(11, 0), today.atTime(12, 0))
        assertNull(shown(id))
        clock.setWallClock(today.atTime(11, 0))
        scheduler.fireDue()
        val notification = shown(id)
        assertEquals("Call Mara", title(notification))
        assertEquals("Today", text(notification))
        assertEquals(Channels.TASK_REMINDERS, notification!!.channelId)
        assertEquals(DeepLink.Task(id), DeepLink.from(shadowOf(notification.contentIntent).savedIntent))
        assertEquals(
            listOf("Complete", "Snooze 10 min", "Start focus"),
            notification.actions.map { it.title.toString() },
        )
        assertEquals(millis(today.atTime(12, 0)), alarm(ReminderScheduler.ACTION_REMINDERS)!!.triggerAtMs)
        manager.cancelAll()
        scheduler.fireDue()
        assertNull("a reminder shows once", shown(id))
    }

    @Test
    fun `after a reboot missed reminders show and later ones are armed again`() = runBlocking {
        val missed = task(today.atTime(11, 0))
        task(today.atTime(20, 0))
        alarms.scheduledAlarms.toList().forEach { (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(it.operation!!) }
        clock.reboot(off = Duration.ofHours(3))
        container.onSystemEvent(SystemEvent.BOOT)
        assertNotNull(shown(missed))
        assertEquals(millis(today.atTime(20, 0)), alarm(ReminderScheduler.ACTION_REMINDERS)!!.triggerAtMs)
    }

    @Test
    fun `restoring a backup clears the old alarms and notifications and arms the new ones`() = runBlocking {
        val id = task(today.atTime(10, 30), today.atTime(18, 0))
        clock.setWallClock(today.atTime(10, 30))
        scheduler.fireDue()
        container.onSystemEvent(SystemEvent.BEFORE_RESTORE)
        assertNull(shown(id))
        assertNull(alarm(ReminderScheduler.ACTION_REMINDERS))
        container.onSystemEvent(SystemEvent.DATA_RESTORED)
        assertEquals(millis(today.atTime(18, 0)), alarm(ReminderScheduler.ACTION_REMINDERS)!!.triggerAtMs)
    }

    @Test
    fun `reminders from days ago are not news`() = runBlocking {
        val id = task(today.atTime(11, 0))
        clock.reboot(off = Duration.ofDays(3))
        container.onSystemEvent(SystemEvent.BOOT)
        assertNull(shown(id))
        assertTrue(container.tasks.pendingReminders().isEmpty())
    }

    @Test
    fun `a time zone change keeps the wall clock time`() = runBlocking {
        task(today.atTime(18, 0))
        clock.zoneId = ZoneId.of("Asia/Karachi")
        container.onSystemEvent(SystemEvent.TIME_CHANGED)
        assertEquals(millis(today.atTime(18, 0)), alarm(ReminderScheduler.ACTION_REMINDERS)!!.triggerAtMs)
    }

    @Test
    fun `editing a task into the past does not ring`() = runBlocking {
        val id = container.tasks.create(NewTask("Later", dueDate = today.plusDays(1), reminders = listOf(today.plusDays(1).atTime(9, 0))))
        container.tasks.reschedule(setOf(id), today)
        assertEquals(today.atTime(9, 0), container.tasks.getTask(id)!!.reminders.single().remindAt)
        assertNull(shown(id))
        assertNull(alarm(ReminderScheduler.ACTION_REMINDERS))
    }

    @Test
    fun `completing a repeating task arms its next reminder and clears the notification`() = runBlocking {
        val id = task(today.atTime(10, 30), repeat = RecurrenceRule.Daily)
        clock.setWallClock(today.atTime(10, 30))
        scheduler.fireDue()
        scheduler.complete(id)
        assertNull(shown(id))
        assertTrue(container.tasks.getTask(id)!!.task.isCompleted)
        assertEquals(millis(today.plusDays(1).atTime(10, 30)), alarm(ReminderScheduler.ACTION_REMINDERS)!!.triggerAtMs)
    }

    @Test
    fun `deleting a task clears its notification`() = runBlocking {
        val id = task(today.atTime(10, 30))
        clock.setWallClock(today.atTime(10, 31))
        scheduler.fireDue()
        container.tasks.delete(setOf(id))
        assertNull(shown(id))
    }

    @Test
    fun `snooze rings again after the chosen time`() = runBlocking {
        container.settings.update { it.copy(notifications = it.notifications.copy(snoozeMinutes = 20)) }
        val id = task(today.atTime(11, 0))
        clock.setWallClock(today.atTime(11, 1))
        scheduler.fireDue()
        scheduler.snooze(id, container.tasks.getTask(id)!!.reminders.single().id)
        assertNull(shown(id))
        assertEquals(millis(today.atTime(11, 21)), alarm(ReminderScheduler.ACTION_REMINDERS)!!.triggerAtMs)
        clock.setWallClock(today.atTime(11, 21))
        scheduler.fireDue()
        assertNotNull(shown(id))
    }

    @Test
    fun `start focus links the task to the timer`() = runBlocking {
        val id = task(today.atTime(11, 0))
        scheduler.startFocus(id)
        assertTrue(test.timer.state.value.isFocusing)
        assertEquals(id, test.timer.state.value.link.taskId)
    }

    @Test
    fun `without the notification permission nothing is posted and the reminder is not lost`() = runBlocking {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(manager).setNotificationsEnabled(false)
        val id = task(today.atTime(11, 0))
        clock.setWallClock(today.atTime(11, 0))
        scheduler.fireDue()
        assertNull(shown(id))
        assertEquals(1, container.tasks.getTask(id)!!.reminders.size)
        assertTrue(app.focustasks.core.AppPermission.NOTIFICATIONS in missingReminderAccess(context))
    }

    @Test
    fun `the daily plan and review follow the settings`() = runBlocking {
        container.tasksModule.onAppStart()
        assertNull(alarm(ReminderScheduler.ACTION_DAILY_PLAN))
        container.settings.update {
            it.copy(notifications = it.notifications.copy(dailyPlan = true, dailyPlanMinute = 8 * 60, dailyReview = true, dailyReviewMinute = 20 * 60))
        }
        assertEquals("8:00 is over", millis(today.plusDays(1).atTime(8, 0)), alarm(ReminderScheduler.ACTION_DAILY_PLAN)!!.triggerAtMs)
        assertEquals(millis(today.atTime(20, 0)), alarm(ReminderScheduler.ACTION_DAILY_REVIEW)!!.triggerAtMs)

        container.tasks.create(NewTask("Old", dueDate = today.minusDays(1), estimatedPomodoros = 2))
        container.tasks.create(NewTask("New", dueDate = today, priority = Priority.LOW))
        scheduler.showDailyPlan()
        assertEquals("2 tasks for today", title(daily(NotificationIds.DAILY_PLAN)))
        assertEquals("1 overdue · about 50 min", text(daily(NotificationIds.DAILY_PLAN)))

        container.tasks.setCompleted(setOf(container.tasks.create(NewTask("Done"))), true)
        scheduler.showDailyReview()
        assertEquals("You finished 1 task and focused for 0 min.", text(daily(NotificationIds.DAILY_REVIEW)))
        assertEquals(DeepLink.Reports, DeepLink.from(shadowOf(daily(NotificationIds.DAILY_REVIEW)!!.contentIntent).savedIntent))

        container.settings.update { it.copy(notifications = it.notifications.copy(dailyPlan = false)) }
        assertNull(alarm(ReminderScheduler.ACTION_DAILY_PLAN))
    }

    /** The buttons go through the manifest receiver and the application's own container. */
    @Test
    fun `the notification's buttons work`() = runBlocking {
        val app = context.appContainer
        val time = app.time as FakeTimeSource
        val id = app.tasks.create(NewTask("Water the plants", reminders = listOf(today.atTime(11, 0))))
        time.setWallClock(today.atTime(11, 0))
        app.tasksModule.reminders.fireDue()
        send(shown(id)!!.actions.first { it.title == context.getString(R.string.tasks_reminder_complete) }.actionIntent)
        repeat(100) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            if (app.tasks.getTask(id)!!.task.isCompleted) return@runBlocking
            Thread.sleep(20)
        }
        throw AssertionError("not completed")
    }

    private fun send(intent: PendingIntent) {
        intent.send()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }
}
