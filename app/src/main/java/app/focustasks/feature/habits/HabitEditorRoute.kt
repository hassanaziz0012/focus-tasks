package app.focustasks.feature.habits

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.AppTimePickerDialog
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.ColorPicker
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.IconPicker
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.components.PermissionExplainerSheet
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.timeText
import app.focustasks.data.db.HabitFocusLink
import app.focustasks.data.db.HabitSchedule
import app.focustasks.domain.habits.HabitRules
import java.time.format.TextStyle

/** Creates a habit when [habitId] is null. */
@Composable
fun HabitEditorRoute(habitId: Long?, navigator: Navigator) {
    val viewModel = appViewModel(key = "habit-editor-$habitId") { HabitEditorViewModel(it, habitId) }
    val context = LocalContext.current
    var explain by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    HabitEditorScreen(
        isNew = habitId == null,
        form = viewModel.form,
        choices = viewModel.choices,
        onChange = { next ->
            if (next.reminders.size > viewModel.form.reminders.size && !AppPermission.NOTIFICATIONS.isGranted(context)) explain = true
            viewModel.edit(next)
        },
        onSave = { viewModel.save(navigator::back) },
        onBack = navigator::back,
    )
    if (explain) {
        PermissionExplainerSheet(
            icon = R.drawable.ic_notifications,
            title = stringResource(R.string.habit_permission_title),
            why = stringResource(R.string.habit_permission_why),
            ifDenied = stringResource(R.string.habit_permission_denied),
            onContinue = {
                explain = false
                val runtime = AppPermission.NOTIFICATIONS.runtimePermission
                if (runtime != null) {
                    request.launch(runtime)
                } else {
                    runCatching { context.startActivity(AppPermission.NOTIFICATIONS.settingsIntent(context)) }
                }
            },
            onDismiss = { explain = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitEditorScreen(
    isNew: Boolean,
    form: HabitForm,
    choices: Map<HabitFocusLink, List<LinkChoice>>,
    onChange: (HabitForm) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    var pickTime by remember { mutableStateOf(false) }
    AppScaffold(
        title = stringResource(if (isNew) R.string.habit_new else R.string.habit_edit),
        onBack = onBack,
        bottomBar = {
            Button(
                onClick = onSave,
                enabled = form.canSave,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().imePadding().padding(16.dp).testTag(HabitTags.SAVE),
            ) { Text(stringResource(R.string.action_save)) }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).testTag(HabitTags.EDITOR),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val inset = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                OutlinedTextField(
                    value = form.name,
                    onValueChange = { onChange(form.copy(name = it)) },
                    label = { Text(stringResource(R.string.habit_name)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    singleLine = true,
                    modifier = inset.testTag(HabitTags.NAME),
                )
                OutlinedTextField(
                    value = form.note,
                    onValueChange = { onChange(form.copy(note = it)) },
                    label = { Text(stringResource(R.string.habit_note)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = inset,
                )

                SectionHeader(stringResource(R.string.habit_schedule))
                ChoiceGroup(HabitSchedule.entries, form.schedule, { onChange(form.copy(schedule = it)) }, inset) {
                    stringResource(
                        when (it) {
                            HabitSchedule.DAILY -> R.string.habit_schedule_daily
                            HabitSchedule.WEEKDAYS -> R.string.habit_schedule_days
                            HabitSchedule.TIMES_PER_WEEK -> R.string.habit_schedule_weekly
                        },
                    )
                }
                if (form.schedule == HabitSchedule.WEEKDAYS) {
                    val locale = LocalConfiguration.current.locales[0]
                    FlowRow(inset, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        java.time.DayOfWeek.entries.forEach { day ->
                            val name = day.getDisplayName(TextStyle.FULL, locale)
                            ToggleButton(
                                checked = day in form.weekdays,
                                onCheckedChange = { onChange(form.copy(weekdays = HabitRules.toggle(form.weekdays, day))) },
                                modifier = Modifier.semantics { contentDescription = name },
                            ) { Text(day.getDisplayName(TextStyle.SHORT, locale)) }
                        }
                    }
                }
                if (form.schedule == HabitSchedule.TIMES_PER_WEEK) {
                    NumberStepper(
                        value = form.timesPerWeek,
                        onValueChange = { onChange(form.copy(timesPerWeek = it)) },
                        range = 1..7,
                        label = stringResource(R.string.habit_schedule_weekly),
                        valueText = stringResource(R.string.habit_times_week, form.timesPerWeek),
                        modifier = inset,
                    )
                }

                SectionHeader(stringResource(R.string.habit_goal))
                ChoiceGroup(HabitGoal.entries, form.goal, { onChange(form.copy(goal = it)) }, inset) {
                    stringResource(
                        when (it) {
                            HabitGoal.CHECK -> R.string.habit_goal_check
                            HabitGoal.COUNT -> R.string.habit_goal_count
                            HabitGoal.MINUTES -> R.string.habit_goal_minutes
                        },
                    )
                }
                if (form.goal == HabitGoal.COUNT) {
                    NumberStepper(
                        value = form.count,
                        onValueChange = { onChange(form.copy(count = it)) },
                        range = 2..100,
                        label = stringResource(R.string.habit_goal_count),
                        modifier = inset,
                    )
                    OutlinedTextField(
                        value = form.unit,
                        onValueChange = { onChange(form.copy(unit = it.take(20))) },
                        label = { Text(stringResource(R.string.habit_unit)) },
                        singleLine = true,
                        modifier = inset,
                    )
                }
                if (form.goal == HabitGoal.MINUTES) {
                    NumberStepper(
                        value = form.minutes,
                        onValueChange = { onChange(form.copy(minutes = it)) },
                        range = 5..600,
                        step = 5,
                        label = stringResource(R.string.habit_goal_minutes),
                        valueText = stringResource(R.string.duration_minutes, form.minutes),
                        modifier = inset,
                    )
                }

                SectionHeader(stringResource(R.string.habit_reminders))
                FlowRow(inset, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    form.reminders.forEach { minute ->
                        val time = timeText(minute)
                        InputChip(
                            selected = false,
                            onClick = { onChange(form.copy(reminders = form.reminders - minute)) },
                            label = { Text(time) },
                            trailingIcon = {
                                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.habit_remove_reminder, time))
                            },
                        )
                    }
                    AssistChip(
                        onClick = { pickTime = true },
                        label = { Text(stringResource(R.string.habit_add_reminder)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                        modifier = Modifier.testTag(HabitTags.ADD_REMINDER),
                    )
                }

                SectionHeader(stringResource(R.string.habit_focus_link))
                Text(stringResource(R.string.habit_focus_hint), inset, style = MaterialTheme.typography.bodySmall)
                FlowRow(inset, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HabitFocusLink.entries.forEach { link ->
                        FilterChip(
                            selected = form.focusLink == link,
                            onClick = { onChange(form.copy(focusLink = link)) },
                            label = {
                                Text(
                                    stringResource(
                                        when (link) {
                                            HabitFocusLink.NONE -> R.string.habit_link_none
                                            HabitFocusLink.ANY -> R.string.habit_link_any
                                            HabitFocusLink.PROJECT -> R.string.habit_link_project
                                            HabitFocusLink.TASK -> R.string.habit_link_task
                                            HabitFocusLink.TAG -> R.string.habit_link_tag
                                        },
                                    ),
                                )
                            },
                        )
                    }
                }
                choices[form.focusLink]?.let { options ->
                    if (options.isEmpty()) {
                        Text(stringResource(R.string.habit_link_empty), inset, style = MaterialTheme.typography.bodyMedium)
                    }
                    FlowRow(inset, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        options.forEach { option ->
                            FilterChip(
                                selected = form.linkedId == option.id,
                                onClick = { onChange(form.copy(linkedId = option.id)) },
                                label = { Text(option.name) },
                            )
                        }
                    }
                }
                if (form.focusLink != HabitFocusLink.NONE && form.goal != HabitGoal.MINUTES) {
                    NumberStepper(
                        value = form.minutesPerCount,
                        onValueChange = { onChange(form.copy(minutesPerCount = it)) },
                        range = 5..240,
                        step = 5,
                        label = stringResource(R.string.habit_minutes_per_count),
                        valueText = stringResource(R.string.habit_minutes_each, form.minutesPerCount),
                        modifier = inset,
                    )
                }

                SectionHeader(stringResource(R.string.habit_color))
                ColorPicker(form.color, { onChange(form.copy(color = it)) }, inset)
                SectionHeader(stringResource(R.string.habit_icon))
                IconPicker(form.icon, { onChange(form.copy(icon = it)) }, inset.padding(bottom = 16.dp))
            }
        }
    }
    if (pickTime) {
        AppTimePickerDialog(
            title = stringResource(R.string.habit_add_reminder),
            initialMinuteOfDay = 9 * 60,
            onPick = {
                pickTime = false
                onChange(form.copy(reminders = (form.reminders + it).distinct().sorted()))
            },
            onDismiss = { pickTime = false },
        )
    }
}
