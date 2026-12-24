package app.focustasks.feature.habits

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.FocusTasksApp
import app.focustasks.core.SystemEvent
import app.focustasks.core.appContainer
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitFocusLink
import app.focustasks.data.db.RewardKind
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.tasks.RecurrenceUnit
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.timer.FocusLink
import app.focustasks.testing.TestContainer
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class HabitsServiceTest {
    private val container = TestContainer()
    private val app = container.app
    private val module = app.habitsModule
    private val service = module.service
    private val today get() = app.time.today()

    private val alarms get() = shadowOf(app.context.getSystemService<AlarmManager>()!!).scheduledAlarms
    private val notifications get() = shadowOf(app.context.getSystemService<NotificationManager>()!!)

    @After
    fun tearDown() = container.close()

    private fun habit(name: String = "Read", target: Int = 1, unit: String = "", link: HabitFocusLink = HabitFocusLink.NONE) =
        HabitEntity(
            name = name, color = 1, targetCount = target, unit = unit, focusLink = link,
            startDate = today, createdAt = app.time.nowMillis(),
        )

    private suspend fun load(id: Long) = app.habits.getHabit(id)!!.habit
    private suspend fun count(id: Long) = service.count(load(id), today)
    private suspend fun habitAwards() = app.rewards.observeLog().first().count { it.kind == RewardKind.HABIT }

    @Test
    fun aTapChecksInAndAnotherUndoes() = runBlocking {
        val id = service.save(habit(), emptyList())
        service.tap(id, today)
        assertEquals(1, count(id))
        service.tap(id, today)
        assertEquals(0, count(id))
        service.tap(id, today)
        assertEquals("one award per habit and day", 1, habitAwards())
    }

    @Test
    fun countsAndMinutesStepUpToTheTarget() = runBlocking {
        val water = service.save(habit("Water", 3, "glasses"), emptyList())
        repeat(3) { service.tap(water, today) }
        assertEquals(3, count(water))
        service.tap(water, today)
        assertEquals(2, count(water))

        val stretch = service.save(habit("Stretch", 12, "min"), emptyList())
        repeat(3) { service.tap(stretch, today) }
        assertEquals(12, count(stretch))
    }

    @Test
    fun pastDaysCanBeFilledInButNotFutureOnes() = runBlocking {
        val id = service.save(habit(), emptyList())
        service.setCount(id, today.minusDays(2), 1)
        service.setCount(id, today.plusDays(1), 1)
        assertEquals(listOf(today.minusDays(2)), app.habits.observeCheckIns(id).first().map { it.date })
    }

    @Test
    fun focusTimeChecksInLinkedHabitsOnly() = runBlocking {
        val project = app.projects.createProject("Study", 1)
        val task = app.tasks.create(NewTask("Chapter", projectId = project))
        val linked = service.save(habit("Study", 2, link = HabitFocusLink.PROJECT).copy(linkedProjectId = project), emptyList())
        val any = service.save(habit("Focus", link = HabitFocusLink.ANY), emptyList())
        val other = service.save(habit("Other"), emptyList())

        service.startFocus(load(linked))
        assertEquals(FocusLink(projectId = project), container.timer.state.value.link)
        container.timer.linkTask(FocusLink(taskId = task))
        container.clock.advanceMinutes(25)
        container.timer.finishPhase()

        assertEquals(1, count(linked))
        assertEquals(1, count(any))
        assertEquals(0, count(other))
    }

    @Test
    fun minutesHabitsCountFocusedMinutesAndManualEditsStillWork() = runBlocking {
        val id = service.save(habit("Deep work", 60, "min", HabitFocusLink.ANY).copy(focusMinutesPerCount = 1), emptyList())
        container.timer.start()
        container.clock.advanceMinutes(20)
        container.timer.stop(keepTime = true)
        assertEquals(20, count(id))
        service.setCount(id, today, 5)
        assertEquals(5, count(id))
    }

    @Test
    fun remindersAreScheduledSkippedWhenDoneAndCancelled() = runBlocking {
        // Now is 10:00 on a Wednesday.
        val id = service.save(habit(), listOf(18 * 60))
        val sixPm = app.time.nowMillis() + Duration.ofHours(8).toMillis()
        assertEquals(listOf(sixPm), alarms.map { it.triggerAtMs })

        service.tap(id, today)
        assertEquals("done today, so tomorrow", listOf(sixPm + Duration.ofDays(1).toMillis()), alarms.map { it.triggerAtMs })

        service.setArchived(id, true)
        assertTrue(alarms.isEmpty())
        service.setArchived(id, false)
        assertEquals(1, alarms.size)
        service.delete(id)
        assertTrue(alarms.isEmpty())
    }

    @Test
    fun remindersComeBackAfterAReboot() = runBlocking {
        service.save(habit(), listOf(9 * 60, 18 * 60))
        module.reminders.cancelAll()
        assertTrue(alarms.isEmpty())
        module.onSystemEvent(SystemEvent.BOOT)
        assertEquals(2, alarms.size)
    }

    @Test
    fun aReminderNotifiesOnlyWhileThereIsSomethingToDo() = runBlocking {
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val id = service.save(habit(), listOf(18 * 60))
        service.onReminder(id)
        assertNotNull(notifications.getNotification("habit", id.toInt()))
        service.complete(id, today)
        assertEquals(0, notifications.allNotifications.size)
        service.onReminder(id)
        assertEquals(0, notifications.allNotifications.size)
    }

    @Test
    fun theNotificationActionMarksDone() = runBlocking {
        // A receiver works on the application's own container.
        val real = ApplicationProvider.getApplicationContext<FocusTasksApp>()
        val own = real.appContainer
        val day = own.time.today()
        val id = own.habitsModule.service.save(habit().copy(startDate = day), emptyList())
        val intent = Intent(HabitReminders.ACTION_DONE, Uri.parse("focustasks://habit-reminder/$id"))
        HabitReminderReceiver().onReceive(real, intent)
        withTimeout(5_000) {
            own.habits.observeCheckIns(id).first { it.isNotEmpty() }
        }
        assertEquals(1, own.habitsModule.service.count(own.habits.getHabit(id)!!.habit, day))
    }

    @Test
    fun theDayStartHourKeepsLateNightsOnTheDayBefore() = runBlocking {
        val id = service.save(habit(), emptyList())
        container.clock.dayStart = 4 * 60
        container.clock.advance(Duration.ofHours(15)) // 01:00 the next calendar day
        service.tap(id, today)
        assertEquals(listOf(java.time.LocalDate.of(2026, 1, 14)), app.habits.observeCheckIns(id).first().map { it.date })
    }

    /** A recurring task works as a habit: completing it brings the next one. */
    @Test
    fun aRepeatingTaskComesBackAfterCompletion() = runBlocking {
        val id = app.tasks.create(NewTask("Meditate", dueDate = today, recurrence = RecurrenceRule(RecurrenceUnit.DAY)))
        app.tasks.setCompleted(setOf(id), true)
        val next = app.tasks.observe(TaskScope.Smart(SmartList.TOMORROW)).first()
        assertEquals(listOf("Meditate"), next.map { it.task.title })
    }

    /** Dying halfway is a failing write here; the timer then delivers the same run again. */
    @Test
    fun aFocusWhoseCreditFailedCountsOnceWhenDeliveredAgain() = runBlocking {
        val id = service.save(habit(link = HabitFocusLink.ANY), emptyList())
        val database = app.database.openHelper.writableDatabase
        suspend fun deliver() = service.onFocus("run-1", app.time.nowMillis(), 25 * 60_000L, FocusLink.None)

        database.execSQL("CREATE TRIGGER broken BEFORE INSERT ON habit_checkins BEGIN SELECT RAISE(ABORT, 'died'); END")
        assertTrue(runCatching { deliver() }.isFailure)
        assertEquals(0, count(id))

        database.execSQL("DROP TRIGGER broken")
        deliver()
        assertEquals(1, count(id))
        deliver()
        assertEquals(1, count(id))
        assertEquals(1, habitAwards())
    }
}
