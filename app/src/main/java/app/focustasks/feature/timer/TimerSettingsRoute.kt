package app.focustasks.feature.timer

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.BoxRow
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.DurationPickerDialog
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.components.PermissionExplainerSheet
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.data.settings.ClockStyle
import app.focustasks.data.settings.TimerSettings
import app.focustasks.domain.timer.TimerPhase
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** What the timer becomes when the user goes to another app. Stored as two switches of which at most one is on. */
enum class LeaveBehaviour { NOTHING, PICTURE_IN_PICTURE, FLOATING }

val TimerSettings.leaveBehaviour: LeaveBehaviour
    get() = when {
        floatingTimer -> LeaveBehaviour.FLOATING
        pictureInPicture -> LeaveBehaviour.PICTURE_IN_PICTURE
        else -> LeaveBehaviour.NOTHING
    }

fun TimerSettings.with(leave: LeaveBehaviour): TimerSettings =
    copy(pictureInPicture = leave == LeaveBehaviour.PICTURE_IN_PICTURE, floatingTimer = leave == LeaveBehaviour.FLOATING)

/** Lengths, auto-start, clock style and the rest of `TimerSettings`. */
@Composable
fun TimerSettingsRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    fun update(change: (TimerSettings) -> TimerSettings) {
        container.appScope.launch { container.settings.update { it.copy(timer = change(it.timer)) } }
    }

    var explainOverlay by rememberSaveable { mutableStateOf(false) }
    var waitingForOverlay by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (waitingForOverlay && AppPermission.OVERLAY.isGranted(context)) {
            waitingForOverlay = false
            update { it.with(LeaveBehaviour.FLOATING) }
        }
        onPauseOrDispose {}
    }

    TimerSettingsScreen(
        settings = settings.timer,
        // Changes apply to what is stored by then, so two quick taps do not undo each other.
        onChange = { change ->
            val turnsOn = !settings.timer.floatingTimer && change(settings.timer).floatingTimer
            if (turnsOn && !AppPermission.OVERLAY.isGranted(context)) explainOverlay = true else update(change)
        },
        onBack = navigator::back,
    )

    if (explainOverlay) {
        PermissionExplainerSheet(
            icon = R.drawable.ic_picture_in_picture_alt,
            title = stringResource(R.string.timer_overlay_title),
            why = stringResource(R.string.timer_overlay_why),
            ifDenied = stringResource(R.string.timer_overlay_denied),
            onContinue = {
                explainOverlay = false
                waitingForOverlay = true
                context.open(AppPermission.OVERLAY.settingsIntent(context))
            },
            onDismiss = { explainOverlay = false },
        )
    }
}

private typealias Change = ((TimerSettings) -> TimerSettings) -> Unit

private typealias SettingRow = @Composable (RowPosition) -> Unit

