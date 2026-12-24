package app.focustasks.feature.sound

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService

private const val TAG = "FocusTasksSound"

/** A missing codec or vibrator must never take the timer down. */
internal inline fun safely(what: String, block: () -> Unit) {
    try {
        block()
    } catch (e: Exception) {
        Log.w(TAG, "Could not $what", e)
    }
}

internal fun attributes(usage: Int, contentType: Int): AudioAttributes =
    AudioAttributes.Builder().setUsage(usage).setContentType(contentType).build()

fun androidSoundOutputs(context: Context) = SoundOutputs(
    noise = AudioTrackNoiseOutput(context),
    alarm = MediaPlayerOutput(context, AudioAttributes.USAGE_ALARM),
    effects = MediaPlayerOutput(context, AudioAttributes.USAGE_ASSISTANCE_SONIFICATION),
    vibration = DeviceVibration(context),
    speech = TtsSpeech(context),
    gate = SystemAudioGate(context),
    wake = PartialWakeHold(context, "FocusTasks:announce"),
)

class MediaPlayerOutput(private val context: Context, private val usage: Int) : OneShotOutput {
    private var player: MediaPlayer? = null

    @Synchronized
    override fun play(res: Int, volume: Float, onDone: () -> Unit) {
        stop()
        var created: MediaPlayer? = null
        safely("play a sound") {
            val next = MediaPlayer().also { created = it }
            next.setAudioAttributes(attributes(usage, AudioAttributes.CONTENT_TYPE_SONIFICATION))
            context.resources.openRawResourceFd(res).use { next.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            // Keeps the CPU on until the sound has finished, also with the screen off.
            next.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            next.setVolume(volume, volume)
            next.setOnCompletionListener {
                release(it)
                onDone()
            }
            next.setOnErrorListener { it, _, _ ->
                release(it)
                onDone()
                true
            }
            next.prepare()
            next.start()
            player = next
        }
        if (player == null) {
            created?.release()
            onDone()
        }
    }

    @Synchronized
    override fun stop() {
        player?.let(::release)
    }

    @Synchronized
    private fun release(which: MediaPlayer) {
        safely("release a player") { which.release() }
        if (player === which) player = null
    }
}

class DeviceVibration(context: Context) : VibrationOutput {
    @Suppress("DEPRECATION")
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService<VibratorManager>()?.defaultVibrator
    } else {
        context.getSystemService<Vibrator>()
    }

    override fun vibrate(pattern: LongArray) = safely("vibrate") {
        val effect = VibrationEffect.createWaveform(pattern, -1)
        // The alarm usage lets it vibrate from the background.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(effect, attributes(AudioAttributes.USAGE_ALARM, AudioAttributes.CONTENT_TYPE_SONIFICATION))
        }
    }

    override fun cancel() = safely("stop vibrating") { vibrator?.cancel() }
}

class TtsSpeech(private val context: Context) : SpeechOutput {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var waiting: String? = null

    @Synchronized
    override fun speak(text: String) = safely("speak") {
        val engine = tts
        if (engine != null && ready) {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "remaining")
            return@safely
        }
        waiting = text
        if (engine == null) {
            tts = TextToSpeech(context) { status -> onReady(status == TextToSpeech.SUCCESS) }
        }
    }

    @Synchronized
    private fun onReady(success: Boolean) {
        if (!success) {
            shutdown()
            return
        }
        ready = true
        tts?.setAudioAttributes(attributes(AudioAttributes.USAGE_MEDIA, AudioAttributes.CONTENT_TYPE_SPEECH))
        waiting?.let(::speak)
        waiting = null
    }

    @Synchronized
    override fun shutdown() {
        safely("close speech") { tts?.shutdown() }
        tts = null
        ready = false
    }
}

class SystemAudioGate(private val context: Context) : AudioGate {
    private val audio = context.getSystemService<AudioManager>()
    private var request: AudioFocusRequest? = null
    private var noisy: BroadcastReceiver? = null

    @Synchronized
    override fun request(onChange: (FocusChange) -> Unit): Boolean {
        val manager = audio ?: return true
        val next = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes(AudioAttributes.USAGE_MEDIA, AudioAttributes.CONTENT_TYPE_MUSIC))
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_GAIN -> onChange(FocusChange.GAINED)
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> onChange(FocusChange.LOST_FOR_NOW)
                    AudioManager.AUDIOFOCUS_LOSS -> onChange(FocusChange.LOST)
                    // Ducking is done by the system.
                }
            }
            .build()
        if (manager.requestAudioFocus(next) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        request = next
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onChange(FocusChange.LOST)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        noisy = receiver
        return true
    }

    @Synchronized
    override fun abandon() {
        request?.let { audio?.abandonAudioFocusRequest(it) }
        request = null
        noisy?.let { safely("unregister") { context.unregisterReceiver(it) } }
        noisy = null
    }
}

class PartialWakeHold(context: Context, tag: String) : WakeHold {
    private val lock = context.getSystemService<PowerManager>()
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag)
        ?.apply { setReferenceCounted(false) }

    override fun acquire(timeoutMillis: Long) = safely("stay awake") { lock?.acquire(timeoutMillis) }

    override fun release() = safely("sleep") { if (lock?.isHeld == true) lock.release() }
}
