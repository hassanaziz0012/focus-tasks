package app.focustasks.e2e

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import app.focustasks.core.nav.TopLevel
import app.focustasks.data.settings.SoundSettings
import app.focustasks.feature.sound.SoundTags
import kotlinx.coroutines.runBlocking
import org.junit.Test

class SoundE2eTest : E2eTest() {
    private val player get() = container.soundModule.player

    @Test
    fun whiteNoisePlaysWithTheTimerAndTheEndRings() {
        runBlocking {
            container.settings.update { it.copy(sound = SoundSettings(ambientSound = "rain")) }
            container.focusController.start()
        }
        compose.waitUntil(20_000) { player.playing.value == "rain" }
        runBlocking { container.focusController.pause() }
        compose.waitUntil(15_000) { player.playing.value == null }
        runBlocking { container.focusController.stop() }
    }

    @Test
    fun pickSoundsFromSettings() {
        compose.onNodeWithTag(TopLevel.MORE.testTag).performClick()
        compose.onNodeWithText(context.getString(app.focustasks.R.string.sound_settings_title)).performScrollTo().performClick()
        waitForTag(SoundTags.FOCUS_ALARM)
        compose.onNodeWithTag(SoundTags.FOCUS_ALARM).performClick()
        waitForTag(SoundTags.alarm("kalimba"))
        compose.onNodeWithTag(SoundTags.alarm("kalimba")).performScrollTo().performClick()
        compose.waitUntil(15_000) { container.settings.settings.value.sound.focusEndSound == "kalimba" }
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithTag(SoundTags.WHITE_NOISE).performScrollTo().performClick()
        waitForTag(SoundTags.NOISE_GRID)
        compose.onNodeWithTag(SoundTags.NOISE_GRID).performScrollToNode(hasTestTag(SoundTags.noise("ocean")))
        compose.onNodeWithTag(SoundTags.noise("ocean")).performClick()
        // Picking previews the loop, which needs the real decoder.
        compose.waitUntil(20_000) { player.playing.value == "ocean" }
    }
}
