package app.focustasks.feature.timer

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import app.focustasks.R
import app.focustasks.core.TimeStamp
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.DurationPickerDialog
import app.focustasks.core.ui.durationText
import app.focustasks.core.ui.theme.asContentColor
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStatus

class TimerActions(
    val onStart: () -> Unit = {},
    val onPause: () -> Unit = {},
    val onResume: () -> Unit = {},
    val onSkip: () -> Unit = {},
    val onStop: (keepTime: Boolean) -> Unit = {},
    val onExtend: () -> Unit = {},
    val onMode: (TimerMode) -> Unit = {},
    val onLength: (TimerPhase, Int) -> Unit = { _, _ -> },
    val onPickTask: () -> Unit = {},
    val onTaskCompleted: (Boolean) -> Unit = {},
    val onFullScreen: () -> Unit = {},
    val onSound: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onFixAlarms: () -> Unit = {},
)

@Composable
fun TimerScreen(
    state: TimerUiState,
    now: TimeStamp,
    actions: TimerActions,
    modifier: Modifier = Modifier,
    alarmsMayBeLate: Boolean = false,
    /** From other features: the strict mode chip and, during focus, the growing plant. */
    strictChip: @Composable () -> Unit = {},
    plant: @Composable () -> Unit = {},
) {
    AppScaffold(
        title = stringResource(R.string.timer_title),
        modifier = modifier,
        subtitle = if (state.todayMillis > 0 && LocalDensity.current.fontScale > 1.3f) {
            stringResource(R.string.timer_today_short, durationText(state.todayMillis))
        } else if (state.todayMillis > 0) {
            stringResource(R.string.timer_today, durationText(state.todayMillis), state.todayPomodoros)
        } else {
            stringResource(R.string.timer_today_none)
        },
        actions = {
            TopAction(R.drawable.ic_headphones, stringResource(R.string.timer_sound), TimerTags.SOUND, actions.onSound)
            TopAction(R.drawable.ic_fullscreen, stringResource(R.string.timer_full_screen), TimerTags.FULL_SCREEN, actions.onFullScreen)
            TopAction(R.drawable.ic_tune, stringResource(R.string.timer_settings_title), TimerTags.SETTINGS, actions.onSettings)
        },
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            val height = maxHeight
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    ClockPane(state, now, actions, Modifier.weight(1f).fillMaxHeight().padding(16.dp))
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = height).padding(horizontal = 24.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (alarmsMayBeLate) LateAlarmCard(actions.onFixAlarms)
                        ModeSwitch(state.timer, actions.onMode)
                        PhaseLine(state, strictChip, plant)
                        TaskCard(state.task, actions)
                        TimerControls(state, now, actions)
                    }
                }
            } else {
                val clock = min(maxWidth * 0.82f, height * 0.5f).coerceIn(180.dp, 480.dp)
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (alarmsMayBeLate) LateAlarmCard(actions.onFixAlarms)
                        ModeSwitch(state.timer, actions.onMode)
                        PhaseLine(state, strictChip, plant)
                    }
                    ClockPane(state, now, actions, Modifier.padding(vertical = 16.dp).fillMaxWidth().height(clock))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        TaskCard(state.task, actions)
                        TimerControls(state, now, actions)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopAction(@DrawableRes icon: Int, label: String, tag: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes(), modifier = Modifier.testTag(tag)) {
        Icon(painterResource(icon), contentDescription = label)
    }
}

@Composable
private fun LateAlarmCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().testTag(TimerTags.ALARM_WARNING),
    ) {
        Row(Modifier.padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_alarm), contentDescription = null)
            Text(stringResource(R.string.timer_alarms_banner), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Only while nothing runs: the mode of a running phase cannot change. */
@Composable
private fun ModeSwitch(timer: TimerState, onMode: (TimerMode) -> Unit) {
    AnimatedVisibility(!timer.isActive) {
        ChoiceGroup(TimerMode.entries, timer.mode, onMode, Modifier.widthIn(max = 360.dp)) {
            stringResource(if (it == TimerMode.POMODORO) R.string.timer_mode_pomodoro else R.string.timer_mode_stopwatch)
        }
    }
}

@Composable
private fun PhaseLine(state: TimerUiState, strictChip: @Composable () -> Unit, plant: @Composable () -> Unit) {
    val timer = state.timer
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(timer.headline),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag(TimerTags.PHASE).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (timer.mode == TimerMode.POMODORO && state.settings.breaksEnabled) {
            CycleDots(timer.completedInCycle, state.settings.longBreakEvery, timer)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (timer.isFocus && timer.isActive) plant()
            strictChip()
        }
    }
}

