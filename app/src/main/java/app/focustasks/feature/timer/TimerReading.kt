package app.focustasks.feature.timer

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.focustasks.R
import app.focustasks.core.TimeStamp
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.formatCountdown
import app.focustasks.core.ui.formatElapsed
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import kotlinx.coroutines.delay

@get:StringRes
val TimerPhase.label: Int
    get() = when (this) {
        TimerPhase.FOCUS -> R.string.timer_phase_focus
        TimerPhase.SHORT_BREAK -> R.string.timer_phase_short_break
        TimerPhase.LONG_BREAK -> R.string.timer_phase_long_break
    }

/** What a clock shows at one moment. */
data class TimerReading(
    val text: String,
    /** Millis shown: left, or passed when counting up. */
    val millis: Long,
    /** 0..1 done; null when counting up. */
    val progress: Float?,
    val countUp: Boolean,
    val running: Boolean,
)

/** [upcomingMillis] is shown while nothing is active. */
fun TimerState.reading(now: TimeStamp, upcomingMillis: Long = 0): TimerReading {
    val countUp = isFocus && mode == TimerMode.COUNT_UP
    val millis = when {
        countUp -> if (isActive) elapsedMillis(now) else 0
        isActive -> remainingMillis(now)
        else -> upcomingMillis
    }
    return TimerReading(
        text = if (countUp) formatElapsed(millis) else formatCountdown(millis),
        millis = millis,
        progress = if (countUp) null else if (isActive) progress(now) else 0f,
        countUp = countUp,
        running = isRunning,
    )
}

/** The current time, renewed whenever the seconds on a clock for [state] change and only while it is visible. */
@Composable
fun rememberNow(state: TimerState): TimeStamp {
    val time = LocalAppContainer.current.time
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(state) { mutableStateOf(time.stamp()) }
    LaunchedEffect(state, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            now = time.stamp()
            while (state.isRunning) {
                val untilNext = if (state.targetMillis > 0) state.remainingMillis(now) % 1_000 else 1_000 - state.elapsedMillis(now) % 1_000
                delay(untilNext + 1)
                now = time.stamp()
            }
        }
    }
    return now
}

/** Said by TalkBack instead of the digits, which would change every second. */
@Composable
@ReadOnlyComposable
fun TimerReading.spoken(): String {
    val minutes = (if (countUp) millis else millis + 59_999) / 60_000
    return stringResource(if (countUp) R.string.timer_spoken_passed else R.string.timer_spoken_left, minutes)
}

/** Focus and breaks have their own colours everywhere the timer appears. */
data class PhaseColors(val accent: Color, val onAccent: Color, val container: Color, val onContainer: Color, val track: Color)

@Composable
@ReadOnlyComposable
fun phaseColors(phase: TimerPhase): PhaseColors = MaterialTheme.colorScheme.let {
    when (phase) {
        TimerPhase.FOCUS -> PhaseColors(it.primary, it.onPrimary, it.primaryContainer, it.onPrimaryContainer, it.primary.copy(alpha = 0.2f))
        TimerPhase.SHORT_BREAK -> PhaseColors(it.tertiary, it.onTertiary, it.tertiaryContainer, it.onTertiaryContainer, it.tertiary.copy(alpha = 0.2f))
        TimerPhase.LONG_BREAK -> PhaseColors(it.secondary, it.onSecondary, it.secondaryContainer, it.onSecondaryContainer, it.secondary.copy(alpha = 0.2f))
    }
}
