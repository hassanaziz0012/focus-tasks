package app.focustasks.feature.timer

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.AppContainer
import app.focustasks.core.AppDispatchers
import app.focustasks.core.ContainerOverrides
import app.focustasks.core.InMemoryJsonStore
import app.focustasks.core.InMemoryJsonStoreFactory
import app.focustasks.core.JsonStore
import app.focustasks.core.SystemEvent
import app.focustasks.core.appContainer
import app.focustasks.core.notifications.Channels
import app.focustasks.core.notifications.NotificationIds
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.SessionStatus
import app.focustasks.data.repo.NewTask
import app.focustasks.data.settings.TimerSettings
import app.focustasks.domain.timer.FakeFocusController
import app.focustasks.domain.timer.FocusController
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.FocusObserver
import app.focustasks.domain.timer.SessionDraft
import app.focustasks.domain.timer.StopReason
import app.focustasks.domain.timer.TimerConfig
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStatus
import app.focustasks.feature.timer.engine.FocusEngine
import app.focustasks.feature.timer.engine.TimerAction
import app.focustasks.feature.timer.engine.TimerActionReceiver
import app.focustasks.feature.timer.engine.TimerEffects
import app.focustasks.feature.timer.engine.TimerService
import app.focustasks.feature.timer.engine.TimerSnapshot
import app.focustasks.feature.timer.floating.FloatingTimer
import app.focustasks.testing.FakeTimeSource
import java.io.IOException
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowSettings

