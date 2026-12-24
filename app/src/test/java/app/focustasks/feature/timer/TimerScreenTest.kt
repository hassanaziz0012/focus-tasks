package app.focustasks.feature.timer

import android.app.Activity
import android.app.Application
import android.graphics.Canvas
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.focustasks.core.nav.AmbientSoundDest
import app.focustasks.core.nav.FullScreenTimerDest
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.nav.TimerSettingsDest
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.data.db.SessionStatus
import app.focustasks.data.settings.ClockStyle
import app.focustasks.data.settings.StrictSettings
import app.focustasks.data.settings.TimerSettings
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStatus
import app.focustasks.feature.strict.StrictModeChip
import app.focustasks.feature.strict.StrictStatus
import app.focustasks.feature.strict.StrictTags
import app.focustasks.feature.timer.engine.TimerAction
import app.focustasks.feature.timer.floating.FloatingTimerContent
import app.focustasks.testing.FakeTimeSource
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import app.focustasks.testing.TestContainer
import app.focustasks.testing.seedTestData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

/** The screens on the real engine. */
class TimerScreenTest : ScreenTest() {
    private val navigator = RecordingNavigator()
    private val clock get() = testContainer.clock
    private val timer get() = container.focusController
    private val state get() = timer.state.value
    private val app = ApplicationProvider.getApplicationContext<Application>()

    override fun createContainer() = TestContainer(clock = FakeTimeSource(), fakeTimer = false)

