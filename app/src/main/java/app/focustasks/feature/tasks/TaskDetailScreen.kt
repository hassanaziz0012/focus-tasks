package app.focustasks.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.AppIcon
import app.focustasks.core.ui.components.AppDatePickerDialog
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.AppTimePickerDialog
import app.focustasks.core.ui.components.BoxRow
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.DurationPickerDialog
import app.focustasks.core.ui.components.EmptyState
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.dayText
import app.focustasks.core.ui.durationText
import app.focustasks.core.ui.formatDay
import app.focustasks.core.ui.formatTime
import app.focustasks.core.ui.theme.asContainerColor
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.core.ui.timeText
import app.focustasks.data.db.SubtaskEntity
import app.focustasks.data.db.TaskEntity
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.tasks.ReminderPreset
import app.focustasks.domain.tasks.moved
import app.focustasks.domain.tasks.reminderPresets
import app.focustasks.domain.timer.FocusLink
import app.focustasks.feature.settings.rememberMissingPermissions
import app.focustasks.feature.settings.rememberPermissionRequester
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

object TaskDetailTags {
    const val LIST = "detail_list"
    const val TITLE = "detail_title"
    const val NOTE = "detail_note"
    const val FOCUS = "detail_focus"
    const val DUE = "detail_due"
    const val TIME = "detail_time"
    const val DURATION = "detail_duration"
    const val REPEAT = "detail_repeat"
    const val REMINDER = "detail_reminder"
    const val PROJECT = "detail_project"
    const val TAGS = "detail_tags"
    const val LENGTH = "detail_length"
    const val ESTIMATE = "detail_estimate"
    const val PRIORITY = "detail_priority"
    const val NEW_SUBTASK = "detail_new_subtask"
    const val MENU = "detail_menu"
    const val DELETE = "detail_delete"
    const val DUPLICATE = "detail_duplicate"
    const val PIN = "detail_pin"
    const val REMINDER_CUSTOM = "reminder_custom"
    fun subtaskTitle(id: Long) = "subtask_title_$id"
    fun subtaskDelete(id: Long) = "subtask_delete_$id"
    fun subtaskHandle(id: Long) = "subtask_handle_$id"
    fun reminderPreset(preset: ReminderPreset) = "reminder_${preset.name}"
    fun removeReminder(index: Int) = "reminder_remove_$index"
}

interface TaskDetailCallbacks {
    fun onEdit(transform: (TaskEntity) -> TaskEntity) {}
    fun onComplete(completed: Boolean) {}
    fun onFocus(subtaskId: Long? = null) {}
    fun onDue(date: LocalDate?) {}
    fun onTime(minuteOfDay: Int?) {}
    fun onRepeat(rule: RecurrenceRule?) {}
    fun onReminders(times: Collection<LocalDateTime>) {}
    fun onTags(add: Set<Long>, remove: Set<Long>) {}
    fun onCreateTag(name: String, created: (Long) -> Unit) {}
    fun onAddSubtask(title: String) {}
    fun onRenameSubtask(id: Long, title: String) {}
    fun onCheckSubtask(id: Long, completed: Boolean) {}
    fun onDeleteSubtask(id: Long) {}
    fun onReorderSubtasks(ids: List<Long>) {}
    fun onDuplicate() {}
    fun onDelete() {}
    fun onBack() {}
}

private enum class DetailPicker { DUE, TIME_MENU, TIME, DURATION, REPEAT, REMINDERS, PROJECT, TAGS, LENGTH_MENU, LENGTH }

