@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.focustasks.feature.tasks

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.AppIcon
import app.focustasks.core.ui.components.AppDatePickerDialog
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.formatDay
import app.focustasks.core.ui.theme.asContentColor
import app.focustasks.core.ui.theme.priorityColor
import app.focustasks.data.Weekdays
import app.focustasks.data.db.FolderEntity
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.TagEntity
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.tasks.RecurrenceUnit
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters

object PickerTags {
    fun project(id: Long) = "pick_project_$id"
    fun tag(id: Long) = "pick_tag_$id"
    fun priority(priority: Priority) = "pick_priority_${priority.name}"
    const val TODAY = "pick_today"
    const val TOMORROW = "pick_tomorrow"
    const val WEEKEND = "pick_weekend"
    const val NEXT_WEEK = "pick_next_week"
    const val DATE = "pick_date"
    const val NO_DATE = "pick_no_date"
    const val NEW_TAG = "new_tag_field"
    const val ADD_TAG = "new_tag_add"
    const val APPLY = "picker_apply"
    fun weekday(day: DayOfWeek) = "repeat_day_${day.name}"
}

/** A bottom sheet with a title for choosing something. */
@Composable
fun PickerSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() },
        )
        Spacer(Modifier.height(12.dp))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), content = content)
    }
}

