package app.focustasks.feature.sound

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.SettingsRepository
import app.focustasks.data.settings.SoundSettings
import app.focustasks.data.settings.TimerSettings
import app.focustasks.domain.timer.TimerPhase
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Both sound screens. Changes are saved at once and heard at once. */
class SoundViewModel(
    private val settings: SettingsRepository,
    private val player: SoundPlayer,
) : ViewModel() {
    val state: StateFlow<AppSettings> = settings.settings

    private fun sound(change: SoundSettings.() -> SoundSettings) {
        viewModelScope.launch { settings.update { it.copy(sound = it.sound.change()) } }
    }

    private fun timer(change: TimerSettings.() -> TimerSettings) {
        viewModelScope.launch { settings.update { it.copy(timer = it.timer.change()) } }
    }

    fun setAlarm(forBreak: Boolean, key: String) {
        sound { if (forBreak) copy(breakEndSound = key) else copy(focusEndSound = key) }
        player.preview(key, state.value.sound.alarmVolume)
    }

    fun setAlarmVolume(volume: Float) = sound { copy(alarmVolume = volume) }

    /** Lets the user hear the level they just chose. */
    fun previewAlarmVolume(volume: Float) {
        Alarm.resolve(state.value.sound.focusEndSound, TimerPhase.FOCUS)?.let { player.preview(it.key, volume) }
    }

    fun setVibrate(on: Boolean) = sound { copy(vibrate = on) }

    fun setNoise(noise: Noise?) {
        viewModelScope.launch {
            settings.update { it.copy(sound = it.sound.copy(ambientSound = noise?.key)) }
            if (noise == null) player.stopPreview() else player.preview(noise.key, state.value.sound.ambientVolume)
        }
    }

    fun setNoiseVolume(volume: Float) {
        sound { copy(ambientVolume = volume) }
        Noise.of(state.value.sound.ambientSound)?.let { player.preview(it.key, volume) }
    }

    fun setDuringBreaks(on: Boolean) = sound { copy(ambientDuringBreaks = on) }
    fun setSpeak(on: Boolean) = timer { copy(speakRemaining = on) }
    fun setSpeakEvery(minutes: Int) = timer { copy(speakEveryMinutes = minutes) }

    fun stopPreview() = player.stopPreview()

    override fun onCleared() = player.stopPreview()
}
