package app.focustasks.feature.sound

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.focustasks.R

object SoundTags {
    const val FOCUS_ALARM = "sound_focus_alarm"
    const val BREAK_ALARM = "sound_break_alarm"
    const val ALARM_LIST = "sound_alarm_list"
    const val ALARM_VOLUME = "sound_alarm_volume"
    const val VIBRATE = "sound_vibrate"
    const val WHITE_NOISE = "sound_white_noise"
    const val SPEAK = "sound_speak"
    const val NOISE_GRID = "sound_noise_grid"
    const val NOISE_VOLUME = "sound_noise_volume"
    const val DURING_BREAKS = "sound_during_breaks"

    fun alarm(key: String) = "sound_alarm_$key"
    fun noise(key: String?) = "sound_noise_${key ?: "off"}"
}

/** A titled 0..1 slider. [onCommit] gets the value when the finger lifts. */
@Composable
fun VolumeSlider(label: String, value: Float, onCommit: (Float) -> Unit, modifier: Modifier = Modifier) {
    val state = rememberSliderState(value)
    LaunchedEffect(value) { state.value = value }
    Text(label, style = MaterialTheme.typography.bodyLarge)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(R.drawable.ic_volume_up),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Slider(
            state = state,
            onValueChange = { state.value = it },
            onValueChangeFinished = { onCommit(state.value) },
            modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        )
    }
}

/** A preview must not keep playing once the screen is gone or hidden. */
@Composable
fun StopPreviewOnLeave(stop: () -> Unit) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stop() }
    DisposableEffect(Unit) { onDispose { stop() } }
}