/** One option in a [PickerSheet]. */
@Composable
fun PickRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    value: String? = null,
    selected: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    ListItem(
        selected = selected,
        onClick = onClick,
        modifier = modifier.padding(horizontal = 8.dp),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = leading ?: icon?.let { { Icon(painterResource(it), contentDescription = null, tint = tint) } },
        trailingContent = when {
            value != null -> {
                { Text(value, style = MaterialTheme.typography.bodyMedium) }
            }
            selected -> {
                { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
            }
            else -> null
        },
    ) { Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

@Composable
fun ProjectPickerSheet(
    projects: List<ProjectEntity>,
    folders: List<FolderEntity>,
    selected: Long?,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
) = PickerSheet(stringResource(R.string.tasks_pick_project), onDismiss) {
    @Composable
    fun row(project: ProjectEntity) = PickRow(
        text = project.name,
        onClick = { onPick(project.id) },
        icon = AppIcon.of(project.icon).drawable,
        tint = project.color.asContentColor(),
        selected = project.id == selected,
        modifier = Modifier.testTag(PickerTags.project(project.id)),
    )
    projects.filter { it.folderId == null }.forEach { row(it) }
    folders.forEach { folder ->
        val inside = projects.filter { it.folderId == folder.id }
        if (inside.isNotEmpty()) {
            SectionHeader(folder.name, Modifier.padding(horizontal = 8.dp))
            inside.forEach { row(it) }
        }
    }
}

@Composable
fun PriorityPickerSheet(selected: Priority?, onPick: (Priority) -> Unit, onDismiss: () -> Unit) =
    PickerSheet(stringResource(R.string.tasks_pick_priority), onDismiss) {
        Priority.entries.reversed().forEach { priority ->
            PickRow(
                text = stringResource(priority.label),
                onClick = { onPick(priority) },
                icon = if (priority == Priority.NONE) R.drawable.ic_flag else R.drawable.ic_flag_fill,
                tint = priorityColor(priority),
                selected = priority == selected,
                modifier = Modifier.testTag(PickerTags.priority(priority)),
            )
        }
    }

/** The usual days in one tap, the calendar for the rest. */
@Composable
fun DuePickerSheet(
    selected: LocalDate?,
    today: LocalDate,
    weekStart: DayOfWeek,
    onPick: (LocalDate?) -> Unit,
    onDismiss: () -> Unit,
) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    if (calendar) {
        AppDatePickerDialog(
            initial = selected ?: today,
            onPick = onPick,
            onDismiss = { calendar = false },
            onClear = if (selected != null) ({ onPick(null) }) else null,
        )
        return
    }
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    fun weekday(date: LocalDate) =
        date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
    PickerSheet(stringResource(R.string.tasks_pick_due), onDismiss) {
        val saturday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
        val nextWeek = today.with(TemporalAdjusters.next(weekStart))
        PickRow(stringResource(R.string.day_today), { onPick(today) }, Modifier.testTag(PickerTags.TODAY), R.drawable.ic_today, value = weekday(today), selected = selected == today)
        PickRow(
            stringResource(R.string.day_tomorrow),
            { onPick(today.plusDays(1)) },
            Modifier.testTag(PickerTags.TOMORROW),
            R.drawable.ic_wb_sunny,
            value = weekday(today.plusDays(1)),
        )
        if (saturday != today && saturday != today.plusDays(1)) {
            PickRow(stringResource(R.string.tasks_this_weekend), { onPick(saturday) }, Modifier.testTag(PickerTags.WEEKEND), R.drawable.ic_chair, value = weekday(saturday))
        }
        PickRow(stringResource(R.string.tasks_next_week), { onPick(nextWeek) }, Modifier.testTag(PickerTags.NEXT_WEEK), R.drawable.ic_event_upcoming, value = formatDay(context, nextWeek, today))
        PickRow(stringResource(R.string.tasks_pick_a_date), { calendar = true }, Modifier.testTag(PickerTags.DATE), R.drawable.ic_calendar_month)
        PickRow(stringResource(R.string.tasks_no_date), { onPick(null) }, Modifier.testTag(PickerTags.NO_DATE), R.drawable.ic_close)
    }
}

/**
 * Chooses tags for one task or for several. [onAll] tags are on every task, [onSome] only on a few; those stay as they
 * are unless the user taps them. New tags are made on the spot by [onCreate], which returns the id.
 */
@Composable
fun TagPickerSheet(
    tags: List<TagEntity>,
    onAll: Set<Long>,
    onSome: Set<Long> = emptySet(),
    onCreate: (String, (Long) -> Unit) -> Unit,
    onApply: (add: Set<Long>, remove: Set<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    val changes = remember { mutableStateMapOf<Long, Boolean>() }
    var name by rememberSaveable { mutableStateOf("") }
    PickerSheet(stringResource(R.string.tasks_pick_tags), onDismiss) {
        fun create() {
            if (name.isNotBlank()) onCreate(name) { changes[it] = true }
            name = ""
        }
        tags.forEach { tag ->
            val state = when (changes[tag.id]) {
                true -> ToggleableState.On
                false -> ToggleableState.Off
                null -> when (tag.id) {
                    in onAll -> ToggleableState.On
                    in onSome -> ToggleableState.Indeterminate
                    else -> ToggleableState.Off
                }
            }
            TagCheckRow(tag, state) { changes[tag.id] = state != ToggleableState.On }
        }
        Row(
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.tasks_new_tag)) },
                prefix = { Text("#") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { create() },
                modifier = Modifier.weight(1f).testTag(PickerTags.NEW_TAG),
            )
            FilledIconButton(
                onClick = ::create,
                enabled = name.isNotBlank(),
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(48.dp).testTag(PickerTags.ADD_TAG),
            ) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.tasks_add_tag)) }
        }
        Button(
            onClick = {
                val add = changes.filterValues { it }.keys - onAll
                val remove = changes.filterValues { !it }.keys.filter { it in onAll || it in onSome }.toSet()
                onApply(add, remove)
            },
            // A half-typed tag would be lost silently.
            enabled = name.isBlank(),
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth().testTag(PickerTags.APPLY),
        ) { Text(stringResource(R.string.action_done)) }
    }
}

@Composable
private fun TagCheckRow(tag: TagEntity, state: ToggleableState, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .triStateToggleable(state, role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 4.dp)
            .testTag(PickerTags.tag(tag.id)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TriStateCheckbox(state = state, onClick = null, modifier = Modifier.size(40.dp))
        Text("#${tag.name}", style = MaterialTheme.typography.bodyLarge, color = tag.color.asContentColor())
    }
}

