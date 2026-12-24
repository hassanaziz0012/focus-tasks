package app.focustasks.feature.timer

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.TimeStamp
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.appViewModel

/** Large clock without any app chrome. */
@Composable
fun FullScreenTimerRoute(navigator: Navigator) {
    val viewModel = appViewModel { TimerViewModel(it) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    DisposableEffect(activity) {
        val window = activity?.window ?: return@DisposableEffect onDispose {}
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            bars.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    AskForTimerNotifications(state.timer.isActive)
    TimerBackdrop(state.settings.background, Modifier.fillMaxSize()) {
        FullScreenTimerScreen(
            state = state,
            now = rememberNow(state.timer),
            actions = TimerActions(
                onStart = { viewModel.start(state.timer.phase) },
                onPause = viewModel::pause,
                onResume = viewModel::resume,
                onSkip = viewModel::skip,
                onStop = viewModel::stop,
                onExtend = viewModel::extend,
            ),
            onRotate = {
                activity?.requestedOrientation =
                    if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            },
            onExit = navigator::back,
        )
    }
}

/** A tap anywhere hides or shows everything but the clock. */
@Composable
fun FullScreenTimerScreen(state: TimerUiState, now: TimeStamp, actions: TimerActions, onRotate: () -> Unit, onExit: () -> Unit) {
    val timer = state.timer
    var controls by rememberSaveable { mutableStateOf(true) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val clock: @Composable (Modifier) -> Unit = { modifier ->
        TimerClock(state.settings.clockStyle, timer.reading(now, state.upcomingMillis), timer.phase, modifier)
    }
    Box(
        Modifier
            .fillMaxSize()
            // Not `clickable`: screen readers keep the buttons and need no way to hide them.
            .pointerInput(Unit) { detectTapGestures { controls = !controls } }
            .safeDrawingPadding()
            .padding(16.dp),
    ) {
        if (landscape) {
            // The clock takes the height, or beside the buttons the width that is left.
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                clock(Modifier.weight(1f).padding(start = 24.dp, end = 24.dp).fillMaxSize())
                AnimatedVisibility(controls, enter = fadeIn(fade), exit = fadeOut(fade)) {
                    Column(
                        Modifier.weight(1f, fill = false).padding(end = 24.dp),
                        Arrangement.spacedBy(24.dp),
                        Alignment.CenterHorizontally,
                    ) {
                        Titles(state)
                        TimerControls(state, now, actions)
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(0.4f))
                Titles(state)
                clock(Modifier.weight(3f).fillMaxWidth().padding(horizontal = 8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    androidx.compose.animation.AnimatedVisibility(controls, enter = fadeIn(fade), exit = fadeOut(fade)) {
                        TimerControls(state, now, actions)
                    }
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(controls, Modifier.fillMaxWidth(), enter = fadeIn(fade), exit = fadeOut(fade)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                IconButton(onExit, shapes = IconButtonDefaults.shapes(), modifier = Modifier.testTag(TimerTags.EXIT_FULL_SCREEN)) {
                    Icon(painterResource(R.drawable.ic_fullscreen_exit), stringResource(R.string.timer_exit_full_screen))
                }
                IconButton(onRotate, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_screen_rotation), stringResource(R.string.timer_rotate))
                }
            }
        }
    }
}

@Composable
private fun Titles(state: TimerUiState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(state.timer.headline), style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center, modifier = Modifier.testTag(TimerTags.PHASE))
        state.task?.let {
            Text(it.displayTitle, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