    @Before
    fun allow() {
        shadowOf(app).grantPermissions("android.permission.POST_NOTIFICATIONS")
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    private fun settings(change: (TimerSettings) -> TimerSettings) =
        runBlocking { container.settings.update { it.copy(timer = change(it.timer)) } }

    /** Room answers on its own threads, so the screen can be a moment behind. */
    private fun waitFor(matcher: SemanticsMatcher) = compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun tap(tag: String) {
        waitFor(hasTestTag(tag))
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    private fun see(text: String) {
        waitFor(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun pass(minutes: Long) {
        clock.advanceMinutes(minutes)
        compose.mainClock.advanceTimeBy(1_100)
        compose.waitForIdle()
    }

    private fun clockShows(text: String) = waitFor(hasTestTag(TimerTags.CLOCK) and hasText(text))
    private fun phaseIs(text: String) = waitFor(hasTestTag(TimerTags.PHASE) and hasText(text))

    // The timer screen

    @Test
    fun `a pomodoro from start to finish`() {
        show { TimerRoute(navigator) }
        clockShows("25:00")
        tap(TimerTags.START)
        assertTrue(state.isFocusing)
        pass(10)
        clockShows("15:00")
        tap(TimerTags.PAUSE)
        phaseIs("Paused")
        pass(30)
        clockShows("15:00")
        tap(TimerTags.RESUME)
        tap(TimerTags.EXTEND)
        clockShows("20:00")
        pass(20)
        runBlocking { container.timerModule.perform(TimerAction.PHASE_END) }
        phaseIs("Short break")
        clockShows("05:00")
        see("Today: 30 min · 1 done")
        tap(TimerTags.SKIP)
        phaseIs("Ready for the next one?")
        compose.onNodeWithContentDescription("1 of 4 pomodoros until the long break").assertExists()
    }

    @Test
    fun `stopping asks what to do with the time`() {
        show { TimerRoute(navigator) }
        tap(TimerTags.START)
        pass(12)
        tap(TimerTags.STOP)
        see("You focused for 12 min. Keep that time in your records?")
        tap(TimerTags.STOP_CANCEL)
        assertTrue(state.isFocusing)
        tap(TimerTags.STOP)
        tap(TimerTags.STOP_KEEP)
        assertEquals(TimerStatus.IDLE, state.status)
        tap(TimerTags.START)
        pass(3)
        tap(TimerTags.STOP)
        tap(TimerTags.STOP_DISCARD)
        val records = runBlocking { container.sessions.getAll() }
        assertEquals(listOf(SessionStatus.PARTIAL, SessionStatus.ABANDONED), records.map { it.status })
    }

    @Test
    fun `without confirmation stopping keeps the time`() {
        settings { it.copy(confirmStop = false) }
        show { TimerRoute(navigator) }
        tap(TimerTags.START)
        pass(12)
        tap(TimerTags.STOP)
        assertEquals(SessionStatus.PARTIAL, runBlocking { container.sessions.getAll() }.single().status)
    }

    @Test
    fun `the stopwatch counts up`() {
        show { TimerRoute(navigator) }
        compose.onNodeWithText("Stopwatch").performClick()
        clockShows("00:00")
        tap(TimerTags.START)
        pass(61)
        clockShows("1:01:00")
        compose.onNodeWithTag(TimerTags.EXTEND).assertDoesNotExist()
        tap(TimerTags.STOP)
        tap(TimerTags.STOP_KEEP)
        assertEquals(TimerMode.COUNT_UP, runBlocking { container.sessions.getAll() }.single().mode)
    }

    @Test
    fun `the length can be set on the clock`() {
        show { TimerRoute(navigator) }
        tap(TimerTags.setting("clock_length"))
        compose.onNodeWithText("50 min").performClick()
        tap(CommonTags.CONFIRM)
        clockShows("50:00")
        assertEquals(50, container.settings.settings.value.timer.pomodoroMinutes)
    }

    @Test
    fun `a task is linked, switched, completed and unlinked`() {
        val data = runBlocking { container.seedTestData() }
        show { TimerRoute(navigator) }
        tap(TimerTags.TASK)
        tap(TimerTags.pickTask(data.laundryTask))
        assertEquals(FocusLink(taskId = data.laundryTask), state.link)
        tap(TimerTags.START)
        tap(TimerTags.TASK)
        val draft = runBlocking { container.tasks.getTask(data.reportTask)!!.subtasks.first { it.title == "Draft" } }
        compose.onNodeWithTag(TimerTags.PICKER_SEARCH).performTextInput("quarterly")
        compose.onAllNodesWithText("Do the laundry").assertCountEquals(1)
        tap(TimerTags.pickSubtask(draft.id))
        assertEquals(FocusLink(taskId = data.reportTask, subtaskId = draft.id), state.link)
        see("Draft")
        tap(TimerTags.TASK_DONE)
        assertTrue(runBlocking { container.tasks.getSubtask(draft.id)!! }.isCompleted)
        assertFalse(runBlocking { container.tasks.getTask(data.reportTask)!! }.task.isCompleted)
        tap(TimerTags.TASK)
        tap(TimerTags.PICKER_NONE)
        assertEquals(FocusLink.None, state.link)
        see("Choose a task")
    }

    @Test
    fun `a new task can be added from the picker`() {
        show { TimerRoute(navigator) }
        tap(TimerTags.TASK)
        compose.onNodeWithTag(TimerTags.PICKER_SEARCH).performTextInput("Call the bank")
        tap(TimerTags.PICKER_CREATE)
        see("Call the bank")
        tap(TimerTags.TASK_DONE)
        assertTrue(runBlocking { container.tasks.observeCompletedCount(0, Long.MAX_VALUE).first() } == 1)
    }

    @Test
    fun `the top buttons lead on`() {
        show { TimerRoute(navigator) }
        listOf(TimerTags.SOUND, TimerTags.FULL_SCREEN, TimerTags.SETTINGS).forEach { tap(it) }
        assertEquals(listOf(AmbientSoundDest, FullScreenTimerDest, TimerSettingsDest), navigator.visited)
        compose.onNodeWithTag(StrictTags.CHIP).assertIsDisplayed()
    }

    @Test
    fun `focus can open full screen by itself`() {
        settings { it.copy(fullScreenOnStart = true) }
        show { TimerRoute(navigator) }
        tap(TimerTags.START)
        assertEquals(listOf(FullScreenTimerDest), navigator.visited)
    }

    @Test
    fun `notifications are explained once, and the timer starts without them`() {
        shadowOf(app).denyPermissions("android.permission.POST_NOTIFICATIONS")
        show { TimerRoute(navigator) }
        tap(TimerTags.START)
        assertTrue(state.isFocusing)
        see("Notifications")
        tap(CommonTags.DISMISS)
        runBlocking { timer.stop() }
        tap(TimerTags.START)
        assertTrue(state.isFocusing)
        compose.waitForIdle()
        compose.onNodeWithTag(CommonTags.DISMISS).assertDoesNotExist()
    }

    @Test
    @org.robolectric.annotation.Config(sdk = [31])
    fun `late alarms are explained`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        show { TimerRoute(navigator) }
        tap(TimerTags.ALARM_WARNING)
        see("Alarms and reminders")
        tap(CommonTags.CONFIRM)
        assertEquals("android.settings.REQUEST_SCHEDULE_EXACT_ALARM", shadowOf(app).nextStartedActivity.action)
    }

    // Full screen, mini bar, windows

    /** What picture-in-picture goes through on some phones. */
    @Test
    fun `no clock needs room`() {
        ClockStyle.entries.forEach { style ->
            listOf(0, 1, 30).forEach { size ->
                show { TimerClock(style, running().reading(clock.stamp()), TimerPhase.FOCUS, Modifier.size(size.dp)) }
                val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
                compose.runOnUiThread { view.draw(Canvas(createBitmap(view.width, view.height))) }
            }
        }
    }

    @Test
    fun `the full screen clock hides its buttons`() {
        show { FullScreenTimerRoute(navigator) }
        tap(TimerTags.START)
        pass(5)
        clockShows("20:00")
        tap(TimerTags.CLOCK)
        compose.onNodeWithTag(TimerTags.PAUSE).assertDoesNotExist()
        tap(TimerTags.CLOCK)
        tap(TimerTags.PAUSE)
        assertTrue(state.isPaused)
        tap(TimerTags.EXIT_FULL_SCREEN)
        assertEquals(1, navigator.backCount)
    }

    @Test
    fun `the mini bar follows the timer`() {
        settings { it.copy(autoStartBreaks = false) }
        show { MiniTimerBar(navigator) }
        compose.onNodeWithTag(TimerTags.MINI).assertDoesNotExist()
        runBlocking { timer.start() }
        compose.onNodeWithTag(TimerTags.MINI).assertIsDisplayed()
        tap(TimerTags.MINI_TOGGLE)
        assertTrue(state.isPaused)
        tap(TimerTags.MINI_TOGGLE)
        assertTrue(state.isRunning)
        tap(TimerTags.MINI)
        assertEquals(listOf(TimerDest), navigator.visited)
        clock.advanceMinutes(25)
        runBlocking { container.timerModule.perform(TimerAction.PHASE_END) }
        see("Time for a short break")
        tap(TimerTags.MINI_DISMISS)
        compose.onNodeWithTag(TimerTags.MINI).assertDoesNotExist()
    }

    @Test
    fun `the screen stays on during a session if wanted`() {
        settings { it.copy(keepScreenOn = true) }
        lateinit var view: android.view.View
        show {
            TimerWindowHost { view = androidx.compose.ui.platform.LocalView.current }
        }
        assertFalse(view.keepScreenOn)
        runBlocking { timer.start() }
        compose.waitForIdle()
        assertTrue(view.keepScreenOn)
        runBlocking { timer.stop() }
        compose.waitForIdle()
        assertFalse(view.keepScreenOn)
    }

    /** From Android 12 the system enters by itself, which only a device can show: see `TimerE2eTest`. */
    @Test
    @org.robolectric.annotation.Config(sdk = [30])
    fun `leaving the app makes it a small window, but only during a session`() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        settings { it.copy(pictureInPicture = true) }
        lateinit var activity: Activity
        show { TimerWindowHost { activity = LocalActivity.current!! } }
        InstrumentationRegistry.getInstrumentation().callActivityOnUserLeaving(activity)
        assertFalse(activity.isInPictureInPictureMode)
        runBlocking { timer.start() }
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().callActivityOnUserLeaving(activity)
        assertTrue(activity.isInPictureInPictureMode)
    }

    @Test
    fun `picture-in-picture has the right buttons`() {
        fun titles(state: TimerState) = pictureInPictureParams(app, state, autoEnter = true).also { assertTrue(it.isAutoEnterEnabled) }
            .actions.map { it.title.toString() }
        assertEquals(listOf("Pause"), titles(TimerState(status = TimerStatus.RUNNING)))
        assertEquals(listOf("Resume", "Skip break"), titles(TimerState(status = TimerStatus.PAUSED, phase = TimerPhase.LONG_BREAK)))
    }

    // Settings

    @Test
    fun `settings are saved`() {
        show { TimerSettingsRoute(navigator) }
        fun toggle(name: String) = compose.onNodeWithTag(TimerTags.setting(name)).performScrollTo().performClick()
        toggle("FOCUS")
        compose.onNodeWithText("45 min").performClick()
        tap(CommonTags.CONFIRM)
        listOf("auto_breaks", "auto_focus", "confirm", "keep_screen", "auto_full_screen", "warning").forEach { toggle(it) }
        compose.onNodeWithText("Small window").performScrollTo().performClick()
        // Options scroll sideways, and performScrollTo only moves the nearest scroller.
        compose.onNodeWithText("Background").performScrollTo()
        toggle("clock_FLIP")
        compose.onNodeWithTag(TimerTags.SETTINGS_LIST).performTouchInput { repeat(4) { swipeUp() } }
        toggle("background_dusk")
        assertEquals(
            TimerSettings(
                pomodoroMinutes = 45, autoStartBreaks = false, autoStartPomodoros = true, confirmStop = false, keepScreenOn = true,
                fullScreenOnStart = true, endWarning = true, pictureInPicture = true, clockStyle = ClockStyle.FLIP, background = "dusk",
            ),
            container.settings.settings.value.timer,
        )
        toggle("breaks")
        compose.onNodeWithTag(TimerTags.setting("auto_breaks")).assertDoesNotExist()
    }

    @Test
    fun `the floating timer asks for its permission first`() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        show { TimerSettingsRoute(navigator) }
        compose.onNodeWithText("Floating").performScrollTo().performClick()
        see("Display over other apps")
        assertFalse(container.settings.settings.value.timer.floatingTimer)
        tap(CommonTags.DISMISS)
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        compose.onNodeWithText("Floating").performScrollTo().performClick()
        assertTrue(container.settings.settings.value.timer.floatingTimer)
        compose.onNodeWithTag(TimerTags.setting("opacity")).performScrollTo().assertIsDisplayed()
    }

    // Pictures

    private fun running(phase: TimerPhase = TimerPhase.FOCUS, passed: Long = 9, total: Int = 25) = TimerState(
        runId = "x",
        phase = phase,
        status = TimerStatus.RUNNING,
        targetMillis = total * 60_000L,
        accumulatedMillis = passed * 60_000 + 17_000,
        segmentStartWall = clock.nowMillis(),
        segmentStartElapsed = clock.elapsedRealtime(),
        segmentBootCount = clock.bootCount(),
        completedInCycle = 2,
    )

    private val task get() = LinkedTask(1, "Write the quarterly report", null, "Client work", ProjectColor.COBALT.argb, false, 2, 4)

    @Composable
    private fun Screen(timer: TimerState, settings: TimerSettings = TimerSettings(), task: LinkedTask? = this.task) =
        TimerBackdrop(settings.background, Modifier.fillMaxSize()) {
            TimerScreen(
                TimerUiState(timer, settings, 25 * 60_000, task, 95 * 60_000, 3),
                clock.stamp(),
                TimerActions(),
                strictChip = { StrictModeChip(StrictSettings(enabled = true, preventLeaving = true), StrictStatus(), {}) },
            )
        }

    @Test
    fun `screenshot running`() = screenshot("timer_running") { Screen(running()) }

    @Test
    fun `screenshot idle`() = screenshot("timer_idle", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark, ScreenVariant.PhoneLargeText)) {
        Screen(TimerState(), task = null)
    }

