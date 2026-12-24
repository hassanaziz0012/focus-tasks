package app.focustasks.feature.sound

import android.content.Context
import android.media.AudioManager
import android.os.Vibrator
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class AndroidOutputsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val audio = context.getSystemService(AudioManager::class.java)

    @Test
    fun gateAsksForFocusAndHearsUnpluggedHeadphones() {
        val gate = SystemAudioGate(context)
        val changes = mutableListOf<FocusChange>()
        assertTrue(gate.request(changes::add))
        assertNotNull(shadowOf(audio).lastAudioFocusRequest)
        context.sendBroadcast(android.content.Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf(FocusChange.LOST), changes)
        gate.abandon()
        assertNotNull(shadowOf(audio).lastAbandonedAudioFocusRequest)
    }

    @Test
    fun refusedFocusIsReported() {
        shadowOf(audio).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        assertTrue(!SystemAudioGate(context).request {})
    }

    @Test
    fun vibrates() {
        DeviceVibration(context).vibrate(SoundController.FOCUS_END_PATTERN)
        assertTrue(shadowOf(context.getSystemService(Vibrator::class.java)).isVibrating)
    }

    @Test
    fun aSoundThatCannotBeOpenedStillReportsItsEnd() {
        var done = 0
        MediaPlayerOutput(context, android.media.AudioAttributes.USAGE_ALARM).play(0, 1f) { done++ }
        assertEquals(1, done)
    }

    @Test
    fun wakeHoldCanBeReleasedTwice() {
        val wake = PartialWakeHold(context, "test")
        wake.acquire(1_000)
        wake.release()
        wake.release()
    }
}