@Composable
fun TaskDetailScreen(state: TaskDetailState, lists: PickerLists, weekStart: DayOfWeek, callbacks: TaskDetailCallbacks) {
    val item = state.item
    var picker by rememberSaveable { mutableStateOf<DetailPicker?>(null) }
    AppScaffold(
        title = item?.project?.name ?: stringResource(R.string.task_detail_title),
        onBack = callbacks::onBack,
        actions = { if (item != null) DetailActions(item, callbacks) },
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))
            item == null -> EmptyState(
                R.drawable.ic_task_alt,
                stringResource(R.string.task_gone_title),
                stringResource(R.string.task_gone_text),
                Modifier.padding(padding),
            )
            else -> DetailContent(state, item, padding, callbacks) { picker = it }
        }
    }
    if (item != null) DetailPickers(picker, { picker = it }, state, item, lists, weekStart, callbacks)
}

@Composable
private fun DetailActions(item: TaskWithDetails, callbacks: TaskDetailCallbacks) {
    val pinned = item.task.pinned
    BarAction(if (pinned) R.drawable.ic_keep_fill else R.drawable.ic_keep, if (pinned) R.string.tasks_unpin else R.string.tasks_pin, TaskDetailTags.PIN) {
        callbacks.onEdit { it.copy(pinned = !pinned) }
    }
    var open by remember { mutableStateOf(false) }
    Box {
        BarAction(R.drawable.ic_more_vert, R.string.tasks_more_options, TaskDetailTags.MENU) { open = true }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tasks_duplicate)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), null) },
                onClick = {
                    open = false
                    callbacks.onDuplicate()
                },
                modifier = Modifier.testTag(TaskDetailTags.DUPLICATE),
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                onClick = {
                    open = false
                    callbacks.onDelete()
                },
                modifier = Modifier.testTag(TaskDetailTags.DELETE),
            )
        }
    }
}