/** Frequency, interval and weekdays. [onPick] gets null for "does not repeat". */
@Composable
fun RepeatPickerSheet(
    initial: RecurrenceRule?,
    due: LocalDate,
    weekStart: DayOfWeek,
    onPick: (RecurrenceRule?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var unit by rememberSaveable { mutableStateOf(initial?.unit) }
    var interval by rememberSaveable { mutableIntStateOf(initial?.interval ?: 1) }
    var days by rememberSaveable { mutableIntStateOf(initial?.weekdays?.mask ?: 0) }
    var until by rememberSaveable { mutableStateOf(initial?.until) }
    var pickUntil by rememberSaveable { mutableStateOf(false) }
    fun rule() = unit?.let {
        RecurrenceRule(it, interval, if (it == RecurrenceUnit.WEEK) Weekdays(days) else Weekdays.None, initial?.dayOfMonth, until)
    }
    if (pickUntil) {
        AppDatePickerDialog(
            initial = until ?: due.plusMonths(1),
            onPick = {
                until = it
                pickUntil = false
            },
            onDismiss = { pickUntil = false },
            onClear = {
                until = null
                pickUntil = false
            },
        )
    }
    PickerSheet(stringResource(R.string.tasks_pick_repeat), onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null, RecurrenceRule.Daily, RecurrenceRule.Workdays, RecurrenceRule.Weekly, RecurrenceRule.Monthly, RecurrenceRule.Yearly).forEach { preset ->
                    FilterChip(
                        selected = if (preset == null) unit == null else rule()?.copy(dayOfMonth = null, until = null) == preset,
                        onClick = {
                            unit = preset?.unit
                            interval = 1
                            days = preset?.weekdays?.mask ?: 0
                        },
                        label = { Text(preset?.let { repeatText(context, it) } ?: stringResource(R.string.tasks_repeat_never)) },
                    )
                }
            }
            val current = unit
            if (current != null) {
                ChoiceGroup(
                    options = RecurrenceUnit.entries,
                    selected = current,
                    onSelect = { unit = it },
                    label = {
                        stringResource(
                            when (it) {
                                RecurrenceUnit.DAY -> R.string.tasks_unit_days
                                RecurrenceUnit.WEEK -> R.string.tasks_unit_weeks
                                RecurrenceUnit.MONTH -> R.string.tasks_unit_months
                                RecurrenceUnit.YEAR -> R.string.tasks_unit_years
                            },
                        )
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.tasks_repeat_every), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    NumberStepper(interval, { interval = it }, 1..99, label = stringResource(R.string.tasks_repeat_every))
                }
                if (current == RecurrenceUnit.WEEK) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (0L..6L).map { weekStart.plus(it) }.forEach { day ->
                            val on = day in Weekdays(days)
                            FilterChip(
                                selected = on,
                                onClick = { days = Weekdays(days).with(day, !on).mask },
                                label = { Text(day.getDisplayName(TextStyle.SHORT, locale)) },
                                modifier = Modifier.testTag(PickerTags.weekday(day)),
                            )
                        }
                    }
                }
                TextButton(onClick = { pickUntil = true }, shapes = ButtonDefaults.shapes()) {
                    Text(until?.let { stringResource(R.string.tasks_repeat_until, formatDay(context, it, due)) } ?: stringResource(R.string.tasks_repeat_no_end))
                }
                Text(
                    repeatText(context, rule()!!),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = { onPick(rule()) },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().testTag(PickerTags.APPLY),
            ) { Text(stringResource(R.string.action_done)) }
        }
    }
}

/** "Every day", "Weekdays", "Every 2 weeks on Mon, Thu". */
fun repeatText(context: Context, rule: RecurrenceRule): String {
    val n = rule.interval
    val res = context.resources
    if (rule.unit == RecurrenceUnit.WEEK && n == 1 && rule.weekdays == Weekdays.Workdays) return context.getString(R.string.tasks_repeat_workdays)
    val base = res.getQuantityString(
        when (rule.unit) {
            RecurrenceUnit.DAY -> R.plurals.tasks_every_days
            RecurrenceUnit.WEEK -> R.plurals.tasks_every_weeks
            RecurrenceUnit.MONTH -> R.plurals.tasks_every_months
            RecurrenceUnit.YEAR -> R.plurals.tasks_every_years
        },
        n,
        n,
    )
    if (rule.unit != RecurrenceUnit.WEEK || rule.weekdays.isEmpty) return base
    val days = rule.weekdays.days.joinToString { it.getDisplayName(TextStyle.SHORT, res.configuration.locales[0]) }
    return context.getString(R.string.tasks_repeat_on_days, base, days)
}

/** A name with a colour, for tags. */
@Composable
internal fun NameField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, error: String? = null) =
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        modifier = modifier.fillMaxWidth(),
    )
