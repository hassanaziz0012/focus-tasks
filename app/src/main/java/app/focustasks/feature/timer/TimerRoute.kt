package app.focustasks.feature.timer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.core.nav.AmbientSoundDest
import app.focustasks.core.nav.FullScreenTimerDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.TimerSettingsDest
import app.focustasks.core.ui.appViewModel
import app.focustasks.feature.rewards.SessionPlant
import app.focustasks.feature.strict.StrictModeChip

/** The timer tab. */
@Composable
fun TimerRoute(navigator: Navigator) {
    val viewModel = appViewModel { TimerViewModel(it) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val fixAlarms = rememberAlarmFix()
    AskForTimerNotifications(state.timer.isActive)

    TimerBackdrop(state.settings.background, Modifier.fillMaxSize()) {
        TimerScreen(
            state = state,
            now = rememberNow(state.timer),
            alarmsMayBeLate = fixAlarms != null,
            strictChip = { StrictModeChip(navigator) },
            plant = {
                SessionPlant(Modifier.size(52.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(6.dp))
            },
            actions = TimerActions(
                onStart = {
                    viewModel.start(state.timer.phase)
                    if (state.settings.fullScreenOnStart && state.timer.isFocus) navigator.navigate(FullScreenTimerDest)
                },
                onPause = viewModel::pause,
                onResume = viewModel::resume,
                onSkip = viewModel::skip,
                onStop = viewModel::stop,
                onExtend = viewModel::extend,
                onMode = viewModel::setMode,
                onLength = viewModel::setMinutes,
                onPickTask = { picking = true },
                onTaskCompleted = viewModel::setTaskCompleted,
                onFullScreen = { navigator.navigate(FullScreenTimerDest) },
                onSound = { navigator.navigate(AmbientSoundDest) },
                onSettings = { navigator.navigate(TimerSettingsDest) },
                onFixAlarms = { fixAlarms?.invoke() },
            ),
        )
    }

    if (picking) {
        val tasks by viewModel.tasks.collectAsStateWithLifecycle(null)
        TaskPickerSheet(
            tasks = tasks,
            linked = state.timer.link,
            onPick = {
                viewModel.link(it)
                picking = false
            },
            onCreate = {
                viewModel.createAndLink(it)
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}