@Composable
private fun DetailContent(
    state: TaskDetailState,
    item: TaskWithDetails,
    padding: PaddingValues,
    callbacks: TaskDetailCallbacks,
    onPick: (DetailPicker) -> Unit,
) {
    val task = item.task
    val listState = rememberLazyListState()
    val stored = item.subtasks.sortedWith(subtaskOrder)
    var dragOrder by remember(stored.map { it.id }) { mutableStateOf<List<Long>?>(null) }
    val subtasks = dragOrder?.let { order -> stored.sortedBy { order.indexOf(it.id) } } ?: stored
    val reorder = rememberReorderState(
        listState,
        onMove = { from, to ->
            val keys = subtasks.map { "subtask:${it.id}" }
            if (from !in keys || to !in keys) return@rememberReorderState false
            dragOrder = subtasks.map { it.id }.moved(keys.indexOf(from), keys.indexOf(to))
            true
        },
        onDrop = { dragOrder?.let(callbacks::onReorderSubtasks) },
    )
    val direction = LocalLayoutDirection.current
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            start = padding.calculateStartPadding(direction),
            end = padding.calculateEndPadding(direction),
            top = padding.calculateTopPadding(),
            bottom = padding.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize().imePadding().testTag(TaskDetailTags.LIST),
    ) {
        item(key = "title") {
            Row(Modifier.widthIn(max = ListMaxWidth).fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.Top) {
                TaskCheck(
                    task.isCompleted,
                    task.priority,
                    task.title,
                    callbacks::onComplete,
                    Modifier.testTag(TaskRowTags.check(task.id)),
                )
                AutoSaveField(
                    value = task.title,
                    onSave = { text -> if (text.isNotBlank()) callbacks.onEdit { it.copy(title = text.trim()) } },
                    label = stringResource(R.string.task_title_label),
                    style = MaterialTheme.typography.headlineSmallEmphasized.copy(
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null,
                    ),
                    singleParagraph = true,
                    modifier = Modifier.weight(1f).padding(top = 7.dp).testTag(TaskDetailTags.TITLE),
                )
            }
        }
        item(key = "focus") { FocusCard(state, item) { callbacks.onFocus() } }
        subtaskItems(task, subtasks, state.focusing, reorder, callbacks)
        item(key = "when") { WhenRows(state, item, onPick) }
        item(key = "plan") { PlanRows(state, item, callbacks, onPick) }
        item(key = "note") {
            Section(R.string.tasks_note) {
                RowGroup(
                    listOf {
                        BoxRow(it) {
                            AutoSaveField(
                                value = task.note,
                                onSave = { text -> callbacks.onEdit { it.copy(note = text) } },
                                label = stringResource(R.string.tasks_note),
                                hint = stringResource(R.string.tasks_note_hint),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag(TaskDetailTags.NOTE),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun Section(title: Int, content: @Composable () -> Unit) {
    Column(Modifier.widthIn(max = ListMaxWidth).padding(top = 12.dp)) {
        SectionHeader(stringResource(title), Modifier.padding(horizontal = 8.dp))
        content()
    }
}

/** The way to start, and what was done so far. */
@Composable
private fun FocusCard(state: TaskDetailState, item: TaskWithDetails, onFocus: () -> Unit) {
    val task = item.task
    val active = state.focusing.taskId == task.id
    Surface(
        color = item.project.color.asContainerColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.widthIn(max = ListMaxWidth).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    val done = item.completedPomodoros
                    val planned = task.estimatedPomodoros
                    val description = if (planned > 0) pluralStringResource(R.plurals.tasks_pomodoros_of, planned, done, planned) else null
                    Text(
                        if (planned > 0) stringResource(R.string.tasks_count_of, done, planned) else "$done",
                        style = MaterialTheme.typography.headlineMediumEmphasized.tabularDigits(),
                        modifier = Modifier.semantics { description?.let { contentDescription = it } },
                    )
                    Text(stringResource(R.string.tasks_pomodoros_label), style = MaterialTheme.typography.labelLarge)
                }
                Column(Modifier.weight(1f)) {
                    Text(durationText(item.focusedMillis), style = MaterialTheme.typography.headlineMediumEmphasized.tabularDigits())
                    Text(stringResource(R.string.tasks_stat_focused), style = MaterialTheme.typography.labelLarge)
                }
            }
            if (!task.isCompleted) {
                val height = ButtonDefaults.MediumContainerHeight
                Button(
                    onClick = onFocus,
                    shapes = ButtonDefaults.shapesFor(height),
                    contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
                    modifier = Modifier.fillMaxWidth().heightIn(min = height).testTag(TaskDetailTags.FOCUS),
                ) {
                    Icon(
                        painterResource(if (active) R.drawable.ic_timer_fill else R.drawable.ic_play_arrow_fill),
                        null,
                        Modifier.size(ButtonDefaults.iconSizeFor(height)),
                    )
                    Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                    Text(stringResource(if (active) R.string.tasks_focusing_now else R.string.tasks_start_focus), style = ButtonDefaults.textStyleFor(height))
                }
            }
        }
    }
}

private fun LazyListScope.subtaskItems(
    task: TaskEntity,
    subtasks: List<SubtaskEntity>,
    focusing: FocusLink,
    reorder: ReorderState,
    callbacks: TaskDetailCallbacks,
) {
    item(key = "subtasks_header") {
        SectionHeader(
            if (subtasks.isEmpty()) {
                stringResource(R.string.tasks_subtasks)
            } else {
                "${stringResource(R.string.tasks_subtasks)} · ${stringResource(R.string.tasks_count_of, subtasks.count { it.isCompleted }, subtasks.size)}"
            },
            Modifier.widthIn(max = ListMaxWidth).padding(top = 12.dp).padding(horizontal = 8.dp),
        )
    }
    itemsIndexed(subtasks, key = { _, it -> "subtask:${it.id}" }) { index, subtask ->
        val key = "subtask:${subtask.id}"
        val ids = subtasks.map { it.id }
        SubtaskSurface(
            RowPosition(index, subtasks.size + 1),
            if (reorder.draggingKey == key) Modifier.reorderable(reorder, key) else Modifier.animateItem(),
        ) {
            TaskCheck(
                subtask.isCompleted,
                Priority.NONE,
                subtask.title,
                { callbacks.onCheckSubtask(subtask.id, it) },
                Modifier.testTag(TaskRowTags.subtaskCheck(subtask.id)),
                small = true,
            )
            AutoSaveField(
                value = subtask.title,
                onSave = { if (it.isNotBlank()) callbacks.onRenameSubtask(subtask.id, it) },
                label = stringResource(R.string.tasks_subtask_title_label),
                style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (subtask.isCompleted) TextDecoration.LineThrough else null),
                singleParagraph = true,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp).testTag(TaskDetailTags.subtaskTitle(subtask.id)),
            )
            if (!subtask.isCompleted && !task.isCompleted) {
                PlayButton(task.id, subtask.id, subtask.title, focusing) { callbacks.onFocus(subtask.id) }
            }
            IconButton(
                { callbacks.onDeleteSubtask(subtask.id) },
                IconButtonDefaults.shapes(),
                Modifier.testTag(TaskDetailTags.subtaskDelete(subtask.id)),
            ) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.tasks_delete_named, subtask.title)) }
            if (subtasks.size > 1) {
                DragHandle(
                    reorder,
                    key,
                    subtask.title,
                    onMoveUp = if (index > 0) ({ callbacks.onReorderSubtasks(ids.moved(index, index - 1)) }) else null,
                    onMoveDown = if (index < ids.lastIndex) ({ callbacks.onReorderSubtasks(ids.moved(index, index + 1)) }) else null,
                    modifier = Modifier.testTag(TaskDetailTags.subtaskHandle(subtask.id)),
                )
            }
        }
    }
    item(key = "new_subtask") {
        var text by rememberSaveable { mutableStateOf("") }
        fun add() {
            if (text.isNotBlank()) callbacks.onAddSubtask(text)
            text = ""
        }
        SubtaskSurface(RowPosition(subtasks.size, subtasks.size + 1), Modifier) {
            Icon(
                painterResource(R.drawable.ic_add),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp).padding(12.dp),
            )
            PlainField(
                value = text,
                onValueChange = { text = it },
                label = stringResource(R.string.tasks_add_subtask),
                hint = stringResource(R.string.tasks_add_subtask),
                style = MaterialTheme.typography.bodyLarge,
                singleParagraph = true,
                onDone = ::add,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp).testTag(TaskDetailTags.NEW_SUBTASK),
            )
            if (text.isNotBlank()) {
                IconButton(::add, IconButtonDefaults.shapes()) { Icon(painterResource(R.drawable.ic_check), stringResource(R.string.tasks_add_subtask)) }
            }
        }
    }
}

