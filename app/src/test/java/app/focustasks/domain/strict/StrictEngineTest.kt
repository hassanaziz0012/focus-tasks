package app.focustasks.domain.strict

import app.focustasks.data.db.AppListType
import app.focustasks.data.settings.StrictPenalty
import app.focustasks.domain.strict.StrictAction.Buzz
import app.focustasks.domain.strict.StrictAction.ClearWarning
import app.focustasks.domain.strict.StrictAction.CoverApp
import app.focustasks.domain.strict.StrictAction.Penalise
import app.focustasks.domain.strict.StrictAction.Resume
import app.focustasks.domain.strict.StrictAction.Warn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictEngineTest {
    private var state = StrictState()
    private var now = 1_000_000L
    private var rules = StrictRules()
    private val ok = StrictSignals(runId = "a", focusing = true)
    private val log = mutableListOf<StrictAction>()

    /** Lives through [millis] with unchanged [signals], in 250 ms steps, and returns what happened. */
    private fun live(signals: StrictSignals, millis: Long = 0): List<StrictAction> {
        val before = log.size
        val end = now + millis
        while (true) {
            val step = StrictEngine.step(state, rules, signals, now)
            state = step.state
            log += step.actions
            if (now >= end) break
            now += 250
        }
        return log.drop(before)
    }

    private fun List<StrictAction>.kinds() = map { it::class.simpleName }.distinct()
    private fun List<StrictAction>.warnings() = filterIsInstance<Warn>().map { it.violation.kind }
    private fun List<StrictAction>.penalties() = filterIsInstance<Penalise>()

    private val flip = StrictRules(flipPhone = true)
    private val stay = StrictRules(preventLeaving = true)
    private val block = StrictRules(blockApps = true, listed = setOf("chat"), essentials = setOf("me", "phone", "home"), phoneApps = setOf("phone"))
    private val left = ok.copy(appVisible = false)

    // Lists

    @Test
    fun `block list blocks only what is on it`() {
        assertTrue(block.blocks("chat"))
        assertFalse(block.blocks("maps"))
        assertFalse(block.copy(blockApps = false).blocks("chat"))
    }

    @Test
    fun `allow list blocks the rest but never essentials`() {
        val allow = block.copy(listType = AppListType.ALLOW, listed = setOf("maps"))
        assertTrue(allow.blocks("chat"))
        assertFalse(allow.blocks("maps"))
        listOf("me", "phone", "home").forEach { assertFalse(it, allow.blocks(it)) }
    }

    @Test
    fun `essentials win over the block list`() = assertFalse(block.copy(listed = setOf("phone")).blocks("phone"))

    // Nothing to enforce

    @Test
    fun `no rules, no actions`() {
        assertTrue(live(left.copy(foregroundApp = "chat", faceDown = false), 60_000).isEmpty())
    }

    @Test
    fun `nothing is enforced in breaks, when paused or when stopped`() {
        rules = StrictRules(blockApps = true, listed = setOf("chat"), flipPhone = true, preventLeaving = true)
        val bad = left.copy(foregroundApp = "chat", faceDown = false, canCover = true)
        assertTrue(live(bad.copy(focusing = false), 60_000).isEmpty())
        assertTrue(live(bad.copy(focusing = false, paused = true), 60_000).isEmpty())
        assertFalse(StrictEngine.needsWatching(state, rules, bad.copy(focusing = false, paused = true)))
    }

    // Leaving

    @Test
    fun `leaving warns, counts down and fails once`() {
        rules = stay
        assertTrue(live(left).isEmpty())
        assertEquals(listOf(ViolationKind.LEFT_APP), live(left, 1_000).warnings())
        assertEquals(9, StrictEngine.secondsLeft(state.violation!!, now))
        assertTrue(live(left, 8_750).penalties().isEmpty())
        assertEquals(listOf(Penalise("a", ViolationKind.LEFT_APP, StrictPenalty.FAIL)), live(left, 250).penalties())
        assertTrue(live(left, 60_000).penalties().isEmpty())
        assertEquals(0, StrictEngine.secondsLeft(state.violation!!, now))
    }

    @Test
    fun `coming back in time clears the warning and starts a fresh grace period`() {
        rules = stay
        live(left, 9_000)
        assertEquals(listOf(ClearWarning), live(ok))
        assertNull(state.violation)
        assertTrue(live(left, 9_750).penalties().isEmpty())
    }

    @Test
    fun `a short absence such as a rotation is not even mentioned`() {
        rules = stay
        live(left, 500)
        live(ok)
        assertTrue(log.isEmpty())
    }

    @Test
    fun `turning the screen off is not leaving`() {
        rules = stay
        assertTrue(live(left.copy(screenUsable = false), 600_000).isEmpty())
    }

    @Test
    fun `screen off in the middle of the countdown calls it off`() {
        rules = stay
        live(left, 5_000)
        assertEquals(listOf(ClearWarning), live(left.copy(screenUsable = false), 30_000))
    }

    @Test
    fun `a trip we sent the user on is excused`() {
        rules = stay
        assertTrue(live(left.copy(leaveExcused = true), 60_000).isEmpty())
    }

    // Penalties

    @Test
    fun `warn only never penalises and shows no countdown`() {
        rules = stay.copy(penalty = StrictPenalty.WARN)
        val actions = live(left, 120_000)
        assertTrue(actions.penalties().isEmpty())
        assertEquals(1, actions.warnings().size)
        assertNull(StrictEngine.secondsLeft(state.violation!!, now))
        assertTrue("stops nagging after the grace period", actions.count { it == Buzz } in 1..4)
    }

    @Test
    fun `pause is passed on as the penalty`() {
        rules = stay.copy(penalty = StrictPenalty.PAUSE)
        assertEquals(StrictPenalty.PAUSE, live(left, 10_000).penalties().single().penalty)
    }

    @Test
    fun `the grace period is configurable`() {
        rules = stay.copy(graceMillis = 30_000)
        assertTrue(live(left, 29_750).penalties().isEmpty())
        assertEquals(1, live(left, 250).penalties().size)
    }

    @Test
    fun `it vibrates again and again while the countdown runs`() {
        rules = stay
        assertEquals(4, live(left, 10_000).count { it == Buzz })
    }

    // Blocking

    @Test
    fun `a blocked app is covered at once, without a warning`() {
        rules = block
        val chat = left.copy(foregroundApp = "chat", canCover = true)
        assertEquals(listOf(CoverApp("chat")), live(chat))
        // Our screen came up, which makes us the app in front.
        assertTrue(live(ok.copy(foregroundApp = "me", canCover = true), 60_000).isEmpty())
        // Slipping back is caught again at once.
        assertEquals(listOf(CoverApp("chat")), live(chat))
    }

    @Test
    fun `when the blocking screen does not appear, the countdown takes over`() {
        rules = block
        val actions = live(left.copy(foregroundApp = "chat", canCover = true), 10_000)
        assertTrue(actions.count { it is CoverApp } > 3)
        assertEquals(listOf(ViolationKind.BLOCKED_APP), actions.warnings())
        assertEquals(ViolationKind.BLOCKED_APP, actions.penalties().single().kind)
    }

    @Test
    fun `without the overlay permission a blocked app warns immediately`() {
        rules = block
        val actions = live(left.copy(foregroundApp = "chat"))
        assertEquals(listOf("Warn", "Buzz"), actions.kinds())
        assertEquals("chat", state.violation!!.app)
    }

    @Test
    fun `going from one blocked app to another warns again but does not reset the countdown`() {
        rules = block.copy(listed = setOf("chat", "video"))
        live(left.copy(foregroundApp = "chat"), 6_000)
        val actions = live(left.copy(foregroundApp = "video"), 4_000)
        assertEquals("video", actions.filterIsInstance<Warn>().single().violation.app)
        assertEquals(1, actions.penalties().size)
    }

    @Test
    fun `unknown and allowed apps are left alone`() {
        rules = block
        listOf(null, "maps", "home").forEach { assertTrue("$it", live(left.copy(foregroundApp = it, canCover = true), 30_000).isEmpty()) }
    }

    @Test
    fun `losing usage access in the middle lifts the block`() {
        rules = block
        live(left.copy(foregroundApp = "chat"), 3_000)
        assertEquals(listOf(ClearWarning), live(left.copy(foregroundApp = null), 60_000))
    }

    @Test
    fun `nothing is covered on the lock screen`() {
        rules = block
        assertTrue(live(left.copy(foregroundApp = "chat", canCover = true, screenUsable = false), 30_000).isEmpty())
    }

    // Flipping

    @Test
    fun `there is extra time to turn the phone over at the start`() {
        rules = flip.copy(graceMillis = 5_000)
        val actions = live(ok.copy(faceDown = false), 14_750)
        assertTrue(actions.filterIsInstance<Warn>().single().violation.notYetFaceDown)
        assertTrue(actions.penalties().isEmpty())
        assertEquals(ViolationKind.PHONE_LIFTED, live(ok.copy(faceDown = false), 250).penalties().single().kind)
    }

    @Test
    fun `lifting the phone later only gives the grace period, also with the screen off`() {
        rules = flip.copy(graceMillis = 5_000)
        live(ok.copy(faceDown = true, screenUsable = false), 60_000)
        assertTrue(log.isEmpty())
        val lifted = ok.copy(faceDown = false, screenUsable = false)
        assertEquals(listOf("Warn", "Buzz"), live(lifted, 4_750).kinds())
        assertEquals(1, live(lifted, 250).penalties().size)
    }

    @Test
    fun `putting it back in time is fine`() {
        rules = flip
        live(ok.copy(faceDown = true))
        live(ok.copy(faceDown = false), 5_000)
        assertEquals(listOf(ClearWarning), live(ok.copy(faceDown = true), 60_000))
    }

    @Test
    fun `without a reading nothing happens`() {
        rules = flip
        assertTrue(live(ok.copy(faceDown = null), 60_000).isEmpty())
    }

    @Test
    fun `paused by lifting resumes when the phone is put down`() {
        rules = flip.copy(penalty = StrictPenalty.PAUSE)
        live(ok.copy(faceDown = true))
        live(ok.copy(faceDown = false), 10_000)
        val paused = ok.copy(focusing = false, paused = true, faceDown = false)
        assertEquals(listOf(ClearWarning), live(paused, 5_000))
        assertTrue(StrictEngine.needsWatching(state, rules, paused))
        assertEquals(listOf(Resume("a")), live(paused.copy(faceDown = true), 5_000))
        assertFalse(StrictEngine.needsWatching(state, rules, paused))
    }

    @Test
    fun `a pause by the user does not resume by itself`() {
        rules = flip.copy(penalty = StrictPenalty.PAUSE)
        live(ok.copy(faceDown = true))
        live(ok.copy(faceDown = false), 3_000)
        assertEquals(listOf(ClearWarning), live(ok.copy(focusing = false, paused = true, faceDown = true), 5_000))
    }

    @Test
    fun `stopping while paused by lifting ends the wait`() {
        rules = flip.copy(penalty = StrictPenalty.PAUSE)
        live(ok.copy(faceDown = false), 15_000)
        live(ok.copy(focusing = false, paused = true, faceDown = false))
        assertTrue(live(StrictSignals(runId = "", focusing = false, faceDown = true), 5_000).isEmpty())
        assertFalse(state.pausedByFlip)
    }

    // Calls and alarms

    @Test
    fun `calls and alarms suspend every rule`() {
        rules = StrictRules(blockApps = true, listed = setOf("chat"), flipPhone = true, preventLeaving = true)
        val call = left.copy(foregroundApp = "chat", faceDown = false, canCover = true, interrupted = true)
        assertTrue(live(call, 600_000).isEmpty())
    }

    @Test
    fun `a call in the middle of a countdown calls it off, and hanging up starts a new one`() {
        rules = flip
        live(ok.copy(faceDown = true))
        live(ok.copy(faceDown = false), 9_000)
        assertEquals(listOf(ClearWarning), live(ok.copy(faceDown = false, interrupted = true), 60_000))
        assertTrue(live(ok.copy(faceDown = false), 9_750).penalties().isEmpty())
        assertEquals(1, live(ok.copy(faceDown = false), 250).penalties().size)
    }

    @Test
    fun `dialling is allowed before the call connects`() {
        rules = StrictRules(blockApps = true, phoneApps = setOf("phone"), essentials = setOf("phone"), flipPhone = true, preventLeaving = true)
        assertTrue(live(left.copy(foregroundApp = "phone", faceDown = false), 60_000).isEmpty())
    }

    // Combinations and session changes

    @Test
    fun `swapping one broken rule for another does not buy time`() {
        rules = StrictRules(flipPhone = true, preventLeaving = true)
        live(left.copy(faceDown = true), 6_000)
        val actions = live(left.copy(faceDown = false), 4_000)
        assertEquals(listOf(ViolationKind.PHONE_LIFTED), actions.warnings())
        assertEquals(ViolationKind.PHONE_LIFTED, actions.penalties().single().kind)
    }

    @Test
    fun `stop, finish and break lift everything at once`() {
        rules = stay
        live(left, 5_000)
        assertEquals(listOf(ClearWarning), live(left.copy(focusing = false)))
        assertNull(state.violation)
    }

    @Test
    fun `switching the rules off clears the warning`() {
        rules = stay
        live(left, 5_000)
        rules = StrictRules()
        assertEquals(listOf(ClearWarning), live(left))
    }

    @Test
    fun `a new pomodoro starts with a clean slate`() {
        rules = stay
        live(left, 10_000)
        val next = left.copy(runId = "b")
        val actions = live(next, 9_750)
        assertEquals(ClearWarning, actions.first())
        assertTrue(actions.penalties().isEmpty())
        assertEquals("b", live(next, 250).penalties().single().runId)
    }

    @Test
    fun `after process death the countdown starts again from the restored timer`() {
        rules = stay
        live(left, 9_000)
        state = StrictState()
        assertTrue(live(left, 9_750).penalties().isEmpty())
        assertEquals(1, live(left, 250).penalties().size)
    }

    @Test
    fun `it looks often only when needed`() {
        rules = flip
        live(ok.copy(faceDown = true))
        assertEquals(15_000, StrictEngine.nextCheckMillis(state, rules, ok))
        assertEquals(1_000, StrictEngine.nextCheckMillis(state, block, ok))
        assertEquals(15_000, StrictEngine.nextCheckMillis(state, block, ok.copy(screenUsable = false)))
        live(ok.copy(faceDown = false))
        assertEquals(250, StrictEngine.nextCheckMillis(state, rules, ok))
    }
}
