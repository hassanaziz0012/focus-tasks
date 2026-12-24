package app.focustasks.integration

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import app.focustasks.core.AppContainer
import app.focustasks.core.InMemoryJsonStoreFactory
import app.focustasks.core.nav.AppShell
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.nav.ForestDest
import app.focustasks.core.nav.HabitsDest
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.core.nav.TopLevel
import app.focustasks.core.notifications.Channels
import app.focustasks.core.notifications.NotificationIds
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitFocusLink
import app.focustasks.data.db.RewardKind
import app.focustasks.data.db.SessionStatus
import app.focustasks.data.repo.NewTask
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.OptionalFeature
import app.focustasks.data.settings.StrictSettings
import app.focustasks.domain.reports.Totals
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerStatus
import app.focustasks.feature.reports.ReportsViewModel
import app.focustasks.feature.rewards.ForestRoute
import app.focustasks.feature.rewards.RewardTags
import app.focustasks.feature.settings.GeneralSettingsRoute
import app.focustasks.feature.settings.MoreTags
import app.focustasks.feature.settings.NotificationSettingsRoute
import app.focustasks.feature.settings.SettingsTags
import app.focustasks.feature.sound.Alarm
import app.focustasks.feature.sound.FakeSoundOutputs
import app.focustasks.feature.tasks.QuickAddTags
import app.focustasks.feature.tasks.ReminderScheduler
import app.focustasks.feature.tasks.TaskRowTags
import app.focustasks.feature.tasks.TasksTags
import app.focustasks.feature.timer.TimerRoute
import app.focustasks.feature.timer.engine.TimerAction
import app.focustasks.feature.widgets.WidgetData
import app.focustasks.testing.FakeTimeSource
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import app.focustasks.testing.TestContainer
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

/** Every real module in one container, with the real timer. Only the clock, the loudspeaker and the storage are fake. */
class WholeAppTest : ScreenTest() {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val clock = FakeTimeSource()
    private val stores = InMemoryJsonStoreFactory()
    private val database by lazy { AppDatabase.createInMemory(context) }
    private var sound = FakeSoundOutputs()

    /** The container of the running "process". */
    private lateinit var app: AppContainer
    private var task = 0L
    private var habit = 0L

    override fun createContainer() = newProcess()

    private fun newProcess() = TestContainer(clock, fakeTimer = false, stores = stores, database = { database }).also {
        app = it.app
        sound = FakeSoundOutputs()
        app.soundModule.testOutputs = sound.outputs
    }

    private fun restartProcess() {
        app.appScope.cancel()
        newProcess()
        runBlocking {
            app.onAppStart()
            app.timerModule.awaitDelivered()
        }
    }