@Composable
private fun SubtaskSurface(position: RowPosition, modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = ListItemDefaults.segmentedShapes(position.index, position.count).shape,
        modifier = modifier.widthIn(max = ListMaxWidth).fillMaxWidth().padding(horizontal = 16.dp),
    ) { Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, content = content) }
}

@Composable
private fun WhenRows(state: TaskDetailState, item: TaskWithDetails, onPick: (DetailPicker) -> Unit) = Section(R.string.tasks_schedule) {
    val task = item.task
    val context = LocalContext.current
    val none = stringResource(R.string.tasks_none)
    val due = task.dueDate
    val start = task.startMinute
    RowGroup(
        buildList {
            add {
                val overdue = due != null && due.isBefore(state.today) && !task.isCompleted
                LinkRow(
                    it,
                    stringResource(R.string.tasks_due_date),
                    { onPick(DetailPicker.DUE) },
                    Modifier.testTag(TaskDetailTags.DUE),
                    summary = if (overdue) stringResource(R.string.tasks_overdue) else null,
                    value = due?.let { day -> dayText(day, state.today) } ?: none,
                    icon = R.drawable.ic_event,
                )
            }
            add {
                LinkRow(
                    it,
                    stringResource(R.string.tasks_time),
                    { onPick(if (start == null) DetailPicker.TIME else DetailPicker.TIME_MENU) },
                    Modifier.testTag(TaskDetailTags.TIME),
                    value = start?.let { minute -> timeText(minute) } ?: none,
                    icon = R.drawable.ic_schedule,
                )
            }
            if (start != null) {
                add {
                    LinkRow(
                        it,
                        stringResource(R.string.tasks_duration),
                        { onPick(DetailPicker.DURATION) },
                        Modifier.testTag(TaskDetailTags.DURATION),
                        value = task.durationMinutes?.let { minutes -> minutesText(minutes) } ?: none,
                        icon = R.drawable.ic_hourglass_top,
                    )
                }
            }
            add {
                LinkRow(
                    it,
                    stringResource(R.string.tasks_repeat),
                    { onPick(DetailPicker.REPEAT) },
                    Modifier.testTag(TaskDetailTags.REPEAT),
                    value = task.recurrence?.let { rule -> repeatText(context, rule) } ?: stringResource(R.string.tasks_repeat_never),
                    icon = R.drawable.ic_repeat,
                )
            }
            add {
                val reminders = item.reminders
                LinkRow(
                    it,
                    stringResource(R.string.tasks_reminders),
                    { onPick(DetailPicker.REMINDERS) },
                    Modifier.testTag(TaskDetailTags.REMINDER),
                    value = when (reminders.size) {
                        0 -> none
                        1 -> reminderText(reminders.single().remindAt, state.today)
                        else -> pluralStringResource(R.plurals.tasks_reminders_count, reminders.size, reminders.size)
                    },
                    icon = R.drawable.ic_notifications,
                )
            }
        },
    )
    if (item.reminders.isNotEmpty()) {
        val missing = rememberMissingPermissions(ReminderAccess)
        val permissions = rememberPermissionRequester()
        ReminderWarning(
            missing,
            { permissions.request(missing) },
            Modifier.padding(horizontal = 16.dp).padding(top = 8.dp),
        )
    }
}

