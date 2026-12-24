package app.focustasks.feature.timer.floating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.domain.timer.TimerState
import app.focustasks.feature.timer.TimerTags
import app.focustasks.feature.timer.phaseColors
import app.focustasks.feature.timer.reading
import app.focustasks.feature.timer.rememberNow

@Composable
fun FloatingTimerContent(state: TimerState, onOpen: () -> Unit, onToggle: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val reading = state.reading(rememberNow(state))
    val colors = phaseColors(state.phase)
    Surface(
        onClick = onOpen,
        shape = CircleShape,
        color = colors.container,
        contentColor = colors.onContainer,
        modifier = modifier.testTag(TimerTags.FLOATING),
    ) {
        Row(
            Modifier.padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            reading.progress?.let {
                CircularWavyProgressIndicator(progress = { it }, color = colors.accent, trackColor = colors.track, modifier = Modifier.size(28.dp))
            }
            Text(reading.text, style = MaterialTheme.typography.titleLargeEmphasized.tabularDigits())
            Row {
                IconButton(onClick = onToggle, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        painterResource(if (state.isRunning) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill),
                        stringResource(if (state.isRunning) R.string.timer_pause else R.string.timer_resume),
                    )
                }
                IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.timer_floating_close))
                }
            }
        }
    }
}