/** The engine with its real storage, alarms, notifications and records. A new "process" is a new container on the same storage. */
@RunWith(AndroidJUnit4::class)
class TimerEngineTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val clock = FakeTimeSource()
    private val stores = InMemoryJsonStoreFactory()
    private val database = AppDatabase.createInMemory(context)
    private var container = newContainer()
    private val module get() = container.timerModule
    private val timer: FocusController get() = container.focusController
    private val state get() = timer.state.value
    private val notifications = context.getSystemService(NotificationManager::class.java)

    /** The timer's own; other features, such as the widgets, have alarms too. */
    private val alarms
        get() = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
            .filter { shadowOf(it.operation).savedIntent.component?.className == TimerActionReceiver::class.java.name }

    private fun newContainer() = UnconfinedTestDispatcher().let {
        AppContainer(context, ContainerOverrides(time = clock, dispatchers = AppDispatchers(it, it, it), database = { database }, stores = stores))
    }

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions("android.permission.POST_NOTIFICATIONS")
        Channels.createAll(context)
        ShadowAlarmManager.reset()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        runBlocking { container.onAppStart() }
    }

    @After
    fun tearDown() {
        container.appScope.cancel()
        database.close()
    }

    /** The process dies without any warning and starts again. */
    private fun killAndRestart(start: Boolean = true) {
        container.appScope.cancel()
        container = newContainer()
        if (start) runBlocking { container.onAppStart() }
    }

    private fun settings(change: (TimerSettings) -> TimerSettings) =
        runBlocking { container.settings.update { it.copy(timer = change(it.timer)) } }

    private fun run(block: suspend () -> Unit) = runBlocking {
        block()
        module.awaitDelivered()
    }

    private fun sessions(): List<FocusSessionEntity> = runBlocking { container.sessions.getAll() }
    private fun focusSessions() = sessions().filter { it.kind == TimerPhase.FOCUS }
    private fun remaining() = state.remainingMillis(clock.stamp())
    private fun minutes(count: Int) = count * 60_000L

    private fun alarm(action: TimerAction): ShadowAlarmManager.ScheduledAlarm? =
        alarms.firstOrNull { shadowOf(it.operation).savedIntent.action == action.name }

    /** Time passes until the end alarm, which then goes off. */
    private fun ringEnd() = run {
        clock.advance(Duration.ofMillis(alarm(TimerAction.PHASE_END)!!.triggerAtMs - clock.nowMillis()))
        module.perform(TimerAction.PHASE_END)
    }

    /** The task's title comes from Room on another thread, and the notification with it. */
    private fun eventually(expected: Any?, actual: () -> Any?) {
        repeat(200) { if (actual() != expected) Thread.sleep(10) }
        assertEquals(expected, actual())
    }

    private fun notification(id: Int) = shadowOf(notifications).getNotification(id)
    private fun titleOf(id: Int) = notification(id)?.extras?.getCharSequence(NotificationCompat.EXTRA_TITLE)?.toString()
    private fun actionsOf(id: Int) = notification(id).actions.orEmpty().map { it.title.toString() }

    // Alarms

    @Test
    fun `the end is an alarm clock that Doze cannot delay`() {
        run { timer.start() }
        val alarm = alarm(TimerAction.PHASE_END)!!
        assertNotNull("set with setAlarmClock", alarm.alarmClockInfo)
        assertEquals(clock.nowMillis() + minutes(25), alarm.triggerAtMs)
        run { timer.extend(minutes(5)) }
        assertEquals(clock.nowMillis() + minutes(30), alarm(TimerAction.PHASE_END)!!.triggerAtMs)
        assertEquals(1, alarms.size)
        run { timer.pause() }
        assertTrue(alarms.isEmpty())
        run { timer.resume() }
        assertEquals(1, alarms.size)
        run { timer.stop() }
        assertTrue(alarms.isEmpty())
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.S])
    fun `without the exact alarm permission an inexact alarm is used until it is given`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        run { timer.start() }
        val inexact = alarm(TimerAction.PHASE_END)!!
        assertNull(inexact.alarmClockInfo)
        assertTrue(inexact.isAllowWhileIdle)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        run { container.onSystemEvent(SystemEvent.EXACT_ALARM_ALLOWED) }
        assertNotNull(alarm(TimerAction.PHASE_END)!!.alarmClockInfo)
    }

    @Test
    fun `a changed wall clock moves the alarm`() {
        run { timer.start() }
        clock.advanceMinutes(5)
        clock.setWallClock(LocalDateTime.of(2027, 3, 1, 12, 0))
        run { container.onSystemEvent(SystemEvent.TIME_CHANGED) }
        assertEquals(clock.nowMillis() + minutes(20), alarm(TimerAction.PHASE_END)!!.triggerAtMs)
    }

    @Test
    fun `an alarm that comes too early is set again`() {
        run { timer.start() }
        ShadowAlarmManager.reset()
        clock.advanceMinutes(10)
        run { module.perform(TimerAction.PHASE_END) }
        assertTrue(state.isFocusing)
        assertEquals(clock.nowMillis() + minutes(15), alarm(TimerAction.PHASE_END)!!.triggerAtMs)
    }

    // A full cycle

    @Test
    fun `phases follow each other and are recorded`() {
        settings { it.copy(autoStartPomodoros = true, longBreakEvery = 2) }
        run { timer.start() }
        repeat(4) { ringEnd() }
        assertEquals(
            listOf(TimerPhase.FOCUS, TimerPhase.SHORT_BREAK, TimerPhase.FOCUS, TimerPhase.LONG_BREAK),
            sessions().map { it.kind },
        )
        assertTrue(state.isFocusing)
        assertEquals(0, state.completedInCycle)
    }

    @Test
    fun `the task's own length is used and its pomodoros are counted`() {
        val task = runBlocking { container.tasks.create(NewTask("Read", pomodoroMinutes = 40)) }
        run { timer.startFocus(FocusLink(taskId = task)) }
        assertEquals(minutes(40), state.targetMillis)
        ringEnd()
        val details = runBlocking { container.tasks.getTask(task)!! }
        assertEquals(1, details.completedPomodoros)
        assertEquals(minutes(40), details.focusedMillis)
        assertEquals("Read", focusSessions().single().taskTitle)
    }

    @Test
    fun `a subtask's time counts for its task`() {
        val subtask = runBlocking {
            val task = container.tasks.create(NewTask("Report", subtasks = listOf("Draft")))
            container.tasks.getTask(task)!!.subtasks.single()
        }
        run {
            timer.startFocus(FocusLink(taskId = subtask.taskId, subtaskId = subtask.id))
            clock.advanceMinutes(6)
            timer.stop(keepTime = true)
        }
        val session = focusSessions().single()
        assertEquals("Draft", session.subtaskTitle)
        assertEquals(SessionStatus.PARTIAL, session.status)
        assertEquals(minutes(6), runBlocking { container.tasks.getTask(subtask.taskId)!! }.focusedMillis)
    }

    @Test
    fun `a task completed during focus is unlinked after it`() {
        val task = runBlocking { container.tasks.create(NewTask("Read")) }
        run {
            timer.startFocus(FocusLink(taskId = task))
            container.tasks.setCompleted(setOf(task), true)
        }
        assertEquals(task, state.link.taskId)
        ringEnd()
        assertEquals(task, focusSessions().single().taskId)
        assertEquals(FocusLink.None, state.link)
    }

    @Test
    fun `a task deleted while the timer rests is unlinked at once`() {
        val task = runBlocking { container.tasks.create(NewTask("Read")) }
        run {
            timer.linkTask(FocusLink(taskId = task))
            container.tasks.delete(setOf(task))
        }
        assertEquals(FocusLink.None, state.link)
    }

    // Process death

    @Test
    fun `the timer goes on after process death`() {
        run { timer.start() }
        clock.advanceMinutes(8)
        killAndRestart()
        assertTrue(state.isFocusing)
        assertEquals(minutes(17), remaining())
        assertNotNull(alarm(TimerAction.PHASE_END))
        eventually("Focus") { titleOf(NotificationIds.TIMER) }
    }

    @Test
    fun `phases that ended while the process was dead are recorded once`() {
        settings { it.copy(autoStartPomodoros = true) }
        val start = clock.nowMillis()
        run { timer.start() }
        clock.advanceMinutes(70)
        killAndRestart()
        repeat(3) { killAndRestart() }
        run { module.perform(TimerAction.PHASE_END) }
        assertEquals(listOf(25, 30, 55, 60).map { start + minutes(it) }, sessions().map { it.endAt })
        assertEquals(minutes(15), remaining())
    }

    @Test
    fun `a command in a fresh process counts from the saved state`() {
        run { timer.start() }
        clock.advanceMinutes(8)
        killAndRestart(start = false)
        assertTrue(state.isFocusing)
        run { timer.pause() }
        assertTrue(state.isPaused)
        assertEquals(minutes(17), remaining())
        run { container.onAppStart() }
        assertTrue(state.isPaused)
        assertTrue(sessions().isEmpty())
    }

    @Test
    fun `a running phase survives a reboot`() {
        run { timer.start() }
        clock.advanceMinutes(5)
        ShadowAlarmManager.reset()
        clock.reboot(off = Duration.ofMinutes(4))
        killAndRestart()
        run { container.onSystemEvent(SystemEvent.BOOT) }
        assertEquals(minutes(16), remaining())
        assertEquals(clock.nowMillis() + minutes(16), alarm(TimerAction.PHASE_END)!!.triggerAtMs)
    }

    @Test
    fun `a phase that ended while the phone was off is recorded once and rings no more`() {
        settings { it.copy(autoStartBreaks = false) }
        run { timer.start() }
        clock.reboot(off = Duration.ofMinutes(90))
        killAndRestart()
        run { container.onSystemEvent(SystemEvent.BOOT) }
        assertEquals(1, sessions().size)
        assertEquals(minutes(25), sessions().single().focusedMillis)
        assertEquals(TimerStatus.AWAITING_NEXT, state.status)
        assertNull(notification(NotificationIds.TIMER_DONE))
    }

    @Test
    fun `an update of the app keeps a paused timer`() {
        run {
            timer.start()
            clock.advanceMinutes(3)
            timer.pause()
        }
        clock.advanceMinutes(30)
        killAndRestart()
        run { container.onSystemEvent(SystemEvent.APP_UPDATED) }
        assertTrue(state.isPaused)
        assertEquals(minutes(22), remaining())
        eventually("Focus, paused") { titleOf(NotificationIds.TIMER) }
    }

    @Test
    fun `restoring a backup finds the timer stopped and unlinked`() {
        val task = runBlocking { container.tasks.create(NewTask("Read")) }
        run { timer.startFocus(FocusLink(taskId = task)) }
        clock.advanceMinutes(5)
        runBlocking { container.onSystemEvent(SystemEvent.BEFORE_RESTORE) }
        assertEquals(TimerStatus.IDLE, state.status)
        assertEquals(FocusLink.None, state.link)
        assertTrue(alarms.isEmpty())
        assertEquals("already written", 1, sessions().size)
    }

    // Notifications

    @Test
    fun `the notification counts down and has the buttons`() {
        val task = runBlocking { container.tasks.create(NewTask("Read")) }
        run { timer.startFocus(FocusLink(taskId = task)) }
        eventually("Read") { notification(NotificationIds.TIMER)?.extras?.getCharSequence(NotificationCompat.EXTRA_TEXT)?.toString() }
        val shown = notification(NotificationIds.TIMER)
        eventually("Focus") { titleOf(NotificationIds.TIMER) }
        assertEquals(clock.nowMillis() + minutes(25), shown.`when`)
        assertTrue(shown.extras.getBoolean(NotificationCompat.EXTRA_CHRONOMETER_COUNT_DOWN))
        eventually(listOf("Pause", "+5 min", "Stop")) { actionsOf(NotificationIds.TIMER) }
        run { timer.pause() }
        eventually(listOf("Resume", "Stop")) { actionsOf(NotificationIds.TIMER) }
    }

    @Test
    fun `the buttons work`() {
        run { module.perform(TimerAction.START_NEXT) }
        run { module.perform(TimerAction.PAUSE) }
        assertTrue(state.isPaused)
        run { module.perform(TimerAction.RESUME) }
        run { module.perform(TimerAction.EXTEND) }
        assertEquals(minutes(30), state.targetMillis)
        ringEnd()
        eventually(listOf("Pause", "Skip break", "+5 min")) { actionsOf(NotificationIds.TIMER) }
        run { module.perform(TimerAction.SKIP) }
        assertTrue(state.isFocus)
        run { module.perform(TimerAction.START_NEXT) }
        clock.advanceMinutes(4)
        run { module.perform(TimerAction.STOP) }
        assertEquals("stopping from a notification keeps the time", SessionStatus.PARTIAL, focusSessions().last().status)
        eventually(null) { notification(NotificationIds.TIMER) }
    }

    @Test
    fun `the end of a phase is announced with what comes next`() {
        settings { it.copy(autoStartBreaks = false) }
        run { timer.start() }
        ringEnd()
        eventually("Focus finished") { titleOf(NotificationIds.TIMER_DONE) }
        eventually(listOf("Start break", "Skip break")) { actionsOf(NotificationIds.TIMER_DONE) }
        assertEquals(Channels.TIMER_DONE, notification(NotificationIds.TIMER_DONE).channelId)
        run { module.perform(TimerAction.START_NEXT) }
        assertNull("starting clears it", notification(NotificationIds.TIMER_DONE))
        ringEnd()
        eventually("Break is over") { titleOf(NotificationIds.TIMER_DONE) }
    }

    @Test
    fun `stopping announces nothing`() {
        run {
            timer.start()
            clock.advanceMinutes(5)
            timer.stop(keepTime = true)
        }
        assertNull(notification(NotificationIds.TIMER_DONE))
    }

    @Test
    fun `the warning comes before the end, and only if wanted`() {
        run { timer.start() }
        assertNull(alarm(TimerAction.WARNING))
        // Switching it on works for the running pomodoro.
        settings { it.copy(endWarning = true, endWarningMinutes = 2) }
        assertEquals(clock.nowMillis() + minutes(23), alarm(TimerAction.WARNING)!!.triggerAtMs)
        clock.advanceMinutes(23)
        run { module.perform(TimerAction.WARNING) }
        eventually("Focus is almost over") { titleOf(NotificationIds.TIMER_WARNING) }
        ringEnd()
        assertNull(notification(NotificationIds.TIMER_WARNING))
        assertNull("no warning for breaks", alarm(TimerAction.WARNING))
    }

    @Test
    fun `without the notification permission the timer still works`() {
        shadowOf(context).denyPermissions("android.permission.POST_NOTIFICATIONS")
        run { timer.start() }
        ringEnd()
        assertNull(notification(NotificationIds.TIMER_DONE))
        assertEquals(1, focusSessions().size)
    }

    // The service

    @Test
    fun `starting starts the foreground service`() {
        run { timer.start() }
        val intent = shadowOf(context).nextStartedService
        assertEquals(TimerService::class.java.name, intent.component!!.className)
    }

    @Test
    fun `the service shows the countdown while a phase is active and then leaves`() {
        val controller = context.appContainer.focusController as FakeFocusController
        runBlocking { controller.start() }
        val service = Robolectric.buildService(TimerService::class.java, Intent()).create().startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idle()
        val shown = shadowOf(service.get()).lastForegroundNotification
        assertEquals("Focus", shown.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
        assertTrue(TimerService.isRunning)
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        runBlocking { controller.stop() }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertFalse(TimerService.isRunning)
        service.destroy()
    }

    @Test
    fun `a service started for nothing still shows a notification and stops`() {
        val service = Robolectric.buildService(TimerService::class.java, Intent()).create().startCommand(0, 1)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        service.destroy()
    }

    @Test
    fun `a refused foreground service does not stop the timer`() {
        val refusing = object : android.content.ContextWrapper(context) {
            override fun startForegroundService(service: Intent) =
                throw android.app.ForegroundServiceStartNotAllowedException("in the background")
        }
        assertFalse(TimerService.start(refusing))
    }

    private fun overlays() = WindowInspector.getGlobalWindowViews().filter {
        (it.layoutParams as? WindowManager.LayoutParams)?.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    }

    @Test
    fun `the floating timer is there while the app is not`() {
        ShadowSettings.setCanDrawOverlays(true)
        // Without onAppStart, because the process lifecycle does not run under Robolectric.
        killAndRestart(start = false)
        val onScreen = MutableStateFlow(false)
        FloatingTimer(container, onScreen).follow()
        settings { it.copy(floatingTimer = true, floatingTimerOpacity = 0.4f) }
        assertTrue(overlays().isEmpty())
        run { timer.start() }
        assertEquals(0.4f, overlays().single().alpha)
        settings { it.copy(floatingTimerOpacity = 0.7f) }
        assertEquals(0.7f, overlays().single().alpha)
        onScreen.value = true
        assertTrue("hidden inside the app", overlays().isEmpty())
        onScreen.value = false
        assertEquals("back after leaving", 1, overlays().size)
        run { timer.stop() }
        assertTrue(overlays().isEmpty())
    }

    @Test
    fun `no floating timer without the permission`() {
        ShadowSettings.setCanDrawOverlays(false)
        settings { it.copy(floatingTimer = true) }
        run { timer.start() }
        assertTrue(overlays().isEmpty())
    }

    // Observers and the outbox

    private class RecordingObserver : FocusObserver {
        val events = mutableListOf<FocusEvent>()
        val states = mutableListOf<TimerState>()
        override suspend fun onEvent(event: FocusEvent) {
            events += event
        }

        override suspend fun onStateChanged(state: TimerState) {
            states += state
        }
    }

    private class NoEffects(private val fail: Boolean = false) : TimerEffects {
        val recorded = mutableListOf<SessionDraft>()
        val log = mutableListOf<String>()
        override fun apply(state: TimerState, startedByUser: Boolean) {
            log += "apply ${state.status}"
        }

        override suspend fun configFor(link: FocusLink) = TimerConfig()
        override suspend fun record(session: SessionDraft): Long {
            if (fail) error("disk full")
            recorded += session
            return 77
        }

        override fun phaseEnded(event: FocusEvent.Completed, state: TimerState) = Unit
    }

    private fun engine(effects: TimerEffects, vararg observers: FocusObserver) = FocusEngine(
        stores.create("engine_test", TimerSnapshot.serializer(), TimerSnapshot()),
        clock, effects, { observers.toList() }, container.dispatchers.default, container.appScope,
    )

    @Test
    fun `the state is on disk before anything happens`() {
        val store = stores.create("engine_test", TimerSnapshot.serializer(), TimerSnapshot())
        val seen = mutableListOf<TimerStatus>()
        val effects = object : TimerEffects by NoEffects() {
            override fun apply(state: TimerState, startedByUser: Boolean) {
                seen += runBlocking { store.get().state.status }
            }
        }
        runBlocking {
            val engine = engine(effects)
            engine.start()
            engine.pause()
        }
        assertEquals(listOf(TimerStatus.RUNNING, TimerStatus.PAUSED), seen)
    }

    @Test
    fun `observers get states and events in order, and the session id`() {
        val observer = RecordingObserver()
        runBlocking {
            val engine = engine(NoEffects(), observer)
            engine.start()
            clock.advanceMinutes(5)
            engine.stop(reason = StopReason.PHONE_LIFTED)
            engine.awaitDelivered()
        }
        assertEquals(listOf(TimerStatus.RUNNING, TimerStatus.IDLE), observer.states.map { it.status })
        val abandoned = observer.events.last() as FocusEvent.Abandoned
        assertEquals(StopReason.PHONE_LIFTED, abandoned.reason)
        assertEquals(77L, abandoned.sessionId)
    }

    @Test
    fun `an observer may fail or command the timer`() {
        val observer = RecordingObserver()
        lateinit var engine: FocusEngine
        val failing = object : FocusObserver {
            override suspend fun onEvent(event: FocusEvent) = error("broken")
        }
        val commanding = object : FocusObserver {
            override suspend fun onEvent(event: FocusEvent) {
                if (event is FocusEvent.Started) engine.pause()
            }
        }
        runBlocking {
            engine = engine(NoEffects(), failing, commanding, observer)
            engine.start()
            engine.awaitDelivered()
        }
        assertTrue(engine.state.value.isPaused)
        assertTrue(observer.events.any { it is FocusEvent.Started })
    }

    @Test
    fun `a record that could not be written is written by the next process`() {
        val observer = RecordingObserver()
        runBlocking {
            val first = engine(NoEffects(fail = true), observer)
            first.start()
            clock.advanceMinutes(12)
            first.stop(keepTime = true)
            first.awaitDelivered()
            assertTrue(observer.events.none { it is FocusEvent.Completed })

            val effects = NoEffects()
            val second = engine(effects, observer)
            second.restore()
            second.awaitDelivered()
            assertEquals(minutes(12), effects.recorded.single().focusedMillis)
            assertTrue((observer.events.last() as FocusEvent.Completed).late)

            val third = NoEffects()
            engine(third, observer).run {
                restore()
                awaitDelivered()
            }
            assertTrue("written once", third.recorded.isEmpty())
        }
    }

    @Test
    fun `observers hear the state at every start`() {
        run { timer.start() }
        val observer = RecordingObserver()
        runBlocking {
            engine(NoEffects(), observer).run {
                restore()
                awaitDelivered()
            }
        }
        assertEquals(TimerStatus.IDLE, observer.states.single().status)
    }

    @Test
    fun `a full disk does not stop the timer`() {
        val memory = InMemoryJsonStore(TimerSnapshot())
        var full = false
        val store = object : JsonStore<TimerSnapshot> by memory {
            override suspend fun update(transform: (TimerSnapshot) -> TimerSnapshot): TimerSnapshot =
                if (full) throw IOException("No space left") else memory.update(transform)
        }
        val effects = NoEffects()
        val engine = FocusEngine(store, clock, effects, { emptyList() }, container.dispatchers.default, container.appScope)
        runBlocking {
            engine.start()
            full = true
            clock.advanceMinutes(25)
            engine.catchUp()
            engine.awaitDelivered()
            assertEquals(TimerPhase.SHORT_BREAK, engine.state.value.phase)
            assertEquals(2, effects.log.size)
            assertEquals(1, effects.recorded.size)
            full = false
            engine.pause()
            assertEquals(engine.state.value, memory.get().state)
        }
    }
}