@Composable
private fun reminderText(at: LocalDateTime, today: LocalDate): String {
    val context = LocalContext.current
    return "${formatDay(context, at.toLocalDate(), today)}, ${formatTime(context, at.hour * 60 + at.minute)}"
}

@Composable
private fun PlanRows(
    state: TaskDetailState,
    item: TaskWithDetails,
    callbacks: TaskDetailCallbacks,
    onPick: (DetailPicker) -> Unit,
) = Section(R.string.tasks_plan) {
    val task = item.task
    RowGroup(
        listOf(
            {
                BoxRow(it) {
                    Text(stringResource(R.string.tasks_priority), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp))
                    ChoiceGroup(
                        Priority.entries,
                        task.priority,
                        { choice -> callbacks.onEdit { old -> old.copy(priority = choice) } },
                        Modifier.testTag(TaskDetailTags.PRIORITY),
                    ) { level -> stringResource(if (level == Priority.NONE) R.string.tasks_none else level.label) }
                }
            },
            {
                BoxRow(it) { EstimateRow(task, state.defaultPomodoroMinutes, callbacks) }
            },
            {
                LinkRow(
                    it,
                    stringResource(R.string.tasks_pomodoro_length),
                    { onPick(if (task.pomodoroMinutes == null) DetailPicker.LENGTH else DetailPicker.LENGTH_MENU) },
                    Modifier.testTag(TaskDetailTags.LENGTH),
                    value = task.pomodoroMinutes?.let { minutes -> stringResource(R.string.duration_minutes, minutes) }
                        ?: stringResource(R.string.tasks_default_length, state.defaultPomodoroMinutes),
                    icon = R.drawable.ic_timer,
                )
            },
            {
                LinkRow(
                    it,
                    stringResource(R.string.tasks_project),
                    { onPick(DetailPicker.PROJECT) },
                    Modifier.testTag(TaskDetailTags.PROJECT),
                    value = item.project.name,
                    icon = AppIcon.of(item.project.icon).drawable,
                )
            },
            {
                LinkRow(
                    it,
                    stringResource(R.string.tags_title),
                    { onPick(DetailPicker.TAGS) },
                    Modifier.testTag(TaskDetailTags.TAGS),
                    value = item.tags.joinToString(" ") { tag -> "#${tag.name}" }.ifEmpty { stringResource(R.string.tasks_none) },
                    icon = R.drawable.ic_sell,
                )
            },
        ),
    )
}

