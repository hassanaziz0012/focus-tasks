package app.focustasks.domain.sound

import app.focustasks.data.settings.SoundSettings
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundRulesTest {
    private val rain = SoundSettings(ambientSound = "rain")
    private val focusing = TimerState(status = TimerStatus.RUNNING, targetMillis = 1000)

    @Test
    fun noiseOnlyWhileRunningAndByDefaultOnlyInFocus() {
        assertEquals("rain", sessionNoise(focusing, rain))
        assertNull(sessionNoise(focusing, SoundSettings()))
        assertNull(sessionNoise(focusing.copy(status = TimerStatus.PAUSED), rain))
        assertNull(sessionNoise(focusing.copy(status = TimerStatus.IDLE), rain))
        assertNull(sessionNoise(focusing.copy(status = TimerStatus.AWAITING_NEXT), rain))
        val rest = focusing.copy(phase = TimerPhase.SHORT_BREAK)
        assertNull(sessionNoise(rest, rain))
        assertEquals("rain", sessionNoise(rest, rain.copy(ambientDuringBreaks = true)))
    }

    private fun completed(focused: Long, late: Boolean = false, target: Long = 1000) =
        FocusEvent.Completed(0, focusing.copy(targetMillis = target), focused, null, fullPomodoro = true, late = late)

    @Test
    fun alarmOnlyForAPhaseThatRanOutJustNow() {
        assertTrue(shouldAlarm(completed(1000)))
        assertFalse(shouldAlarm(completed(1000, late = true)))
        assertFalse("finished early", shouldAlarm(completed(400)))
        assertFalse("count-up", shouldAlarm(completed(400, target = 0)))
    }

    @Test
    fun announcesEveryIntervalBelowTheRemainingTimeSoonestFirst() {
        val list = announcements(remaining = 25_000, speakEveryMinutes = 10, warnMinutes = 2, millisPerMinute = 1000)
        assertEquals(listOf(20_000L, 10_000L, 2_000L), list.map { it.atRemaining })
        assertEquals(listOf(true, true, false), list.map { it.speak })
        assertEquals(listOf(false, false, true), list.map { it.warn })
    }

    @Test
    fun aWarningOnASpokenMinuteIsOneAnnouncement() {
        val list = announcements(12_000, 5, 5, 1000)
        assertEquals(listOf(10, 5), list.map { it.minutes })
        assertTrue(list.last().speak && list.last().warn)
    }

    @Test
    fun nothingWhenOffOrAlreadyPast() {
        assertTrue(announcements(60_000, null, null, 1000).isEmpty())
        assertTrue(announcements(2_000, 5, 2, 1000).isEmpty())
    }
}
