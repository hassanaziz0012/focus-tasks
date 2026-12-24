@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package app.focustasks.feature.tasks

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.dayText
import app.focustasks.core.ui.formatDuration
import app.focustasks.core.ui.theme.asContentColor
import app.focustasks.core.ui.theme.priorityColor
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.core.ui.timeText
import app.focustasks.data.db.SubtaskEntity
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.timer.FocusLink
import java.time.LocalDate

object TaskRowTags {
    fun row(id: Long) = "task_$id"
    fun check(id: Long) = "task_check_$id"
    fun play(id: Long) = "task_play_$id"
    fun expand(id: Long) = "task_expand_$id"
    fun handle(id: Long) = "task_handle_$id"
    fun subtaskCheck(id: Long) = "subtask_check_$id"
    fun subtaskPlay(id: Long) = "subtask_play_$id"
}

/** Everything task rows need besides the task. One instance serves a whole list. */
data class TaskRowModel(
    val today: LocalDate,
    val showProject: Boolean = true,
    val showDate: Boolean = true,
    /** What the running timer is linked to. */
    val focusing: FocusLink = FocusLink.None,
    /** Null when not selecting. */
    val selection: Set<Long>? = null,
    val expanded: Set<Long> = emptySet(),
)

interface TaskRowListener {
    fun onOpen(id: Long)
    fun onCheck(id: Long, completed: Boolean)
    fun onPlay(id: Long, subtaskId: Long? = null)
    fun onSelect(id: Long) {}

    /** Null when the list has no selection mode. */
    val onLongPress: ((Long) -> Unit)? get() = null
    fun onExpand(id: Long) {}
    fun onCheckSubtask(id: Long, completed: Boolean) {}
}

/** Rows of one group. [keyPrefix] keeps keys unique when a task can be in the list twice. */
fun LazyListScope.taskItems(
    tasks: List<TaskWithDetails>,
    model: TaskRowModel,
    listener: TaskRowListener,
    keyPrefix: String = "",
    itemModifier: @Composable LazyItemScope.(TaskWithDetails) -> Modifier = { Modifier.animateItem() },
    handle: (@Composable (TaskWithDetails, Int) -> Unit)? = null,
) {
    itemsIndexed(tasks, key = { _, item -> "$keyPrefix${item.task.id}" }, contentType = { _, _ -> "task" }) { index, item ->
        TaskRow(
            item = item,
            position = RowPosition(index, tasks.size),
            model = model,
            listener = listener,
            modifier = itemModifier(item).padding(horizontal = 16.dp),
            handle = handle?.let { { it(item, index) } },
        )
    }
}

