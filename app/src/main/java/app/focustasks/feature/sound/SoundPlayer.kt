package app.focustasks.feature.sound

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What other features may ask of the sound feature. It starts and stops with the timer by itself. */
interface SoundPlayer {
    /** Key of the white noise that is audible right now, else null. */
    val playing: StateFlow<String?>

    /** Plays a sound once, at the given volume (0..1), for a picker. Replaces an earlier preview. */
    fun preview(soundKey: String, volume: Float)
    fun stopPreview()
}

object NoSoundPlayer : SoundPlayer {
    override val playing: StateFlow<String?> = MutableStateFlow(null)
    override fun preview(soundKey: String, volume: Float) = Unit
    override fun stopPreview() = Unit
}