internal val TimerState.headline: Int
    get() = when {
        isPaused -> R.string.timer_paused
        isRunning || status == TimerStatus.IDLE -> phase.label
        phase == TimerPhase.SHORT_BREAK -> R.string.timer_ready_short_break
        phase == TimerPhase.LONG_BREAK -> R.string.timer_ready_long_break
        else -> R.string.timer_ready_focus
    }

/** One mark per pomodoro until the long break. Done ones are filled, the current one is a pill. */
@Composable
private fun CycleDots(done: Int, total: Int, timer: TimerState) {
    val colors = phaseColors(TimerPhase.FOCUS)
    val shown = done.coerceAtMost(total)
    val description = stringResource(R.string.timer_cycle_description, shown, total)
    Row(
        Modifier.clearAndSetSemantics {
            contentDescription = description
            testTag = TimerTags.CYCLE
        },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(total) { index ->
            val current = index == shown && timer.isFocus
            Box(
                Modifier
                    .size(if (current) 28.dp else 10.dp, 10.dp)
                    .background(if (index < shown) colors.accent else if (current) colors.accent.copy(alpha = 0.5f) else colors.track, CircleShape),
            )
        }
    }
}

@Composable
private fun ClockPane(state: TimerUiState, now: TimeStamp, actions: TimerActions, modifier: Modifier) {
    val timer = state.timer
    var editing by rememberSaveable { mutableStateOf(false) }
    val reading = timer.reading(now, state.upcomingMillis)
    val editable = !timer.isActive && !reading.countUp
    Box(modifier, contentAlignment = Alignment.Center) {
        TimerClock(state.settings.clockStyle, reading, timer.phase, Modifier.fillMaxSize())
        if (editable) {
            // A separate target on top, because the clock announces itself as one text.
            val description = stringResource(R.string.timer_change_length)
            Box(
                Modifier.size(200.dp).clip(CircleShape)
                    .clickable(role = Role.Button) { editing = true }
                    .semantics { contentDescription = description }
                    .testTag(TimerTags.setting("clock_length")),
            )
        }
    }
    if (editing) {
        DurationPickerDialog(
            title = stringResource(timer.phase.label),
            initialMinutes = state.settings.minutesOf(timer.phase),
            onPick = {
                actions.onLength(timer.phase, it)
                editing = false
            },
            onDismiss = { editing = false },
        )
    }
}