@Composable
fun TaskRow(
    item: TaskWithDetails,
    position: RowPosition,
    model: TaskRowModel,
    listener: TaskRowListener,
    modifier: Modifier = Modifier,
    handle: (@Composable () -> Unit)? = null,
) {
    val task = item.task
    val selecting = model.selection != null
    val selected = model.selection?.contains(task.id) == true
    val expanded = task.id in model.expanded && item.subtasks.isNotEmpty()
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        selected = selected,
        onClick = { if (selecting) listener.onSelect(task.id) else listener.onOpen(task.id) },
        shapes = ListItemDefaults.segmentedShapes(position.index, position.count),
        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainer),
        modifier = modifier.testTag(TaskRowTags.row(task.id)).semantics { if (!selecting) role = Role.Button },
        onLongClick = listener.onLongPress?.let { longPress ->
            {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                longPress(task.id)
            }
        },
        onLongClickLabel = stringResource(R.string.tasks_select_task),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
        leadingContent = {
            TaskCheck(
                checked = task.isCompleted,
                priority = task.priority,
                name = task.title,
                onCheckedChange = { listener.onCheck(task.id, it) },
                modifier = Modifier.testTag(TaskRowTags.check(task.id)),
            )
        },
        trailingContent = when {
            handle != null -> handle
            selecting || task.isCompleted -> null
            else -> {
                { PlayButton(task.id, null, task.title, model.focusing) { listener.onPlay(task.id) } }
            }
        },
        supportingContent = {
            Column {
                TaskFacts(item, model, onExpand = { listener.onExpand(task.id) })
                AnimatedVisibility(expanded) {
                    Column {
                        item.subtasks.sortedWith(subtaskOrder).forEach { subtask ->
                            SubtaskLine(subtask, task.id, task.isCompleted || selecting, model.focusing, listener)
                        }
                    }
                }
            }
        },
    ) {
        Text(
            task.title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (task.isCompleted) colors.onSurfaceVariant else Color.Unspecified,
            textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

internal val subtaskOrder = compareBy<SubtaskEntity> { it.sortOrder }.thenBy { it.id }

@Composable
private fun SubtaskLine(
    subtask: SubtaskEntity,
    taskId: Long,
    quiet: Boolean,
    focusing: FocusLink,
    listener: TaskRowListener,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
        TaskCheck(
            checked = subtask.isCompleted,
            priority = Priority.NONE,
            name = subtask.title,
            onCheckedChange = { listener.onCheckSubtask(subtask.id, it) },
            small = true,
            modifier = Modifier.testTag(TaskRowTags.subtaskCheck(subtask.id)),
        )
        Text(
            subtask.title,
            style = MaterialTheme.typography.bodyMedium,
            textDecoration = if (subtask.isCompleted) TextDecoration.LineThrough else null,
            modifier = Modifier.weight(1f),
        )
        if (!subtask.isCompleted && !quiet) {
            PlayButton(taskId, subtask.id, subtask.title, focusing) { listener.onPlay(taskId, subtask.id) }
        }
    }
}

/** Filled while the timer runs for this very task. */
@Composable
internal fun PlayButton(taskId: Long, subtaskId: Long?, title: String, focusing: FocusLink, onClick: () -> Unit) {
    val active = focusing.taskId == taskId && focusing.subtaskId == subtaskId
    val description = stringResource(if (active) R.string.tasks_focusing_on else R.string.tasks_focus_on, title)
    val modifier = Modifier.testTag(if (subtaskId == null) TaskRowTags.play(taskId) else TaskRowTags.subtaskPlay(subtaskId))
    if (active) {
        FilledIconButton(onClick, IconButtonDefaults.shapes(), modifier) { Icon(painterResource(R.drawable.ic_timer_fill), description) }
    } else {
        IconButton(
            onClick,
            IconButtonDefaults.shapes(),
            modifier,
            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
        ) { Icon(painterResource(R.drawable.ic_play_arrow_fill), description) }
    }
}

/** A round box in the priority colour that turns into a scalloped badge when done. */
@Composable
fun TaskCheck(
    checked: Boolean,
    priority: Priority,
    name: String,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val color = priorityColor(priority)
    val fill by animateColorAsState(
        if (checked) MaterialTheme.colorScheme.primary else color.copy(alpha = if (priority == Priority.NONE) 0f else 0.16f),
        MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "check fill",
    )
    val scale by animateFloatAsState(if (checked) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "check mark")
    val size = if (small) 20.dp else 24.dp
    val level = if (priority == Priority.NONE) null else stringResource(R.string.tasks_priority_state, stringResource(priority.label))
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(checked, role = Role.Checkbox) {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onCheckedChange(it)
            }
            .semantics { contentDescription = listOfNotNull(name, level).joinToString(", ") },
        contentAlignment = Alignment.Center,
    ) {
        val shape = if (checked) MaterialShapes.Cookie9Sided.toShape() else CircleShape
        Box(
            Modifier
                .size(size + if (checked) 2.dp else 0.dp)
                .background(fill, shape)
                .then(if (checked) Modifier else Modifier.border(if (priority == Priority.NONE) 2.dp else 2.5.dp, color, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(size * 0.7f).graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
                )
            }
        }
    }
}

