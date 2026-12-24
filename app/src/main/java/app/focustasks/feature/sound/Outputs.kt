package app.focustasks.feature.sound

/** The device, behind small interfaces so [SoundController] can be tested with fakes. None of these throw. */
interface NoiseOutput {
    /** Loops [noise] with a fade-in, fading out whatever played before. */
    fun play(noise: Noise, volume: Float)
    fun setVolume(volume: Float)

    /** Fades out. */
    fun stop()
}

interface OneShotOutput {
    /** Stops the earlier sound. [onDone] runs when it ends or fails, not after [stop]. */
    fun play(res: Int, volume: Float, onDone: () -> Unit = {})
    fun stop()
}

interface VibrationOutput {
    fun vibrate(pattern: LongArray)
    fun cancel()
}

interface SpeechOutput {
    fun speak(text: String)
    fun shutdown()
}

enum class FocusChange { GAINED, LOST_FOR_NOW, LOST }

/** Audio focus and "headphones unplugged", for the white noise. */
interface AudioGate {
    /** False when the system says no, e.g. during a call. */
    fun request(onChange: (FocusChange) -> Unit): Boolean
    fun abandon()
}

/** Keeps the CPU awake while an announcement is waiting. */
interface WakeHold {
    fun acquire(timeoutMillis: Long)
    fun release()
}

class SoundOutputs(
    val noise: NoiseOutput,
    val alarm: OneShotOutput,
    val effects: OneShotOutput,
    val vibration: VibrationOutput,
    val speech: SpeechOutput,
    val gate: AudioGate,
    val wake: WakeHold,
)