@Composable
private fun EstimateRow(task: TaskEntity, defaultMinutes: Int, callbacks: TaskDetailCallbacks) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag(TaskDetailTags.ESTIMATE)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.tasks_estimate), style = MaterialTheme.typography.bodyLarge)
            if (task.estimatedPomodoros > 0) {
                Text(
                    minutesText(task.estimatedPomodoros * (task.pomodoroMinutes ?: defaultMinutes)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        NumberStepper(
            value = task.estimatedPomodoros,
            onValueChange = { new ->
                // Relative to the stored value, so quick taps are not lost.
                val step = new - task.estimatedPomodoros
                callbacks.onEdit { it.copy(estimatedPomodoros = (it.estimatedPomodoros + step).coerceIn(0, 99)) }
            },
            range = 0..99,
            label = stringResource(R.string.tasks_estimate),
        )
    }
}

@Composable
private fun DetailPickers(
    picker: DetailPicker?,
    onPick: (DetailPicker?) -> Unit,
    state: TaskDetailState,
    item: TaskWithDetails,
    lists: PickerLists,
    weekStart: DayOfWeek,
    callbacks: TaskDetailCallbacks,
) {
    val task = item.task
    val context = LocalContext.current
    val permissions = rememberPermissionRequester()
    val close = { onPick(null) }
    fun closeAndEdit(transform: (TaskEntity) -> TaskEntity) {
        close()
        callbacks.onEdit(transform)
    }
    when (picker) {
        DetailPicker.DUE -> DuePickerSheet(task.dueDate, state.today, weekStart, { close(); callbacks.onDue(it) }, close)
        DetailPicker.TIME_MENU -> ChangeSheet(
            R.string.tasks_time, R.string.tasks_change_time, R.string.tasks_remove_time,
            { onPick(DetailPicker.TIME) }, { close(); callbacks.onTime(null) }, close,
        )
        DetailPicker.TIME -> AppTimePickerDialog(
            stringResource(R.string.tasks_time), task.startMinute ?: nextHour(state.now), { close(); callbacks.onTime(it) }, close,
        )
        DetailPicker.DURATION -> DurationPickerDialog(
            stringResource(R.string.tasks_duration), task.durationMinutes ?: 30,
            { minutes -> closeAndEdit { it.copy(durationMinutes = minutes) } }, close, range = 5..720,
        )
        DetailPicker.REPEAT ->
            RepeatPickerSheet(task.recurrence, task.dueDate ?: state.today, weekStart, { close(); callbacks.onRepeat(it) }, close)
        DetailPicker.REMINDERS -> ReminderSheet(
            times = item.reminders.map { it.remindAt }.sorted(),
            task = task,
            now = state.now,
            onChange = { new ->
                val added = new.size > item.reminders.size
                callbacks.onReminders(new)
                val missing = missingReminderAccess(context)
                if (added && missing.isNotEmpty()) {
                    close()
                    permissions.request(missing)
                }
            },
            onDismiss = close,
        )
        DetailPicker.PROJECT ->
            ProjectPickerSheet(lists.projects, lists.folders, item.project.id, { id -> closeAndEdit { it.copy(projectId = id) } }, close)
        DetailPicker.TAGS -> TagPickerSheet(
            lists.tags,
            item.tags.map { it.id }.toSet(),
            onCreate = callbacks::onCreateTag,
            onApply = { add, remove -> close(); callbacks.onTags(add, remove) },
            onDismiss = close,
        )
        DetailPicker.LENGTH_MENU -> ChangeSheet(
            R.string.tasks_pomodoro_length, R.string.tasks_change_length, R.string.tasks_use_default_length,
            { onPick(DetailPicker.LENGTH) }, { closeAndEdit { it.copy(pomodoroMinutes = null) } }, close,
        )
        DetailPicker.LENGTH -> DurationPickerDialog(
            stringResource(R.string.tasks_pomodoro_length), task.pomodoroMinutes ?: state.defaultPomodoroMinutes,
            { minutes -> closeAndEdit { it.copy(pomodoroMinutes = minutes) } }, close, range = 1..180,
        )
        null -> Unit
    }
}

private fun nextHour(now: LocalDateTime): Int = (now.hour + 1).coerceAtMost(23) * 60

@Composable
private fun ChangeSheet(title: Int, change: Int, clear: Int, onChange: () -> Unit, onClear: () -> Unit, onDismiss: () -> Unit) =
    PickerSheet(stringResource(title), onDismiss) {
        PickRow(stringResource(change), onChange, icon = R.drawable.ic_edit)
        PickRow(stringResource(clear), onClear, icon = R.drawable.ic_close)
    }

/** The reminders of a task, with quick choices that fit its date. */
@Composable
private fun ReminderSheet(
    times: List<LocalDateTime>,
    task: TaskEntity,
    now: LocalDateTime,
    onChange: (List<LocalDateTime>) -> Unit,
    onDismiss: () -> Unit,
) {
    var date by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    val today = now.toLocalDate()
    if (pickDate) {
        AppDatePickerDialog(
            initial = task.dueDate?.coerceAtLeast(today) ?: today,
            onPick = {
                date = it
                pickDate = false
            },
            onDismiss = { pickDate = false },
        )
    }
    date?.let { day ->
        AppTimePickerDialog(
            title = stringResource(R.string.tasks_reminder_time),
            initialMinuteOfDay = task.startMinute ?: (9 * 60),
            onPick = { minute ->
                onChange(times + day.atStartOfDay().plusMinutes(minute.toLong()))
                date = null
            },
            onDismiss = { date = null },
        )
    }
    PickerSheet(stringResource(R.string.tasks_reminders), onDismiss) {
        times.forEachIndexed { index, at ->
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_notifications_fill), null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text(reminderText(at, today), style = MaterialTheme.typography.bodyLarge)
                    if (!at.isAfter(now)) {
                        Text(
                            stringResource(R.string.tasks_reminder_passed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton({ onChange(times - at) }, IconButtonDefaults.shapes(), Modifier.testTag(TaskDetailTags.removeReminder(index))) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.tasks_remove_reminder))
                }
            }
        }
        reminderPresets(task.dueDate, task.startMinute, now).filterNot { it.second in times }.forEach { (preset, at) ->
            PickRow(
                text = stringResource(preset.label),
                onClick = { onChange(times + at) },
                modifier = Modifier.testTag(TaskDetailTags.reminderPreset(preset)),
                icon = R.drawable.ic_add,
                value = reminderText(at, today),
            )
        }
        PickRow(
            stringResource(R.string.tasks_pick_date_and_time),
            { pickDate = true },
            Modifier.testTag(TaskDetailTags.REMINDER_CUSTOM),
            icon = R.drawable.ic_calendar_month,
        )
    }
}

private val ReminderPreset.label: Int
    get() = when (this) {
        ReminderPreset.AT_START -> R.string.tasks_preset_at_start
        ReminderPreset.TEN_MINUTES_BEFORE -> R.string.tasks_preset_ten_minutes
        ReminderPreset.HOUR_BEFORE -> R.string.tasks_preset_hour
        ReminderPreset.MORNING -> R.string.tasks_preset_morning
        ReminderPreset.EVENING_BEFORE -> R.string.tasks_preset_evening_before
        ReminderPreset.IN_AN_HOUR -> R.string.tasks_preset_in_an_hour
        ReminderPreset.TOMORROW_MORNING -> R.string.tasks_preset_tomorrow
    }