    @Test
    fun `screenshot break and waiting`() {
        screenshot("timer_break", listOf(ScreenVariant.PhoneLight)) { Screen(running(TimerPhase.SHORT_BREAK, 1, 5)) }
        screenshot("timer_waiting", listOf(ScreenVariant.PhoneDark)) {
            Screen(TimerState(status = TimerStatus.AWAITING_NEXT, phase = TimerPhase.LONG_BREAK, completedInCycle = 4))
        }
    }

    @Test
    fun `screenshot clocks and backgrounds`() {
        val looks = listOf(ClockStyle.DOTS, ClockStyle.PLAIN, ClockStyle.FLIP, ClockStyle.RING, ClockStyle.DOTS, ClockStyle.FLIP)
        TimerBackground.entries.zip(looks).forEach { (background, style) ->
            screenshot("timer_look_${background.key}", listOf(ScreenVariant.PhoneLight)) {
                Screen(running(), TimerSettings(clockStyle = style, background = background.key))
            }
        }
    }

    @Test
    fun `screenshot full screen`() {
        ClockStyle.entries.forEach { style ->
            screenshot("timer_full_${style.name.lowercase()}", listOf(ScreenVariant.PhoneDark, ScreenVariant.PhoneLandscape)) {
                TimerBackdrop(if (style == ClockStyle.PLAIN) "aurora" else "none", Modifier.fillMaxSize()) {
                    FullScreenTimerScreen(TimerUiState(running(), TimerSettings(clockStyle = style), task = task), clock.stamp(), TimerActions(), {}, {})
                }
            }
        }
    }