@Composable
fun TimerSettingsScreen(settings: TimerSettings, onChange: ((TimerSettings) -> TimerSettings) -> Unit, onBack: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf<TimerPhase?>(null) }
    AppScaffold(stringResource(R.string.timer_settings_title), onBack = onBack) { padding ->
        Box(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.testTag(TimerTags.SETTINGS_LIST).verticalScroll(rememberScrollState())
                    .padding(bottom = padding.calculateBottomPadding() + 24.dp)
                    .widthIn(max = ContentMaxWidth),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SectionHeader(stringResource(R.string.timer_settings_lengths))
                RowGroup(TimerPhase.entries.map { phase -> lengthRow(phase, settings) { editing = phase } })
                BreakSection(settings, onChange)
                FocusSection(settings, onChange)
                LeaveSection(settings, onChange)
                LookSection(settings, onChange)
            }
        }
    }
    editing?.let { phase ->
        DurationPickerDialog(
            title = stringResource(phase.label),
            initialMinutes = settings.minutesOf(phase),
            onPick = { minutes ->
                onChange { it.withMinutes(phase, minutes) }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

fun TimerSettings.withMinutes(phase: TimerPhase, minutes: Int): TimerSettings = when (phase) {
    TimerPhase.FOCUS -> copy(pomodoroMinutes = minutes)
    TimerPhase.SHORT_BREAK -> copy(shortBreakMinutes = minutes)
    TimerPhase.LONG_BREAK -> copy(longBreakMinutes = minutes)
}

private fun lengthRow(phase: TimerPhase, settings: TimerSettings, onClick: () -> Unit): SettingRow = { position ->
    LinkRow(
        position,
        stringResource(if (phase == TimerPhase.FOCUS) R.string.timer_settings_pomodoro else phase.label),
        onClick = onClick,
        value = stringResource(R.string.duration_minutes, settings.minutesOf(phase)),
        modifier = Modifier.testTag(TimerTags.setting(phase.name)),
    )
}

private fun switchRow(@StringRes title: Int, checked: Boolean, tag: String, @StringRes summary: Int? = null, onCheckedChange: (Boolean) -> Unit): SettingRow =
    { position ->
        SwitchRow(
            position,
            stringResource(title),
            checked,
            onCheckedChange,
            Modifier.testTag(TimerTags.setting(tag)),
            summary = summary?.let { stringResource(it) },
        )
    }

@OptIn(ExperimentalLayoutApi::class)
private fun stepperRow(@StringRes title: Int, value: Int, range: IntRange, @StringRes unit: Int, tag: String, onChange: (Int) -> Unit): SettingRow =
    { position ->
        BoxRow(position, Modifier.testTag(TimerTags.setting(tag))) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                NumberStepper(value, onChange, range, stringResource(title), valueText = stringResource(unit, value))
            }
        }
    }

@Composable
private fun BreakSection(settings: TimerSettings, onChange: Change) {
    SectionHeader(stringResource(R.string.timer_settings_flow))
    val rows = buildList {
        add(
            switchRow(R.string.timer_settings_breaks, settings.breaksEnabled, "breaks", R.string.timer_settings_breaks_summary) { on ->
                onChange { it.copy(breaksEnabled = on) }
            },
        )
        if (settings.breaksEnabled) {
            add(
                stepperRow(R.string.timer_settings_long_break_every, settings.longBreakEvery, 2..12, R.string.timer_settings_pomodoros, "long_break_every") { n ->
                    onChange { it.copy(longBreakEvery = n) }
                },
            )
            add(
                switchRow(R.string.timer_settings_auto_breaks, settings.autoStartBreaks, "auto_breaks") { on ->
                    onChange { it.copy(autoStartBreaks = on) }
                },
            )
        }
        add(
            switchRow(
                R.string.timer_settings_auto_focus,
                settings.autoStartPomodoros,
                "auto_focus",
                R.string.timer_settings_auto_focus_summary.takeIf { settings.breaksEnabled },
            ) { on -> onChange { it.copy(autoStartPomodoros = on) } },
        )
    }
    RowGroup(rows)
}

@Composable
private fun FocusSection(settings: TimerSettings, onChange: Change) {
    SectionHeader(stringResource(R.string.timer_settings_during))
    val rows = buildList {
        add(
            stepperRow(R.string.timer_settings_extend, settings.extendMinutes, 1..30, R.string.duration_minutes, "extend") { n ->
                onChange { it.copy(extendMinutes = n) }
            },
        )
        add(
            switchRow(R.string.timer_settings_confirm, settings.confirmStop, "confirm", R.string.timer_settings_confirm_summary) { on ->
                onChange { it.copy(confirmStop = on) }
            },
        )
        add(switchRow(R.string.timer_settings_keep_screen, settings.keepScreenOn, "keep_screen") { on -> onChange { it.copy(keepScreenOn = on) } })
        add(
            switchRow(R.string.timer_settings_auto_full_screen, settings.fullScreenOnStart, "auto_full_screen") { on ->
                onChange { it.copy(fullScreenOnStart = on) }
            },
        )
        add(switchRow(R.string.timer_settings_warning, settings.endWarning, "warning") { on -> onChange { it.copy(endWarning = on) } })
        if (settings.endWarning) {
            add(
                stepperRow(R.string.timer_settings_warning_minutes, settings.endWarningMinutes, 1..15, R.string.duration_minutes, "warning_minutes") { n ->
                    onChange { it.copy(endWarningMinutes = n) }
                },
            )
        }
    }
    RowGroup(rows)
}

@Composable
private fun LeaveSection(settings: TimerSettings, onChange: Change) {
    SectionHeader(stringResource(R.string.timer_settings_leave))
    val leave = settings.leaveBehaviour
    val rows = buildList<SettingRow> {
        add { position ->
            BoxRow(position, Modifier.testTag(TimerTags.setting("leave"))) {
                ChoiceGroup(LeaveBehaviour.entries, leave, { chosen -> onChange { it.with(chosen) } }) {
                    stringResource(
                        when (it) {
                            LeaveBehaviour.NOTHING -> R.string.timer_settings_leave_none
                            LeaveBehaviour.PICTURE_IN_PICTURE -> R.string.timer_settings_leave_pip
                            LeaveBehaviour.FLOATING -> R.string.timer_settings_leave_floating
                        },
                    )
                }
                Text(
                    stringResource(
                        when (leave) {
                            LeaveBehaviour.NOTHING -> R.string.timer_settings_leave_none_summary
                            LeaveBehaviour.PICTURE_IN_PICTURE -> R.string.timer_settings_leave_pip_summary
                            LeaveBehaviour.FLOATING -> R.string.timer_settings_leave_floating_summary
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        if (leave == LeaveBehaviour.FLOATING) add { position -> BoxRow(position) { OpacitySlider(settings.floatingTimerOpacity, onChange) } }
    }
    RowGroup(rows)
}

@Composable
private fun OpacitySlider(opacity: Float, onChange: Change) {
    val title = stringResource(R.string.timer_settings_opacity)
    val slider = rememberSliderState(opacity, 0, 0.2f..1f)
    Row {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.timer_settings_percent, (slider.value * 100).roundToInt()))
    }
    Slider(
        slider,
        onValueChange = { slider.value = it },
        modifier = Modifier.testTag(TimerTags.setting("opacity")).semantics { contentDescription = title },
        onValueChangeFinished = {
            val chosen = slider.value
            onChange { it.copy(floatingTimerOpacity = chosen) }
        },
    )
}

@Composable
private fun LookSection(settings: TimerSettings, onChange: Change) {
    SectionHeader(stringResource(R.string.timer_settings_look))
    val rows = listOf<SettingRow>(
        { position ->
            BoxRow(position) {
                Text(stringResource(R.string.timer_settings_clock), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                Options {
                    ClockStyle.entries.forEach { style ->
                        Option(style == settings.clockStyle, stringResource(style.label), "clock_${style.name}", { onChange { it.copy(clockStyle = style) } }) {
                            Box(
                                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(10.dp).clearAndSetSemantics {},
                                contentAlignment = Alignment.Center,
                            ) { TimerClock(style, SampleReading, TimerPhase.FOCUS, Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        },
        { position ->
            BoxRow(position) {
                Text(stringResource(R.string.timer_settings_background), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                Options {
                    Option(
                        TimerBackground.of(settings.background) == null,
                        stringResource(R.string.timer_background_none),
                        "background_none",
                        { onChange { it.copy(background = "none") } },
                    ) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) }
                    TimerBackground.entries.forEach { background ->
                        Option(
                            background.key == settings.background,
                            stringResource(background.label),
                            "background_${background.key}",
                            { onChange { it.copy(background = background.key) } },
                        ) { BackgroundPicture(background, Modifier.fillMaxSize()) }
                    }
                }
            }
        },
    )
    RowGroup(rows)
}

private val SampleReading = TimerReading("25:00", 25 * 60_000, 0.7f, countUp = false, running = true)

@get:StringRes
private val ClockStyle.label: Int
    get() = when (this) {
        ClockStyle.RING -> R.string.timer_clock_ring
        ClockStyle.DOTS -> R.string.timer_clock_dots
        ClockStyle.PLAIN -> R.string.timer_clock_plain
        ClockStyle.FLIP -> R.string.timer_clock_flip
    }

@Composable
private fun Options(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

/** A picture to choose. The chosen one gets rounder and a check mark. */
@Composable
private fun Option(selected: Boolean, name: String, tag: String, onSelect: () -> Unit, picture: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = if (selected) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.medium
    Column(
        Modifier.width(96.dp).clip(MaterialTheme.shapes.medium).selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .testTag(TimerTags.setting(tag)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(96.dp, 120.dp).clip(shape)
                .border(if (selected) 3.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant, shape),
        ) {
            picture()
            if (selected) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp).background(colors.primary, MaterialTheme.shapes.small)
                        .padding(2.dp).size(18.dp),
                )
            }
        }
        Text(
            name,
            style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}