@Composable
private fun TaskCard(task: LinkedTask?, actions: TimerActions) {
    Surface(
        onClick = actions.onPickTask,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().testTag(TimerTags.TASK),
    ) {
        Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (task == null) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.padding(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.timer_choose_task), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.timer_choose_task_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                IconButton(
                    onClick = { actions.onTaskCompleted(!task.completed) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.testTag(TimerTags.TASK_DONE),
                ) {
                    Icon(
                        painterResource(if (task.completed) R.drawable.ic_check_circle_fill else R.drawable.ic_radio_button_unchecked),
                        stringResource(if (task.completed) R.string.timer_task_reopen else R.string.timer_task_complete),
                        tint = task.projectColor.asContentColor(),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        task.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (task.completed) TextDecoration.LineThrough else null,
                    )
                    Text(
                        listOfNotNull(
                            if (task.subtaskTitle != null) task.title else task.projectName,
                            when {
                                task.estimatedPomodoros > 0 ->
                                    stringResource(R.string.timer_task_pomodoros_of, task.completedPomodoros, task.estimatedPomodoros)
                                task.completedPomodoros > 0 -> stringResource(R.string.timer_task_pomodoros, task.completedPomodoros)
                                else -> null
                            },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = stringResource(R.string.timer_task_change),
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

/** One big button for the obvious next step, small ones around it. Also used by the full-screen clock. */
@Composable
fun TimerControls(state: TimerUiState, now: TimeStamp, actions: TimerActions, modifier: Modifier = Modifier) {
    val timer = state.timer
    val colors = phaseColors(timer.phase)
    var stopping by rememberSaveable { mutableStateOf(false) }

    if (!timer.isActive) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val height = ButtonDefaults.LargeContainerHeight
            Button(
                onClick = actions.onStart,
                shapes = ButtonDefaults.shapesFor(height),
                colors = ButtonDefaults.buttonColors(colors.accent, colors.onAccent),
                contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
                modifier = Modifier.heightIn(height).testTag(TimerTags.START),
            ) {
                Icon(painterResource(R.drawable.ic_play_arrow_fill), contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                Text(
                    stringResource(if (timer.isFocus) R.string.timer_start_focus else R.string.timer_start_break),
                    style = ButtonDefaults.textStyleFor(height),
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            if (!timer.isFocus) {
                TextButton(onClick = actions.onSkip, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag(TimerTags.SKIP)) {
                    Text(stringResource(R.string.timer_skip_break))
                }
            }
        }
        return
    }

    Row(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        SideButton(R.drawable.ic_stop_fill, stringResource(R.string.timer_stop), TimerTags.STOP) {
            when {
                !timer.isFocus -> actions.onStop(false)
                state.settings.confirmStop -> stopping = true
                else -> actions.onStop(true)
            }
        }
        val large = IconButtonDefaults.largeContainerSize(IconButtonDefaults.IconButtonWidthOption.Wide)
        // Round while paused, square while running: the shape says what a tap changes.
        Button(
            onClick = if (timer.isRunning) actions.onPause else actions.onResume,
            shapes = if (timer.isRunning) {
                ButtonDefaults.shapes(shape = RoundedCornerShape(28.dp), pressedShape = CircleShape)
            } else {
                ButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(28.dp))
            },
            colors = ButtonDefaults.buttonColors(colors.accent, colors.onAccent),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            modifier = Modifier.size(large).testTag(if (timer.isRunning) TimerTags.PAUSE else TimerTags.RESUME),
        ) {
            Icon(
                painterResource(if (timer.isRunning) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill),
                stringResource(if (timer.isRunning) R.string.timer_pause else R.string.timer_resume),
                modifier = Modifier.size(40.dp),
            )
        }
        if (timer.targetMillis > 0) {
            val description = stringResource(R.string.timer_extend_description, state.settings.extendMinutes)
            SideButton(null, description, TimerTags.EXTEND, stringResource(R.string.timer_extend_short, state.settings.extendMinutes), actions.onExtend)
        }
        if (!timer.isFocus) SideButton(R.drawable.ic_skip_next_fill, stringResource(R.string.timer_skip_break), TimerTags.SKIP, onClick = actions.onSkip)
    }

    if (stopping) {
        StopDialog(
            focusedMillis = timer.elapsedMillis(now),
            onStop = {
                stopping = false
                actions.onStop(it)
            },
            onDismiss = { stopping = false },
        )
    }
}

@Composable
private fun SideButton(@DrawableRes icon: Int?, label: String, tag: String, text: String = "", onClick: () -> Unit) {
    androidx.compose.material3.FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()).testTag(tag),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), label, Modifier.size(IconButtonDefaults.mediumIconSize))
        } else {
            Text(text, Modifier.semantics { contentDescription = label }, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, softWrap = false)
        }
    }
}

/** Stopping early is where time gets lost, so both outcomes are spelled out. */
@Composable
private fun StopDialog(focusedMillis: Long, onStop: (keepTime: Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.timer_stop_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (focusedMillis < 60_000) {
                        stringResource(R.string.timer_stop_text_short)
                    } else {
                        stringResource(R.string.timer_stop_text, durationText(focusedMillis))
                    },
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Button({ onStop(true) }, ButtonDefaults.shapes(), Modifier.fillMaxWidth().testTag(TimerTags.STOP_KEEP)) {
                    Text(stringResource(R.string.timer_stop_keep))
                }
                OutlinedButton(
                    { onStop(false) },
                    ButtonDefaults.shapes(),
                    Modifier.fillMaxWidth().testTag(TimerTags.STOP_DISCARD),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.timer_stop_discard)) }
            }
        },
        confirmButton = {
            TextButton(onDismiss, ButtonDefaults.shapes(), Modifier.testTag(TimerTags.STOP_CANCEL)) { Text(stringResource(R.string.timer_stop_cancel)) }
        },
    )
}