    private val timer get() = app.focusController
    private val state get() = timer.state.value
    private val strict get() = app.strictModule.guard.status.value

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions("android.permission.POST_NOTIFICATIONS")
        Channels.createAll(context)
        ShadowAlarmManager.reset()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        runBlocking {
            val project = container.projects.createProject("Client work", 0xFF336699.toInt())
            task = app.tasks.create(NewTask("Write the report", projectId = project, dueDate = clock.today(), estimatedPomodoros = 2))
            habit = app.habits.save(
                HabitEntity(
                    name = "Deep work",
                    color = 0,
                    startDate = clock.today().minusDays(7),
                    focusLink = HabitFocusLink.PROJECT,
                    linkedProjectId = project,
                    createdAt = 0,
                ),
                emptyList(),
            )
            app.goals.setGoal(GoalMetric.FOCUS_MINUTES, GoalPeriod.DAY, 25)
            app.settings.update {
                it.copy(
                    sound = it.sound.copy(ambientSound = "rain"),
                    strict = StrictSettings(enabled = true, preventLeaving = true),
                )
            }
            app.onAppStart()
        }
    }

    @After
    fun stopEverything() = app.appScope.cancel()

    private fun settings(change: (AppSettings) -> AppSettings) = runBlocking { app.settings.update(change) }

    private fun eventually(what: String, condition: suspend () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (runBlocking { condition() }) return
            check(System.nanoTime() < end) { "Timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    private fun shows(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun tap(tag: String) {
        eventually(tag) { shows(tag) }
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    /** Time passes to the end of the phase and its alarm goes off. */
    private fun finishPhase() = runBlocking {
        clock.advance(Duration.ofMillis(state.remainingMillis(clock.stamp())))
        app.timerModule.perform(TimerAction.PHASE_END)
    }

    private fun sessions() = runBlocking { app.sessions.getAll() }.filter { it.kind == TimerPhase.FOCUS }
    private fun log() = runBlocking { app.rewards.observeLog().first() }
    private fun points(kind: RewardKind) = log().filter { it.kind == kind }.sumOf { it.points }
    private fun habitMinutes(day: LocalDate = clock.today()) = runBlocking {
        (app.habits.observeCheckIns(habit).first().firstOrNull { it.date == day }?.focusMillis ?: 0) / 60_000
    }

    private fun widgetStats() = runBlocking { WidgetData(app).stats().first() }

    /** What the Reports tab says about today. */
    private fun report(): Totals {
        val reports = ReportsViewModel(app).state
        val watching = CoroutineScope(Dispatchers.Unconfined)
        watching.launch { reports.collect {} }
        eventually("the report") { reports.value.report != null }
        watching.cancel()
        return reports.value.todayTotals
    }

    private fun alarm(action: String) = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .firstOrNull { shadowOf(it.operation).savedIntent.action == action }

    @Test
    fun `a played task runs through every feature`() {
        show { AppShell() }
        tap(TaskRowTags.play(task))
        eventually("focus") { state.isFocusing }

        assertEquals(task, state.link.taskId)
        assertEquals("rain", app.soundModule.player.playing.value)
        eventually("strict mode") { strict.active }
        eventually("the plant") { shows(RewardTags.SESSION_PLANT) }
        assertEquals("Write the report", runBlocking { WidgetData(app).timer().first() }.taskTitle)
        assertEquals("nothing is earned before the end", 0, points(RewardKind.FOCUS))

        finishPhase()

        val session = sessions().single()
        assertEquals(SessionStatus.COMPLETED, session.status)
        assertEquals("Write the report", session.taskTitle)
        assertEquals("Client work", session.projectName)
        assertEquals(1, runBlocking { app.tasks.getTask(task) }!!.completedPomodoros)
        assertTrue(points(RewardKind.FOCUS) >= 25)
        assertTrue(points(RewardKind.GOAL) > 0)
        assertTrue(points(RewardKind.HABIT) > 0)
        assertEquals(25, habitMinutes())
        assertEquals(25 * 60_000L, widgetStats().todayMillis)
        assertEquals(1, widgetStats().todayPomodoros)
        assertEquals(25 * 60_000L, report().focusedMillis)
        assertEquals(1, report().pomodoros)

        // The break: the alarm rings, the noise and strict mode stop.
        assertEquals(TimerPhase.SHORT_BREAK, state.phase)
        assertTrue(state.isRunning)
        assertEquals(listOf(Alarm.resolve("default", TimerPhase.FOCUS)!!.res), sound.alarms)
        assertTrue(app.soundModule.player.alarmSounding.value)
        assertNull(app.soundModule.player.playing.value)
        eventually("strict mode to rest") { !strict.active }

        finishPhase()
        assertEquals(TimerStatus.AWAITING_NEXT, state.status)
        assertEquals(2, sound.alarms.size)

        assertEquals(1, runBlocking { WidgetData(app).tasks("smart:TODAY").first() }.total)
        runBlocking { app.tasks.setCompleted(setOf(task), true) }
        assertTrue(points(RewardKind.TASK_COMPLETED) > 0)
        assertEquals(0, runBlocking { WidgetData(app).tasks("smart:TODAY").first() }.total)
        assertEquals(1, report().tasks)
    }

    @Test
    fun `starting the next phase or dismissing it silences the alarm`() {
        fun ringing() = app.soundModule.player.alarmSounding.value
        fun run(block: suspend () -> Unit) = runBlocking {
            block()
            app.timerModule.awaitDelivered()
        }
        settings { it.copy(timer = it.timer.copy(autoStartBreaks = false)) }
        run { timer.startFocus(FocusLink(taskId = task)) }
        finishPhase()
        assertTrue(ringing())
        run { timer.start() }
        assertFalse(ringing())

        finishPhase()
        assertTrue(ringing())
        run { timer.stop() }
        assertFalse(ringing())

        // A break that starts by itself must not cut the alarm off.
        settings { it.copy(timer = it.timer.copy(autoStartBreaks = true)) }
        run { timer.start() }
        finishPhase()
        assertTrue(state.isRunning)
        assertTrue(ringing())
    }

    @Test
    fun `giving up earns nothing anywhere`() {
        runBlocking {
            timer.startFocus(FocusLink(taskId = task))
            clock.advanceMinutes(10)
            timer.stop()
            app.timerModule.awaitDelivered()
            assertEquals(0, app.tasks.getTask(task)!!.completedPomodoros)
            assertNotNull(app.rewardsModule.engine.state.get().witheredSpecies)
        }
        assertEquals(SessionStatus.ABANDONED, sessions().single().status)
        assertTrue(log().isEmpty())
        assertEquals(0, habitMinutes())
        assertEquals(0, report().focusedMillis)
        assertEquals(0, widgetStats().todayMillis)
        assertNull(app.soundModule.player.playing.value)
        assertTrue(sound.alarms.isEmpty())
        eventually("strict mode to rest") { !strict.active }
    }

    @Test
    fun `a focus survives the death of the process`() {
        runBlocking { timer.startFocus(FocusLink(taskId = task)) }
        clock.advanceMinutes(10)
        // Back while it still runs.
        restartProcess()
        assertTrue(state.isFocusing)
        assertEquals(15 * 60_000L, state.remainingMillis(clock.stamp()))
        assertEquals("rain", app.soundModule.player.playing.value)
        eventually("strict mode") { strict.active }
        // Dead when it ended and found an hour later: recorded once, without a noise.
        app.appScope.cancel()
        clock.advanceMinutes(60)
        restartProcess()
        restartProcess()
        assertEquals(1, sessions().size)
        assertEquals(1, runBlocking { app.tasks.getTask(task) }!!.completedPomodoros)
        assertEquals(25, habitMinutes())
        assertEquals(1, log().count { it.kind == RewardKind.FOCUS })
        assertTrue(sound.alarms.isEmpty())
        assertEquals(25 * 60_000L, report().focusedMillis)
    }

    @Test
    fun `a backup made during a focus restores without it`() {
        val backups = app.backupModule.manager
        val file = Uri.fromFile(File(context.cacheDir, "whole.ftbackup"))
        runBlocking {
            app.tasks.setReminders(task, listOf(LocalDateTime.of(2026, 1, 14, 18, 0)))
            timer.startFocus(FocusLink(taskId = task))
            clock.advanceMinutes(5)
            app.timerModule.awaitDelivered()
            val before = app.database.dumpDao().dump()
            backups.export(file)
            clock.advanceMinutes(5)
            app.tasks.delete(setOf(task))
            app.settings.update { it.copy(sound = it.sound.copy(ambientSound = "ocean"), strict = StrictSettings()) }
            assertTrue(state.isActive)

            backups.restore(backups.read(file))

            assertEquals(before, app.database.dumpDao().dump())
            // The plant of the stopped session withered in data that is gone.
            assertNull(app.rewardsModule.engine.state.get().witheredSpecies)
        }
        assertEquals(TimerStatus.IDLE, state.status)
        assertNull(state.link.taskId)
        assertNull(app.soundModule.player.playing.value)
        assertEquals("rain", app.settings.settings.value.sound.ambientSound)
        assertNotNull(alarm(ReminderScheduler.ACTION_REMINDERS))
        assertNull(alarm(TimerAction.PHASE_END.name))
        // The app goes on with the restored data.
        runBlocking { timer.startFocus(FocusLink(taskId = task)) }
        finishPhase()
        assertEquals(1, runBlocking { app.tasks.getTask(task) }!!.completedPomodoros)
        assertEquals(25, habitMinutes())
    }

    @Test
    fun `the day starts at the chosen hour everywhere`() {
        clock.dayStart = 4 * 60
        settings { it.copy(general = it.general.copy(dayStartMinutes = 4 * 60)) }
        // 2 am on the 15th still belongs to the 14th.
        val day = LocalDate.of(2026, 1, 14)
        clock.setWallClock(LocalDateTime.of(2026, 1, 15, 2, 0))
        runBlocking {
            assertEquals(1, app.tasks.observe(TaskScope.Smart(SmartList.TODAY)).first().size)
            timer.startFocus(FocusLink(taskId = task))
        }
        finishPhase()
        runBlocking { app.tasks.setCompleted(setOf(task), true) }
        assertEquals(25, habitMinutes(day))
        assertEquals(setOf(day), log().map { it.day }.toSet())
        assertEquals(1, report().pomodoros)
        assertEquals(1, report().tasks)
        assertEquals(1, widgetStats().todayPomodoros)

        // From 3:50 to 4:15 the user's day changes: the time is shared, the pomodoro stays with the day it began on.
        runBlocking { timer.stop() }
        clock.setWallClock(LocalDateTime.of(2026, 1, 15, 3, 50))
        runBlocking { timer.startFocus(FocusLink.None) }
        finishPhase()
        assertEquals(day.plusDays(1), clock.today())
        assertEquals(15 * 60_000L, report().focusedMillis)
        assertEquals(0, report().pomodoros)
        assertEquals(15 * 60_000L, widgetStats().todayMillis)
        assertEquals(0, widgetStats().todayPomodoros)
        assertEquals(50 * 60_000L, widgetStats().monthMillis)
    }

    @Test
    fun `a goal met by a session that crosses the end of the day is rewarded`() {
        runBlocking {
            app.goals.setGoal(GoalMetric.FOCUS_MINUTES, GoalPeriod.DAY, 0)
            app.goals.setGoal(GoalMetric.POMODOROS, GoalPeriod.DAY, 1)
            clock.setWallClock(LocalDateTime.of(2026, 1, 14, 23, 45))
            timer.startFocus(FocusLink(taskId = task))
        }
        finishPhase()
        assertTrue(points(RewardKind.GOAL) > 0)
    }

    @Test
    fun `the daily plan follows its switches`() {
        show { NotificationSettingsRoute(RecordingNavigator()) }
        assertNull(alarm(ReminderScheduler.ACTION_DAILY_PLAN))
        tap(SettingsTags.DAILY_PLAN)
        eventually("the plan alarm") { alarm(ReminderScheduler.ACTION_DAILY_PLAN) != null }
        fun eightTomorrow() = clock.startOfDay(clock.today().plusDays(1)) + 8 * 3_600_000L
        assertEquals(eightTomorrow(), alarm(ReminderScheduler.ACTION_DAILY_PLAN)!!.triggerAtMs)

        clock.setWallClock(LocalDateTime.of(2026, 1, 14, 8, 0))
        runBlocking { app.tasksModule.reminders.showDailyPlan() }
        val shown = shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(NotificationIds.DAILY_PLAN)
        assertEquals("1 task for today", shown.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
        assertEquals(eightTomorrow(), alarm(ReminderScheduler.ACTION_DAILY_PLAN)!!.triggerAtMs)

        tap(SettingsTags.DAILY_REVIEW)
        eventually("the review alarm") { alarm(ReminderScheduler.ACTION_DAILY_REVIEW) != null }
        tap(SettingsTags.DAILY_PLAN)
        eventually("no plan alarm") { alarm(ReminderScheduler.ACTION_DAILY_PLAN) == null }
    }

    @Test
    fun `hidden lists and features disappear`() {
        show { GeneralSettingsRoute(RecordingNavigator()) }
        listOf(SettingsTags.feature("CALENDAR"), SettingsTags.feature("HABITS"), SettingsTags.smartList("PLANNED")).forEach {
            compose.onNodeWithTag(it).performScrollTo()
            tap(it)
        }
        eventually("the settings") {
            val now = app.settings.settings.value
            now.general.hiddenFeatures == setOf(OptionalFeature.CALENDAR, OptionalFeature.HABITS) &&
                now.tasks.hiddenSmartLists == setOf(SmartList.PLANNED)
        }
        show { AppShell() }
        eventually("the lists") { shows(TasksTags.list(TaskScope.Smart(SmartList.TOMORROW))) }
        assertFalse(shows(TasksTags.list(TaskScope.Smart(SmartList.PLANNED))))
        assertFalse(shows(TopLevel.CALENDAR.testTag))
        compose.onNodeWithTag(TopLevel.REPORTS.testTag).assertIsDisplayed()
        tap(TopLevel.MORE.testTag)
        eventually("the forest") { shows(MoreTags.entry(ForestDest)) }
        assertFalse(shows(MoreTags.entry(HabitsDest)))
    }

    @Test
    fun `the add button of the widget leads to a saved task`() {
        val link = DeepLink.from(DeepLink.QuickAdd("project:1").intent(context))!!
        show { AppShell(deepLinks = flowOf(link)) }
        eventually("quick add") { shows(QuickAddTags.TITLE) }
        compose.onNodeWithTag(QuickAddTags.TITLE).performTextInput("Buy stamps")
        tap(QuickAddTags.SAVE)
        eventually("the task") { WidgetData(app).tasks("project:1").first().tasks.any { it.title == "Buy stamps" } }
    }

    @Test
    fun `switching the forest off stops the points and hides the plant`() {
        show { ForestRoute(RecordingNavigator()) }
        compose.onNodeWithTag(RewardTags.GARDEN).performScrollToNode(hasTestTag(RewardTags.ENABLED))
        tap(RewardTags.ENABLED)
        eventually("the setting") { !app.settings.settings.value.rewards.enabled }
        show { AppShell() }
        tap(TaskRowTags.play(task))
        eventually("focus") { state.isFocusing }
        compose.waitForIdle()
        assertFalse(shows(RewardTags.SESSION_PLANT))
        finishPhase()
        assertTrue(log().isEmpty())
    }

    @Test
    fun `picture of a focus with its plant`() {
        // Robolectric never tells the process that the app came to the front.
        settings { it.copy(strict = StrictSettings()) }
        runBlocking {
            timer.startFocus(FocusLink(taskId = task))
            clock.advanceMinutes(12)
        }
        screenshot(
            "timer_whole",
            listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark, ScreenVariant.PhoneLargeText, ScreenVariant.PhoneLandscape),
            prepare = { eventually("the task") { compose.onAllNodes(hasText("Write the report")).fetchSemanticsNodes().isNotEmpty() } },
        ) { TimerRoute(RecordingNavigator()) }
    }
}