    @Test
    fun `screenshot settings`() {
        val settings = TimerSettings(floatingTimer = true, endWarning = true, background = "hills")
        screenshot("timer_settings") { TimerSettingsScreen(settings, {}, {}) }
        screenshot("timer_settings_look", listOf(ScreenVariant.PhoneLight), prepare = {
            compose.onNodeWithTag(TimerTags.SETTINGS_LIST).performTouchInput { repeat(4) { swipeUp() } }
        }) { TimerSettingsScreen(settings, {}, {}) }
    }

    @Test
    fun `screenshot picker, small windows and stop dialog`() {
        val tasks = runBlocking {
            container.seedTestData()
            TimerViewModel(container).tasks.first()
        }
        screenshot("timer_picker", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneLargeText)) {
            Column(Modifier.padding(top = 48.dp)) { TaskPicker(tasks, tasks.first { it.subtasks.isNotEmpty() }.let { FocusLink(it.task.id, it.subtasks[1].id) }, {}, {}) }
        }
        screenshot("timer_windows", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneLargeText)) {
            Column(Modifier.padding(top = 60.dp)) {
                MiniTimer(running(), task, {}, {}, {})
                MiniTimer(TimerState(status = TimerStatus.AWAITING_NEXT, phase = TimerPhase.SHORT_BREAK), task, {}, {}, {})
                FloatingTimerContent(running(), {}, {}, {}, Modifier.padding(16.dp))
                Box(Modifier.size(240.dp, 135.dp)) { PictureInPictureTimer(running(TimerPhase.LONG_BREAK, 3, 15)) }
            }
        }
        screenshot("timer_stop", listOf(ScreenVariant.PhoneLight), prepare = { compose.onNodeWithTag(TimerTags.STOP).performClick() }) {
            Screen(running())
        }
    }
}
