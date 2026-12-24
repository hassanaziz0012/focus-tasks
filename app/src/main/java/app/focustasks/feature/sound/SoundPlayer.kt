package app.focustasks.feature.sound

import kotlinx.coroutines.flow.StateFlow

/** What other features may ask of the sound feature. It starts and stops with the timer by itself. */
interface SoundPlayer {
    /** Key of the white noise that is audible right now, else null. */
    val playing: StateFlow<String?>

    /** True while an end-of-phase alarm rings. The timer keeps its foreground service until this is false. */
    val alarmSounding: StateFlow<Boolean>

    /** Plays a sound once, at the given volume (0..1), for a picker. Replaces an earlier preview. */
    fun preview(soundKey: String, volume: Float)
    fun stopPreview()

    /** A short interface sound. Follows the ringer, so it is quiet on a silenced phone. */
    fun cue(cue: SoundCue)
}
