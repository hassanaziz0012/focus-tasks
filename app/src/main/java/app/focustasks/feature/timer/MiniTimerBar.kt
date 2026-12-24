package app.focustasks.feature.timer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStatus
import kotlinx.coroutines.launch

/** Whether [MiniTimerBar] takes space, for the insets of what is around it. */
@Composable
fun isMiniTimerVisible(): Boolean {
    val timer by LocalAppContainer.current.focusController.state.collectAsStateWithLifecycle()
    return timer.status != TimerStatus.IDLE
}

/** Shown above the navigation bar on every screen but the timer's. Takes no space while the timer is idle. */
@Composable
fun MiniTimerBar(navigator: Navigator, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val controller = container.focusController
    val timer by controller.state.collectAsStateWithLifecycle()
    val task by container.timerModule.linkedTask.collectAsStateWithLifecycle()
    fun act(block: suspend () -> Unit) {
        container.appScope.launch { block() }
    }
    val size = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    AnimatedVisibility(
        timer.status != TimerStatus.IDLE,
        enter = fadeIn(fade) + expandVertically(size),
        exit = fadeOut(fade) + shrinkVertically(size),
    ) {
        MiniTimer(
            timer = timer,
            task = task,
            onOpen = { navigator.navigate(TimerDest) },
            onToggle = {
                act {
                    when {
                        timer.isRunning -> controller.pause()
                        timer.isPaused -> controller.resume()
                        else -> controller.start(timer.phase)
                    }
                }
            },
            onDismiss = { act { controller.stop() } },
            modifier = modifier,
        )
    }
}

@Composable
fun MiniTimer(
    timer: TimerState,
    task: LinkedTask?,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = phaseColors(timer.phase)
    val reading = timer.reading(rememberNow(timer))
    val spoken = reading.spoken()
    Surface(
        onClick = onOpen,
        color = colors.container,
        contentColor = colors.onContainer,
        shape = MaterialTheme.shapes.largeIncreased,
        modifier = modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().testTag(TimerTags.MINI),
    ) {
        Column {
            Row(
                Modifier.heightIn(min = 60.dp).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (timer.isActive) {
                    Text(
                        reading.text,
                        style = MaterialTheme.typography.headlineSmallEmphasized.tabularDigits(),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(timer.headline), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val lines = if (LocalDensity.current.fontScale > 1.3f) 2 else 1
                    task?.let { Text(it.displayTitle, style = MaterialTheme.typography.bodyMedium, maxLines = lines, overflow = TextOverflow.Ellipsis) }
                }
                if (!timer.isActive) {
                    IconButton(onDismiss, shapes = IconButtonDefaults.shapes(), modifier = Modifier.testTag(TimerTags.MINI_DISMISS)) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.timer_mini_dismiss))
                    }
                }
                FilledIconButton(
                    onClick = onToggle,
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledIconButtonColors(colors.accent, colors.onAccent),
                    modifier = Modifier.testTag(TimerTags.MINI_TOGGLE),
                ) {
                    Icon(
                        painterResource(if (timer.isRunning) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill),
                        stringResource(
                            when {
                                timer.isRunning -> R.string.timer_pause
                                timer.isPaused -> R.string.timer_resume
                                timer.isFocus -> R.string.timer_start_focus
                                else -> R.string.timer_start_break
                            },
                        ),
                    )
                }
            }
            if (timer.isActive) {
                reading.progress?.let { progress ->
                    LinearWavyProgressIndicator(
                        progress = { progress },
                        color = colors.accent,
                        trackColor = colors.track,
                        amplitude = { if (timer.isRunning) 1f else 0f },
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp).clearAndSetSemantics {},
                    )
                }
            }
        }
    }
}
