package app.focustasks.domain.timer

import app.focustasks.core.AppJson
import app.focustasks.testing.FakeTimeSource
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerStateTest {
    private val clock = FakeTimeSource()
    private val events = mutableListOf<FocusEvent>()
    private val timer = FakeFocusController(
        clock,
        observers = {
            listOf(
                object : FocusObserver {
                    override suspend fun onEvent(event: FocusEvent) {
                        events += event
                    }
                },
            )
        },
    )
    private val minute = 60_000L

    @Test
    fun `remaining time follows the clock and stops while paused`() = runTest {
        timer.start()
        clock.advanceMinutes(10)
        assertEquals(15 * minute, timer.state.value.remainingMillis(clock.stamp()))
        timer.pause()
        clock.advanceMinutes(60)
        assertEquals(15 * minute, timer.state.value.remainingMillis(clock.stamp()))
        timer.resume()
        clock.advanceMinutes(5)
        assertEquals(10 * minute, timer.state.value.remainingMillis(clock.stamp()))
    }

    @Test
    fun `changing the wall clock does not matter`() = runTest {
        timer.start()
        clock.advanceMinutes(5)
        clock.setWallClock(LocalDateTime.of(2030, 1, 1, 0, 0))
        assertEquals(20 * minute, timer.state.value.remainingMillis(clock.stamp()))
    }

    @Test
    fun `after a reboot the wall clock counts`() = runTest {
        timer.start()
        clock.advanceMinutes(5)
        clock.reboot(off = Duration.ofMinutes(3))
        assertEquals(17 * minute, timer.state.value.remainingMillis(clock.stamp()))
    }

    @Test
    fun `count-up has no target`() = runTest {
        timer.setMode(TimerMode.COUNT_UP)
        timer.start()
        clock.advanceMinutes(70)
        val state = timer.state.value
        assertNull(state.progress(clock.stamp()))
        assertEquals(70 * minute, state.elapsedMillis(clock.stamp()))
    }

    @Test
    fun `finishing a pomodoro reports it and offers a break`() = runTest {
        timer.startFocus(FocusLink(taskId = 7))
        timer.finishPhase()
        val done = events.last() as FocusEvent.Completed
        assertTrue(done.fullPomodoro)
        assertEquals(7L, done.state.link.taskId)
        assertEquals(TimerStatus.AWAITING_NEXT, timer.state.value.status)
        assertFalse(timer.state.value.isFocus)
    }

    @Test
    fun `the state survives serialization`() = runTest {
        timer.startFocus(FocusLink(taskId = 7, subtaskId = 3))
        val state = timer.state.value
        val json = AppJson.encodeToString(TimerState.serializer(), state)
        assertEquals(state, AppJson.decodeFromString(TimerState.serializer(), json))
    }
}
