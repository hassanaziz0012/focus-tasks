package app.focustasks.domain.timer

import app.focustasks.core.TimeStamp
import app.focustasks.data.db.SessionStatus
import app.focustasks.testing.FakeTimeSource
import java.time.Duration
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerReducerTest {
    private val clock = FakeTimeSource()
    private var runs = 0
    private val reducer = TimerReducer { "run-${++runs}" }
    private var config = TimerConfig()
    private var state = TimerState()
    private val steps = mutableListOf<TimerStep>()
    private val sessions get() = steps.mapNotNull { it.session }
    private val events get() = steps.map { it.event }

    private fun send(command: TimerCommand): Transition =
        reducer.reduce(state, command, clock.stamp(), config).also {
            state = it.state
            steps += it.steps
        }

    private fun start(phase: TimerPhase? = null) = send(TimerCommand.Start(phase))
    private fun alarm() = send(TimerCommand.PhaseEnded)
    private fun stop(keep: Boolean, reason: StopReason = StopReason.USER) = send(TimerCommand.Stop(keep, reason))
    private fun remaining() = state.remainingMillis(clock.stamp())
    private fun minutes(count: Int) = count * 60_000L

    /** Lets the running phase end on time. */
    private fun finish() {
        clock.advance(Duration.ofMillis(remaining()))
        alarm()
    }

    // Starting

    @Test
    fun `a pomodoro starts with its length and a run id`() {
        start()
        assertEquals(TimerStatus.RUNNING, state.status)
        assertEquals(minutes(25), state.targetMillis)
        assertEquals("run-1", state.runId)
        assertEquals(clock.nowMillis(), state.startedAtWall)
        assertEquals(listOf(FocusEvent.Started(clock.nowMillis(), state)), events)
    }

    @Test
    fun `starting twice changes nothing`() {
        start()
        val before = state
        clock.advanceMinutes(1)
        assertTrue(start().steps.isEmpty())
        assertEquals(before, state)
        send(TimerCommand.Pause)
        assertTrue(start().steps.isEmpty())
        assertTrue(state.isPaused)
    }

    @Test
    fun `a phase can be chosen`() {
        start(TimerPhase.LONG_BREAK)
        assertEquals(TimerPhase.LONG_BREAK, state.phase)
        assertEquals(minutes(15), state.targetMillis)
    }

    @Test
    fun `custom lengths apply to new phases only`() {
        start()
        config = config.copy(focusMillis = minutes(50), shortBreakMillis = minutes(10))
        assertEquals(minutes(25), remaining())
        finish()
        assertEquals(minutes(10), state.targetMillis)
        send(TimerCommand.Skip)
        start()
        assertEquals(minutes(50), state.targetMillis)
    }

    // Pausing

    @Test
    fun `pauses do not count`() {
        start()
        repeat(3) {
            clock.advanceMinutes(5)
            send(TimerCommand.Pause)
            clock.advanceMinutes(30)
            send(TimerCommand.Resume)
        }
        assertEquals(minutes(10), remaining())
        finish()
        val session = sessions.single()
        assertEquals(minutes(25), session.focusedMillis)
        assertEquals(minutes(25 + 90), session.endAt - session.startAt)
    }

    @Test
    fun `pause and resume only work in their place`() {
        assertTrue(send(TimerCommand.Pause).steps.isEmpty())
        assertTrue(send(TimerCommand.Resume).steps.isEmpty())
        start()
        assertTrue(send(TimerCommand.Resume).steps.isEmpty())
        send(TimerCommand.Pause)
        val paused = state
        assertTrue(send(TimerCommand.Pause).steps.isEmpty())
        assertEquals(paused, state)
    }

    @Test
    fun `a paused phase never ends`() {
        start()
        send(TimerCommand.Pause)
        clock.advance(Duration.ofDays(3))
        assertTrue(alarm().steps.isEmpty())
        assertEquals(minutes(25), remaining())
    }

    // Ending

    @Test
    fun `an early alarm does nothing`() {
        start()
        clock.advance(Duration.ofMillis(minutes(25) - 1))
        assertTrue(alarm().steps.isEmpty())
        clock.advance(Duration.ofMillis(1))
        assertEquals(1, alarm().sessions.size)
    }

    @Test
    fun `a finished pomodoro is recorded once and a break starts`() {
        val startedAt = clock.nowMillis()
        start()
        finish()
        val done = events[1] as FocusEvent.Completed
        assertTrue(done.fullPomodoro)
        assertFalse(done.late)
        assertEquals("run-1", done.state.runId)
        assertEquals(
            SessionDraft(
                "run-1", TimerPhase.FOCUS, TimerMode.POMODORO, startedAt, startedAt + minutes(25), minutes(25), minutes(25), SessionStatus.COMPLETED,
            ),
            sessions.single(),
        )
        assertTrue(state.isRunning)
        assertEquals(TimerPhase.SHORT_BREAK, state.phase)
        assertEquals(1, state.completedInCycle)
        assertTrue(alarm().steps.isEmpty())
    }

    @Test
    fun `without auto-start the next phase waits`() {
        config = config.copy(autoStartBreaks = false)
        start()
        finish()
        assertEquals(TimerStatus.AWAITING_NEXT, state.status)
        assertEquals(TimerPhase.SHORT_BREAK, state.phase)
        start()
        finish()
        assertEquals(TimerStatus.AWAITING_NEXT, state.status)
        assertEquals(TimerPhase.FOCUS, state.phase)
        assertEquals(listOf(TimerPhase.FOCUS, TimerPhase.SHORT_BREAK), sessions.map { it.phase })
    }

    @Test
    fun `the long break comes after four pomodoros and begins a new cycle`() {
        config = config.copy(autoStartPomodoros = true)
        start()
        repeat(8) { finish() }
        assertEquals(
            listOf("FOCUS", "SHORT_BREAK", "FOCUS", "SHORT_BREAK", "FOCUS", "SHORT_BREAK", "FOCUS", "LONG_BREAK"),
            sessions.map { it.phase.name },
        )
        assertEquals(TimerPhase.FOCUS, state.phase)
        assertTrue(state.isRunning)
        assertEquals(0, state.completedInCycle)
        assertEquals(9, runs)
        assertEquals(8, sessions.distinctBy { it.runId }.size)
    }

    @Test
    fun `the cycle length can be changed midway`() {
        start()
        finish()
        finish()
        start()
        config = config.copy(longBreakEvery = 2)
        finish()
        assertEquals(TimerPhase.LONG_BREAK, state.phase)
    }

    @Test
    fun `starting focus instead of the long break begins a new cycle`() {
        config = config.copy(longBreakEvery = 1, autoStartBreaks = false)
        start()
        finish()
        assertEquals(TimerPhase.LONG_BREAK, state.phase)
        start(TimerPhase.FOCUS)
        assertEquals(0, state.completedInCycle)
    }

    @Test
    fun `without breaks pomodoros follow each other`() {
        config = config.copy(breaksEnabled = false, autoStartPomodoros = true, longBreakEvery = 2)
        start()
        repeat(5) { finish() }
        assertTrue(sessions.all { it.phase == TimerPhase.FOCUS })
        assertTrue(state.isRunning && state.isFocus)
        config = config.copy(autoStartPomodoros = false)
        finish()
        assertEquals(TimerStatus.AWAITING_NEXT, state.status)
        assertTrue(state.isFocus)
    }

    // Skipping

    @Test
    fun `skipping a break leaves no record`() {
        start()
        finish()
        clock.advanceMinutes(1)
        val transition = send(TimerCommand.Skip)
        assertTrue(transition.events.single() is FocusEvent.Skipped)
        assertTrue(transition.sessions.isEmpty())
        assertEquals(TimerStatus.AWAITING_NEXT, state.status)
        assertTrue(state.isFocus)
        assertEquals(1, state.completedInCycle)
    }

    @Test
    fun `skipping starts focus in continuous mode, also from a waiting or paused break`() {
        config = config.copy(autoStartBreaks = false)
        start()
        finish()
        config = config.copy(autoStartPomodoros = true)
        send(TimerCommand.Skip)
        assertTrue(state.isFocusing)
        config = config.copy(autoStartBreaks = true)
        finish()
        send(TimerCommand.Pause)
        send(TimerCommand.Skip)
        assertTrue(state.isFocusing)
    }

    @Test
    fun `skipping the long break ends the cycle`() {
        config = config.copy(longBreakEvery = 1)
        start()
        finish()
        send(TimerCommand.Skip)
        assertEquals(0, state.completedInCycle)
    }

    @Test
    fun `focus cannot be skipped`() {
        assertTrue(send(TimerCommand.Skip).steps.isEmpty())
        start()
        val before = state
        assertTrue(send(TimerCommand.Skip).steps.isEmpty())
        assertEquals(before, state)
    }

    // Stopping

    @Test
    fun `discarding records an abandoned session`() {
        start()
        clock.advanceMinutes(7)
        stop(keep = false, StopReason.LEFT_APP)
        val session = sessions.single()
        assertEquals(SessionStatus.ABANDONED, session.status)
        assertEquals(StopReason.LEFT_APP, session.stopReason)
        assertEquals(minutes(7), session.focusedMillis)
        assertEquals(minutes(7), (events.last() as FocusEvent.Abandoned).focusedMillis)
        assertEquals(TimerStatus.IDLE, state.status)
        assertEquals(0, state.completedInCycle)
    }

    @Test
    fun `finishing early keeps the time but is no pomodoro`() {
        start()
        clock.advanceMinutes(7)
        send(TimerCommand.Pause)
        clock.advanceMinutes(2)
        stop(keep = true)
        assertEquals(SessionStatus.PARTIAL, sessions.single().status)
        assertEquals(minutes(7), sessions.single().focusedMillis)
        assertNull(sessions.single().stopReason)
        assertFalse((events.last() as FocusEvent.Completed).fullPomodoro)
        assertEquals(0, state.completedInCycle)
    }

    @Test
    fun `stopping at once leaves no record`() {
        start()
        stop(keep = true)
        assertTrue(sessions.isEmpty())
        assertTrue(events.last() is FocusEvent.Abandoned)
    }

    @Test
    fun `stopping a break records nothing`() {
        start()
        finish()
        steps.clear()
        clock.advanceMinutes(1)
        stop(keep = true)
        assertTrue(sessions.isEmpty())
        assertEquals(TimerStatus.IDLE, state.status)
        assertTrue(state.isFocus)
        assertEquals(1, state.completedInCycle)
    }

    @Test
    fun `stopping dismisses a waiting phase silently`() {
        config = config.copy(autoStartBreaks = false)
        start()
        finish()
        assertTrue(stop(keep = false).steps.isEmpty())
        assertEquals(TimerStatus.IDLE, state.status)
        assertTrue(state.isFocus)
        val idle = state
        assertTrue(stop(keep = false).steps.isEmpty())
        assertEquals(idle, state)
    }

    // Extending

    @Test
    fun `extending adds time to this phase only`() {
        start()
        clock.advanceMinutes(20)
        send(TimerCommand.Extend(minutes(5)))
        assertEquals(minutes(10), remaining())
        send(TimerCommand.Pause)
        send(TimerCommand.Extend(minutes(5)))
        assertEquals(minutes(15), remaining())
        send(TimerCommand.Resume)
        finish()
        assertEquals(minutes(35), sessions.single().focusedMillis)
        assertTrue((events.last { it is FocusEvent.Completed } as FocusEvent.Completed).fullPomodoro)
        assertEquals(minutes(5), state.targetMillis)
    }

    @Test
    fun `extending has limits`() {
        val idle = state
        send(TimerCommand.Extend(minutes(5)))
        assertEquals(idle, state)
        start()
        send(TimerCommand.Extend(-minutes(5)))
        assertEquals(minutes(25), state.targetMillis)
        send(TimerCommand.Extend(Long.MAX_VALUE / 2))
        assertEquals(TimerReducer.MAX_TARGET_MILLIS, state.targetMillis)
    }

    // Counting up

    @Test
    fun `counting up runs until it is stopped and is recorded as completed`() {
        send(TimerCommand.SetMode(TimerMode.COUNT_UP))
        start()
        assertEquals(0, state.targetMillis)
        clock.advanceMinutes(95)
        assertTrue(alarm().steps.isEmpty())
        send(TimerCommand.Extend(minutes(5)))
        assertEquals(0, state.targetMillis)
        stop(keep = true)
        val session = sessions.single()
        assertEquals(minutes(95), session.focusedMillis)
        assertEquals(TimerMode.COUNT_UP, session.mode)
        assertEquals(SessionStatus.COMPLETED, session.status)
        assertFalse((events.last() as FocusEvent.Completed).fullPomodoro)
        assertEquals(TimerMode.COUNT_UP, state.mode)
        assertEquals(TimerStatus.IDLE, state.status)
    }

    @Test
    fun `the mode cannot change while something runs`() {
        start()
        send(TimerCommand.SetMode(TimerMode.COUNT_UP))
        assertEquals(TimerMode.POMODORO, state.mode)
    }

    @Test
    fun `changing the mode drops a waiting break`() {
        config = config.copy(autoStartBreaks = false)
        start()
        finish()
        send(TimerCommand.SetMode(TimerMode.COUNT_UP))
        assertEquals(TimerStatus.IDLE, state.status)
        assertTrue(state.isFocus)
    }

    // Tasks

    @Test
    fun `time goes to the task linked at the end`() {
        send(TimerCommand.LinkTask(FocusLink(taskId = 1)))
        start()
        clock.advanceMinutes(5)
        send(TimerCommand.LinkTask(FocusLink(taskId = 2, subtaskId = 9)))
        finish()
        assertEquals(FocusLink(taskId = 2, subtaskId = 9), sessions.single().link)
        assertEquals(FocusLink(taskId = 2, subtaskId = 9), state.link)
    }

    @Test
    fun `a finished task gets its last session and is then unlinked`() {
        send(TimerCommand.LinkTask(FocusLink(taskId = 1)))
        start()
        config = config.copy(linkIsOpen = false)
        finish()
        assertEquals(FocusLink(taskId = 1), sessions.single().link)
        assertEquals(FocusLink.None, state.link)
    }

    // The app was dead

    @Test
    fun `a phase that ended unseen is recorded at its real end`() {
        config = config.copy(autoStartBreaks = false)
        val startedAt = clock.nowMillis()
        start()
        clock.advanceMinutes(300)
        alarm()
        assertEquals(startedAt + minutes(25), sessions.single().endAt)
        assertEquals(startedAt + minutes(25), events.last().at)
        assertTrue((events.last() as FocusEvent.Completed).late)
    }

    @Test
    fun `a chain of auto-started phases is caught up`() {
        config = config.copy(autoStartPomodoros = true)
        val startedAt = clock.nowMillis()
        start()
        // 25 + 5 + 25 + 5, then 10 minutes into the third pomodoro.
        clock.advanceMinutes(70)
        alarm()
        assertEquals(listOf(25, 30, 55, 60).map { startedAt + minutes(it) }, sessions.map { it.endAt })
        assertEquals(listOf(0, 25, 30, 55).map { startedAt + minutes(it) }, sessions.map { it.startAt })
        assertTrue(state.isFocusing)
        assertEquals(minutes(15), remaining())
        assertEquals(2, state.completedInCycle)
        assertEquals(5, runs)
        assertTrue(events.filterIsInstance<FocusEvent.Completed>().all { it.late })
    }

    @Test
    fun `only the last of several ends is news`() {
        config = config.copy(shortBreakMillis = 10_000)
        start()
        clock.advance(Duration.ofMillis(minutes(25) + 10_500))
        alarm()
        assertEquals(listOf(true, false), events.filterIsInstance<FocusEvent.Completed>().map { it.late })
    }

    @Test
    fun `a chain does not go on for ever`() {
        config = config.copy(autoStartPomodoros = true, focusMillis = 100, shortBreakMillis = 100, longBreakMillis = 100)
        start()
        clock.advance(Duration.ofDays(30))
        alarm()
        assertEquals(TimerReducer.MAX_CHAIN, sessions.size)
        assertEquals(TimerStatus.AWAITING_NEXT, state.status)
    }

    @Test
    fun `a press meant for a phase that just ended does not hit the next one`() {
        start()
        clock.advanceMinutes(25)
        listOf(TimerCommand.Pause, TimerCommand.Skip, TimerCommand.Stop(), TimerCommand.Extend(1000)).forEach { command ->
            val next = reducer.reduce(state, command, clock.stamp(), config)
            assertEquals(SessionStatus.COMPLETED, next.sessions.single().status)
            assertTrue(next.state.isRunning)
            assertEquals(TimerPhase.SHORT_BREAK, next.state.phase)
            assertEquals(minutes(5), next.state.targetMillis)
        }
    }

    // Reboots

    @Test
    fun `a running phase goes on after a reboot`() {
        start()
        clock.advanceMinutes(10)
        clock.reboot(off = Duration.ofMinutes(3))
        alarm()
        assertEquals(minutes(12), remaining())
        // Now anchored to the new boot, so a wrong wall clock no longer matters.
        clock.setWallClock(LocalDateTime.of(2031, 1, 1, 0, 0))
        clock.advanceMinutes(2)
        assertEquals(minutes(10), remaining())
    }

    @Test
    fun `a reboot is noticed without a boot count`() {
        val start = TimeStamp(wall = 1_000_000, elapsed = 900_000, bootCount = 0)
        val running = reducer.reduce(TimerState(), TimerCommand.Start(), start, config).state
        val after = TimeStamp(wall = 1_000_000 + minutes(4), elapsed = 5_000, bootCount = 0)
        assertEquals(minutes(21), running.remainingMillis(after))
    }

    @Test
    fun `a pomodoro that ended while the phone was off is recorded, the next one is not invented`() {
        config = config.copy(autoStartPomodoros = true)
        val startedAt = clock.nowMillis()
        start()
        clock.advanceMinutes(20)
        clock.reboot(off = Duration.ofHours(3))
        alarm()
        assertEquals(listOf(startedAt + minutes(25), startedAt + minutes(30)), sessions.map { it.endAt })
        assertEquals(TimerStatus.AWAITING_NEXT, state.status)
        assertTrue(state.isFocus)
        steps.clear()
        assertTrue(alarm().steps.isEmpty())
    }

    @Test
    fun `a paused phase stays paused over a reboot`() {
        start()
        clock.advanceMinutes(10)
        send(TimerCommand.Pause)
        clock.reboot(off = Duration.ofDays(1))
        alarm()
        assertTrue(state.isPaused)
        send(TimerCommand.Resume)
        assertEquals(minutes(15), remaining())
        finish()
        assertEquals(minutes(25), sessions.single().focusedMillis)
    }

    @Test
    fun `a phone that boots in 1970 waits for the right time`() {
        start()
        clock.advanceMinutes(10)
        val before = clock.now()
        clock.reboot()
        clock.setWallClock(LocalDateTime.of(1970, 1, 1, 0, 0))
        assertTrue(alarm().steps.isEmpty())
        assertTrue(state.isRunning)
        clock.setWallClock(before.plusMinutes(2))
        alarm()
        assertEquals(minutes(13), remaining())
    }

    // The clock is changed

    @Test
    fun `changing the clock keeps the remaining time and the length of the record`() {
        for (change in listOf(5L, -5L, 24 * 400L, -24 * 400L)) {
            state = TimerState()
            steps.clear()
            start()
            clock.advanceMinutes(10)
            clock.setWallClock(clock.now().plusHours(change))
            assertEquals(minutes(15), remaining())
            alarm()
            assertEquals(minutes(15), remaining())
            finish()
            val session = sessions.single()
            assertEquals(minutes(25), session.endAt - session.startAt)
            assertEquals(clock.nowMillis(), session.endAt)
        }
    }

    @Test
    fun `changing the clock during a pause keeps the record right`() {
        start()
        clock.advanceMinutes(10)
        send(TimerCommand.Pause)
        clock.advanceMinutes(5)
        clock.setWallClock(clock.now().minusHours(9))
        alarm()
        send(TimerCommand.Resume)
        finish()
        assertEquals(minutes(30), sessions.single().run { endAt - startAt })
    }

    @Test
    fun `a changed clock followed by a reboot still counts right`() {
        start()
        clock.advanceMinutes(5)
        clock.setWallClock(clock.now().plusHours(6))
        alarm()
        clock.advanceMinutes(5)
        clock.reboot(off = Duration.ofMinutes(2))
        assertEquals(minutes(13), remaining())
    }

    @Test
    fun `small clock corrections change nothing`() {
        start()
        val before = state
        clock.setWallClock(clock.now().plusNanos(400_000_000))
        alarm()
        assertEquals(before, state)
    }

    // Days

    @Test
    fun `a session over midnight stays one record`() {
        clock.setWallClock(LocalDateTime.of(2026, 1, 14, 23, 50))
        start()
        finish()
        val session = sessions.single()
        assertNotEquals(clock.dayOf(session.startAt), clock.dayOf(session.endAt))
        assertEquals(minutes(25), session.focusedMillis)
        assertEquals("the cycle goes on past midnight", 1, state.completedInCycle)
    }

    @Test
    fun `after a night the timer starts afresh`() {
        config = config.copy(autoStartBreaks = false)
        start()
        finish()
        clock.advance(Duration.ofHours(9))
        alarm()
        assertEquals(TimerStatus.IDLE, state.status)
        assertTrue(state.isFocus)
        assertEquals(0, state.completedInCycle)
    }

    @Test
    fun `an unfinished cycle does not carry over to the next day`() {
        start()
        finish()
        finish()
        assertEquals(1, state.completedInCycle)
        stop(keep = false)
        clock.advance(Duration.ofHours(12))
        start()
        assertEquals(0, state.completedInCycle)
    }

    @Test
    fun `nothing happens to an idle timer`() {
        val before = state
        clock.reboot(Duration.ofDays(2))
        assertEquals(before, alarm().state)
        assertSame(TimerStatus.IDLE, state.status)
    }
}
