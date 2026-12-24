package app.focustasks.feature.sound

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import app.focustasks.core.nav.AmbientSoundDest
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.SoundSettings
import app.focustasks.data.settings.TimerSettings
import app.focustasks.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundScreenTest : ScreenTest() {
    private val settings get() = container.settings.settings.value

    @Test
    fun pickAlarmsVibrationAndSpokenTime() {
        val navigator = RecordingNavigator()
        show { SoundSettingsRoute(navigator) }

        compose.onNodeWithTag(SoundTags.FOCUS_ALARM).performClick()
        compose.onNodeWithTag(SoundTags.alarm("harp")).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("harp", settings.sound.focusEndSound)
        compose.onNodeWithTag(SoundTags.alarm("harp")).assertIsSelected()
    }

    @Test
    fun breakAlarmCanBeSilent() {
        show { SoundSettingsRoute(RecordingNavigator()) }
        compose.onNodeWithTag(SoundTags.BREAK_ALARM).performClick()
        compose.onNodeWithTag(SoundTags.alarm(SoundSettings.SILENT)).performClick()
        compose.waitForIdle()
        assertEquals(SoundSettings.SILENT, settings.sound.breakEndSound)
        assertEquals("default", settings.sound.focusEndSound)
    }

    @Test
    fun togglesAndLinkToWhiteNoise() {
        val navigator = RecordingNavigator()
        show { SoundSettingsRoute(navigator) }
        compose.onNodeWithTag(SoundTags.VIBRATE).performScrollTo().performClick()
        compose.onNodeWithTag(SoundTags.SPEAK).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(false, settings.sound.vibrate)
        assertTrue(settings.timer.speakRemaining)
        compose.onNodeWithTag(SoundTags.WHITE_NOISE).performScrollTo().performClick()
        assertEquals(listOf(AmbientSoundDest), navigator.visited)
    }

    @Test
    fun chooseWhiteNoiseAndTurnItOff() {
        show { AmbientSoundRoute(RecordingNavigator()) }
        compose.onNodeWithTag(SoundTags.noise("rain")).performClick()
        compose.waitForIdle()
        assertEquals("rain", settings.sound.ambientSound)
        compose.onNodeWithTag(SoundTags.noise("rain")).assertIsSelected()

        compose.onNodeWithTag(SoundTags.DURING_BREAKS).performClick()
        compose.onNodeWithTag(SoundTags.NOISE_GRID).performScrollToNode(hasTestTag(SoundTags.noise("brown")))
        compose.onNodeWithTag(SoundTags.noise("brown")).performClick()
        compose.waitForIdle()
        assertEquals("brown", settings.sound.ambientSound)
        assertTrue(settings.sound.ambientDuringBreaks)

        compose.onNodeWithTag(SoundTags.NOISE_GRID).performScrollToNode(hasTestTag(SoundTags.noise(null)))
        compose.onNodeWithTag(SoundTags.noise(null)).performClick()
        compose.waitForIdle()
        assertEquals(null, settings.sound.ambientSound)
    }

    private val chosen = AppSettings(sound = SoundSettings(ambientSound = "rain"), timer = TimerSettings(speakRemaining = true))

    @Test
    fun settingsScreenshot() = screenshot("sound_settings") {
        SoundSettingsScreen(chosen, {}, { _, _ -> }, {}, {}, {}, {}, {}, {})
    }

    @Test
    fun noiseScreenshot() = screenshot("sound_noise") {
        AmbientSoundScreen(chosen.sound, {}, {}, {}, {})
    }

    @Test
    fun alarmListScreenshot() = screenshot("sound_alarms") {
        AlarmSoundList("Pomodoro finished", "chimes", {})
    }
}
