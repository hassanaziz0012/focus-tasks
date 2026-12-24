@file:OptIn(ExperimentalCoroutinesApi::class)

package app.focustasks.feature.strict

import app.focustasks.data.db.AppListType
import app.focustasks.data.db.StrictAppEntity
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.StrictPenalty
import app.focustasks.data.settings.StrictSettings
import app.focustasks.domain.strict.StrictRules
import app.focustasks.domain.strict.Violation
import app.focustasks.domain.strict.ViolationKind
import app.focustasks.domain.timer.FakeFocusController
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.FocusObserver
import app.focustasks.domain.timer.StopReason
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.testing.FakeTimeSource
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictMonitorTest {
    private class FakeWorld : StrictWorld {
        override val essentials = setOf("me", "phone")
        override val phoneApps = setOf("phone")
        override var canCover = true
        var running = false
        var awakeCalls = 0
        var onChange: () -> Unit = {}
        var visible = true
        var usable = true
        var foreground: String? = "me"
        var down: Boolean? = null
        var ringing = false

        override suspend fun start(rules: StrictRules, onChange: () -> Unit) {
            check(!running)
            running = true
            this.onChange = onChange
        }

        override fun stop() {
            running = false
        }

        override fun stayAwake() {
            awakeCalls++
        }

        override fun appVisible() = visible
        override fun screenUsable() = usable
        override fun foregroundApp() = foreground
        override fun faceDown() = down
        override fun interrupted() = ringing
    }

    private class FakeEffects : StrictEffects {
        val log = mutableListOf<String>()
        override fun warn(violation: Violation, millisLeft: Long?, penalty: StrictPenalty) {
            log += "warn ${violation.kind}"
        }

        override fun clearWarning() {
            log += "clear"
        }

        override fun buzz() = Unit
        override fun cover(packageName: String) {
            log += "cover $packageName"
        }

        override fun tellOutcome(kind: ViolationKind, penalty: StrictPenalty) {
            log += "outcome $kind $penalty"
        }
    }

    private val clock = FakeTimeSource()
    private val events = mutableListOf<FocusEvent>()
    private val observer = object : FocusObserver {
        override suspend fun onEvent(event: FocusEvent) {
            events += event
        }
    }
    private val controller = FakeFocusController(clock, observers = { listOf(observer) })
    private val settings = MutableStateFlow(AppSettings())
    private val lists = MutableStateFlow(mapOf(AppListType.BLOCK to setOf("chat"), AppListType.ALLOW to setOf("maps")))
    private val world = FakeWorld()
    private val effects = FakeEffects()

    private fun TestScope.monitor() = StrictMonitor(
        controller, settings,
        { type -> lists.map { all -> all.getValue(type).map { StrictAppEntity(it, type, it, 0) } } },
        world, effects, clock, backgroundScope,
    ).also {
        it.launch()
        runCurrent()
    }

    private fun strict(settings: StrictSettings) {
        this.settings.value = AppSettings(strict = settings)
    }

    private fun TestScope.pass(millis: Long) {
        repeat((millis / 250).toInt()) {
            clock.advance(Duration.ofMillis(250))
            advanceTimeBy(250)
            runCurrent()
        }
    }

    private fun change(block: FakeWorld.() -> Unit) {
        world.block()
        world.onChange()
    }

    private val stay = StrictSettings(enabled = true, preventLeaving = true)
    private val block = StrictSettings(enabled = true, blockApps = true)
    private val flip = StrictSettings(enabled = true, flipPhone = true)

    @Test
    fun `leaving fails the pomodoro through the controller`() = runTest {
        strict(stay)
        val guard = monitor()
        controller.start(TimerPhase.FOCUS)
        runCurrent()
        assertTrue(guard.status.value.active)
        change { visible = false }
        runCurrent()
        pass(3_000)
        assertEquals(ViolationKind.LEFT_APP, guard.status.value.violation)
        assertEquals(7, guard.status.value.graceSecondsLeft)
        pass(8_000)
        assertEquals(StopReason.LEFT_APP, events.filterIsInstance<FocusEvent.Abandoned>().single().reason)
        assertFalse(controller.state.value.isActive)
        assertEquals(StrictStatus(), guard.status.value)
        assertFalse(world.running)
        assertEquals("outcome LEFT_APP FAIL", effects.log.last { it != "clear" })
    }

    @Test
    fun `coming back in time saves it`() = runTest {
        strict(stay)
        monitor()
        controller.start(TimerPhase.FOCUS)
        runCurrent()
        change { visible = false }
        pass(8_000)
        change { visible = true }
        pass(60_000)
        assertTrue(controller.state.value.isFocusing)
        assertEquals(listOf("warn LEFT_APP", "clear"), effects.log)
    }

    @Test
    fun `a trip to the settings that we caused is excused once`() = runTest {
        strict(stay)
        val guard = monitor()
        controller.start(TimerPhase.FOCUS)
        runCurrent()
        guard.excuseLeaving()
        change { visible = false }
        pass(60_000)
        assertTrue(controller.state.value.isFocusing)
        change { visible = true }
        pass(2_000)
        change { visible = false }
        pass(11_000)
        assertFalse(controller.state.value.isActive)
    }

    @Test
    fun `an excuse does not last for ever`() = runTest {
        strict(stay)
        val guard = monitor()
        controller.start(TimerPhase.FOCUS)
        runCurrent()
        guard.excuseLeaving()
        change { visible = false }
        pass(StrictMonitor.EXCUSE_MILLIS + 12_000)
        assertFalse(controller.state.value.isActive)
    }

    @Test
    fun `an unused excuse does not carry over to the next session`() = runTest {
        strict(stay)
        val guard = monitor()
        guard.excuseLeaving()
        controller.start(TimerPhase.FOCUS)
        runCurrent()
        change { visible = false }
        pass(12_000)
        assertFalse(controller.state.value.isActive)
    }

    @Test
    fun `a blocked app is covered within a second, breaks are free`() = runTest {
        strict(block)
        monitor()
        controller.start(TimerPhase.FOCUS)
        runCurrent()
        world.foreground = "chat"
        world.visible = false
        pass(1_000)
        assertEquals(listOf("cover chat"), effects.log)
        controller.finishPhase()
        runCurrent()
        assertFalse(world.running)
        controller.start(TimerPhase.SHORT_BREAK)
        pass(60_000)
        assertEquals(listOf("cover chat"), effects.log)
        assertFalse(world.running)
    }

    @Test
    fun `without usage access focusing goes on undisturbed`() = runTest {
        strict(block)
        monitor()
        controller.start(TimerPhase.FOCUS)
        world.foreground = null
        world.visible = false
        pass(60_000)
        assertTrue(effects.log.isEmpty())
        assertTrue(controller.state.value.isFocusing)
    }

    @Test
    fun `without the overlay permission the countdown fails the pomodoro`() = runTest {
        strict(block)
        world.canCover = false
        monitor()
        controller.start(TimerPhase.FOCUS)
        world.foreground = "chat"
        pass(12_000)
        assertEquals(StopReason.BLOCKED_APP, events.filterIsInstance<FocusEvent.Abandoned>().single().reason)
    }

    @Test
    fun `switching to the allow list applies in the middle of a pomodoro`() = runTest {
        strict(block)
        monitor()
        controller.start(TimerPhase.FOCUS)
        world.foreground = "browser"
        pass(3_000)
        assertTrue(effects.log.isEmpty())
        strict(block.copy(listType = AppListType.ALLOW))
        pass(500)
        assertEquals(listOf("cover browser"), effects.log)
    }

    @Test
    fun `lifting pauses and putting down resumes`() = runTest {
        strict(flip.copy(penalty = StrictPenalty.PAUSE))
        monitor()
        world.down = true
        controller.start(TimerPhase.FOCUS)
        runCurrent()
        assertTrue(world.awakeCalls > 0)
        change { down = false }
        pass(11_000)
        assertTrue(controller.state.value.isPaused)
        assertTrue("still watching the sensor", world.running)
        change { down = true }
        runCurrent()
        assertTrue(controller.state.value.isFocusing)
    }

    @Test
    fun `a pause by the user switches the sensors off`() = runTest {
        strict(flip)
        monitor()
        world.down = true
        controller.start(TimerPhase.FOCUS)
        runCurrent()
        assertTrue(world.running)
        controller.pause()
        runCurrent()
        assertFalse(world.running)
        assertTrue(controller.state.value.isPaused)
    }

    @Test
    fun `a ringing phone never fails a session`() = runTest {
        strict(flip)
        monitor()
        world.down = true
        controller.start(TimerPhase.FOCUS)
        runCurrent()
        change {
            ringing = true
            down = false
        }
        pass(120_000)
        assertTrue(controller.state.value.isFocusing)
        assertNull(events.filterIsInstance<FocusEvent.Abandoned>().firstOrNull())
    }

    @Test
    fun `it picks up a restored timer after process death`() = runTest {
        strict(stay)
        // The timer was running before this process, and so before the monitor, existed.
        controller.start(TimerPhase.FOCUS)
        world.visible = false
        val guard = monitor()
        assertTrue(guard.status.value.active)
        pass(11_000)
        assertEquals(StopReason.LEFT_APP, events.filterIsInstance<FocusEvent.Abandoned>().single().reason)
    }

    @Test
    fun `switched off, the phone is not watched at all`() = runTest {
        monitor()
        controller.start(TimerPhase.FOCUS)
        world.visible = false
        pass(60_000)
        assertFalse(world.running)
        assertTrue(controller.state.value.isFocusing)
    }
}
