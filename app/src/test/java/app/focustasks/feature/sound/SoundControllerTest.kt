package app.focustasks.feature.sound

import app.focustasks.R
import app.focustasks.core.InMemoryJsonStore
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.SoundSettings
import app.focustasks.data.settings.StoredSettingsRepository
import app.focustasks.data.settings.TimerSettings
import app.focustasks.domain.timer.FakeFocusController
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.testing.FakeTimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SoundControllerTest {
    private val clock = FakeTimeSource()
    private val fake = FakeSoundOutputs()
    private val settings = StoredSettingsRepository(InMemoryJsonStore(AppSettings()))
    private lateinit var sound: SoundController
    private lateinit var timer: FakeFocusController

    private fun test(initial: SoundSettings = SoundSettings(ambientSound = "rain"), block: suspend TestScope.() -> Unit) =
        runTest(UnconfinedTestDispatcher()) {
            settings.update { it.copy(sound = initial) }
            sound = SoundController(backgroundScope, settings, clock, 1000, fake.outputs) { "$it left" }
            timer = FakeFocusController(clock, observers = { listOf(sound) }, targetMillis = { 25_000 })
            block()
        }

    @Test
    fun noiseFollowsTheTimer() = test {
        assertNull(sound.playing.value)
        timer.start()
        assertEquals("rain", sound.playing.value)
        assertTrue(fake.focusHeld)
        timer.pause()
        assertNull(sound.playing.value)
        assertFalse(fake.focusHeld)
        timer.resume()
        assertEquals("rain", sound.playing.value)
        timer.stop()
        assertEquals(listOf("rain@0.5", "stop", "rain@0.5", "stop"), fake.noise)
    }

    @Test
    fun noiseStopsAtTheEndAndSkipsBreaksUnlessAsked() = test {
        timer.start()
        timer.finishPhase()
        timer.start()
        assertNull(sound.playing.value)
        settings.update { it.copy(sound = it.sound.copy(ambientDuringBreaks = true)) }
        assertEquals("rain", sound.playing.value)
    }

    @Test
    fun settingChangesAreHeardAtOnce() = test {
        timer.start()
        settings.update { it.copy(sound = it.sound.copy(ambientVolume = 0.2f)) }
        assertEquals("volume@0.2", fake.noise.last())
        settings.update { it.copy(sound = it.sound.copy(ambientSound = "ocean")) }
        assertEquals("ocean", sound.playing.value)
        settings.update { it.copy(sound = it.sound.copy(ambientSound = null)) }
        assertNull(sound.playing.value)
    }

    @Test
    fun restoredSessionIsPickedUp() = test {
        val running = FakeFocusController(clock).apply { start() }.state.value
        sound.sync(running)
        assertEquals("rain", sound.playing.value)
    }

    @Test
    fun aCallPausesTheNoiseAndUnpluggingSilencesItUntilResumed() = test {
        timer.start()
        fake.changeFocus(FocusChange.LOST_FOR_NOW)
        assertNull(sound.playing.value)
        assertTrue("focus is kept to hear when the call ends", fake.focusHeld)
        fake.changeFocus(FocusChange.GAINED)
        assertEquals("rain", sound.playing.value)
        fake.changeFocus(FocusChange.LOST)
        assertNull(sound.playing.value)
        timer.pause()
        timer.resume()
        assertEquals("rain", sound.playing.value)
    }

    @Test
    fun refusedFocusStaysQuietAndRetries() = test {
        fake.focusGranted = false
        timer.start()
        assertNull(sound.playing.value)
        fake.focusGranted = true
        advanceTimeBy(1_100)
        assertEquals("rain", sound.playing.value)
    }

    @Test
    fun alarmAndVibrationAtTheEndOfAPhaseOnce() = test(SoundSettings()) {
        timer.start()
        val focus = timer.state.value
        timer.finishPhase()
        assertEquals(listOf(R.raw.alarm_chimes), fake.alarms)
        assertEquals(1, fake.vibrations.size)
        assertTrue(sound.alarmSounding.value)
        // The same end delivered twice.
        sound.onEvent(FocusEvent.Completed(0, focus, focus.targetMillis, null, fullPomodoro = true))
        assertEquals(1, fake.alarms.size)
        fake.finishAlarm()
        assertFalse(sound.alarmSounding.value)

        timer.start(TimerPhase.SHORT_BREAK)
        timer.finishPhase()
        assertEquals(R.raw.alarm_marimba, fake.alarms.last())
    }

    @Test
    fun alarmDucksTheNoiseOfAnAutoStartedPhase() = test(SoundSettings(ambientSound = "rain", ambientDuringBreaks = true)) {
        timer.start()
        timer.finishPhase(thenStart = true)
        assertEquals("volume@0.1", fake.noise.last())
        assertTrue("a phase that starts by itself does not cut the alarm", sound.alarmSounding.value)
        fake.finishAlarm()
        assertEquals("volume@0.5", fake.noise.last())
    }

    @Test
    fun pausingStopsARingingAlarm() = test(SoundSettings()) {
        timer.start()
        timer.finishPhase()
        timer.start()
        timer.pause()
        assertFalse(sound.alarmSounding.value)
        assertEquals(1, fake.alarmStops)
    }

    @Test
    fun anAlarmThatNeverReportsItsEndIsGivenUp() = test(SoundSettings()) {
        timer.start()
        timer.finishPhase()
        advanceTimeBy(SoundController.ALARM_LIMIT_MILLIS + 1)
        assertFalse(sound.alarmSounding.value)
    }

    @Test
    fun silentStillVibratesAndVibrationCanBeOff() = test(SoundSettings(focusEndSound = SoundSettings.SILENT)) {
        timer.start()
        timer.finishPhase()
        assertTrue(fake.alarms.isEmpty())
        assertFalse(sound.alarmSounding.value)
        assertEquals(1, fake.vibrations.size)
        settings.update { it.copy(sound = it.sound.copy(vibrate = false)) }
        timer.start(TimerPhase.FOCUS)
        timer.finishPhase()
        assertEquals(1, fake.vibrations.size)
    }

    @Test
    fun noAlarmForLateOrEarlyEnds() = test(SoundSettings()) {
        timer.start()
        val state = timer.state.value
        sound.onEvent(FocusEvent.Completed(0, state, state.targetMillis, null, fullPomodoro = true, late = true))
        timer.stop(keepTime = true)
        assertTrue(fake.alarms.isEmpty())
        assertTrue(fake.vibrations.isEmpty())
    }

    @Test
    fun speaksRemainingTimeAndWarnsBeforeTheEnd() = test(SoundSettings()) {
        settings.update { it.copy(timer = TimerSettings(speakRemaining = true, speakEveryMinutes = 10, endWarning = true)) }
        timer.start()
        assertTrue(fake.awake)
        advanceTimeBy(5_001)
        assertEquals(listOf("20 left"), fake.spoken)
        advanceTimeBy(10_000)
        assertEquals(listOf("20 left", "10 left"), fake.spoken)
        advanceTimeBy(8_000)
        assertEquals(listOf(R.raw.cue_tick_warning), fake.effects)
        assertFalse(fake.awake)
    }

    @Test
    fun pausingCancelsAnnouncementsAndResumingPlansThemAgain() = test(SoundSettings()) {
        settings.update { it.copy(timer = TimerSettings(speakRemaining = true, speakEveryMinutes = 10)) }
        timer.start()
        advanceTimeBy(2_000)
        clock.advance(java.time.Duration.ofSeconds(2))
        timer.pause()
        assertFalse(fake.awake)
        advanceTimeBy(60_000)
        assertTrue(fake.spoken.isEmpty())
        timer.resume()
        advanceTimeBy(3_001)
        assertEquals(listOf("20 left"), fake.spoken)
    }

    @Test
    fun previewsPlayAndStop() = test(SoundSettings()) {
        sound.preview("ocean", 0.3f)
        assertEquals("ocean", sound.playing.value)
        advanceTimeBy(SoundController.NOISE_PREVIEW_MILLIS + 1)
        assertNull(sound.playing.value)

        sound.preview("harp", 0.3f)
        assertEquals(listOf(R.raw.alarm_harp), fake.alarms)
        assertFalse(sound.alarmSounding.value)
        sound.stopPreview()
        assertEquals(1, fake.alarmStops)
    }

    @Test
    fun aPickerCannotCutOffARealAlarm() = test(SoundSettings()) {
        timer.start()
        timer.finishPhase()
        sound.preview("harp", 0.3f)
        sound.stopPreview()
        assertEquals(listOf(R.raw.alarm_chimes), fake.alarms)
        assertEquals(0, fake.alarmStops)
    }
}