/** The line of small facts under the title. Only what is set is shown. */
@Composable
private fun TaskFacts(item: TaskWithDetails, model: TaskRowModel, onExpand: () -> Unit) {
    val task = item.task
    val colors = MaterialTheme.colorScheme
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
    ) {
        if (item.subtasks.isNotEmpty()) SubtaskCount(item, task.id in model.expanded, onExpand)
        val due = task.dueDate
        val overdue = due != null && due.isBefore(model.today) && !task.isCompleted
        val time = task.startMinute?.let { timeText(it) }
        if (due != null && (model.showDate || overdue || time != null)) {
            val day = dayText(due, model.today).takeIf { model.showDate || overdue }
            Fact(
                if (overdue) R.drawable.ic_error else R.drawable.ic_event,
                listOfNotNull(day, time).joinToString(", "),
                color = if (overdue) colors.error else colors.onSurfaceVariant,
                description = if (overdue) stringResource(R.string.tasks_overdue_since, day.orEmpty()) else null,
            )
        }
        if (task.priority != Priority.NONE) {
            Fact(R.drawable.ic_flag_fill, stringResource(task.priority.label), color = priorityContentColor(task.priority))
        }
        if (task.estimatedPomodoros > 0 || item.completedPomodoros > 0) {
            val done = item.completedPomodoros
            val planned = task.estimatedPomodoros
            Fact(
                R.drawable.ic_timer,
                if (planned > 0) stringResource(R.string.tasks_count_of, done, planned) else "$done",
                description = if (planned > 0) {
                    pluralStringResource(R.plurals.tasks_pomodoros_of, planned, done, planned)
                } else {
                    pluralStringResource(R.plurals.tasks_pomodoros_done, done, done)
                },
            )
        }
        if (task.pinned) Mark(R.drawable.ic_keep_fill, R.string.tasks_pinned)
        if (task.recurrence != null) Mark(R.drawable.ic_repeat, R.string.tasks_repeats)
        if (item.reminders.any { it.firedAt == null || it.snoozedUntil != null }) Mark(R.drawable.ic_notifications, R.string.tasks_has_reminder)
        if (task.note.isNotBlank()) Mark(R.drawable.ic_notes, R.string.tasks_has_note)
        if (model.showProject) ProjectName(item.project.name, item.project.color)
        item.tags.forEach {
            Text("#${it.name}", style = MaterialTheme.typography.labelMedium, color = it.color.asContentColor())
        }
    }
}

@Composable
private fun SubtaskCount(item: TaskWithDetails, expanded: Boolean, onExpand: () -> Unit) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "arrow")
    val description = pluralStringResource(R.plurals.tasks_subtasks_of, item.subtasks.size, item.completedSubtasks, item.subtasks.size)
    val state = stringResource(if (expanded) R.string.tasks_state_expanded else R.string.tasks_state_collapsed)
    Row(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onExpand)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .heightIn(min = 32.dp)
            .padding(horizontal = 8.dp)
            .testTag(TaskRowTags.expand(item.task.id))
            .semantics(mergeDescendants = true) {
                contentDescription = description
                stateDescription = state
                role = Role.Button
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(painterResource(R.drawable.ic_checklist), null, Modifier.size(16.dp))
        Text(
            stringResource(R.string.tasks_count_of, item.completedSubtasks, item.subtasks.size),
            style = MaterialTheme.typography.labelMedium.tabularDigits(),
        )
        Icon(painterResource(R.drawable.ic_expand_more), null, Modifier.size(16.dp).graphicsLayer { rotationZ = rotation })
    }
}

@Composable
internal fun Fact(
    @DrawableRes icon: Int,
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    description: String? = null,
) {
    Row(
        modifier.then(if (description != null) Modifier.semantics(mergeDescendants = true) { contentDescription = description } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.labelMedium.tabularDigits(), color = color)
    }
}

@Composable
private fun Mark(@DrawableRes icon: Int, description: Int) = Icon(
    painterResource(icon),
    contentDescription = stringResource(description),
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.size(16.dp),
)

@Composable
internal fun ProjectName(name: String, color: Int, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ColorDot(color)
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ColorDot(color: Int, modifier: Modifier = Modifier) =
    Box(modifier.size(8.dp).background(Color(color), CircleShape))

val Priority.label: Int
    get() = when (this) {
        Priority.NONE -> R.string.tasks_priority_none
        Priority.LOW -> R.string.tasks_priority_low
        Priority.MEDIUM -> R.string.tasks_priority_medium
        Priority.HIGH -> R.string.tasks_priority_high
    }

/** The priority colour, dark or light enough for small text. */
@Composable
internal fun priorityContentColor(priority: Priority): Color =
    if (priority == Priority.NONE) MaterialTheme.colorScheme.onSurfaceVariant else priorityColor(priority).toArgb().asContentColor()

/** "1 h 25 min" for whole minutes. */
@Composable
internal fun minutesText(minutes: Int): String = formatDuration(LocalContext.current, minutes * 60_000L)
