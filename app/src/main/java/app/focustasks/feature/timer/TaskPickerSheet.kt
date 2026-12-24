@file:OptIn(ExperimentalMaterial3Api::class)

package app.focustasks.feature.timer

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.dayText
import app.focustasks.core.ui.theme.asContentColor
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.domain.timer.FocusLink

@Composable
fun TaskPickerSheet(
    tasks: List<TaskWithDetails>?,
    linked: FocusLink,
    onPick: (FocusLink) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) { TaskPicker(tasks, linked, onPick, onCreate) }
}

/** The sheet's content. [tasks] is null while loading. */
@Composable
fun TaskPicker(tasks: List<TaskWithDetails>?, linked: FocusLink, onPick: (FocusLink) -> Unit, onCreate: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val text = query.trim()
    val shown = remember(tasks, text) { tasks.orEmpty().filter { it.matches(text) } }
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.timer_picker_title),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() },
        )
        TextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.timer_picker_search)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            singleLine = true,
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag(TimerTags.PICKER_SEARCH),
        )
        LazyColumn(
            Modifier.weight(1f, fill = false).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            if (text.isNotEmpty()) {
                item {
                    PickerRow(stringResource(R.string.timer_picker_create, text), null, R.drawable.ic_add, Modifier.testTag(TimerTags.PICKER_CREATE)) {
                        onCreate(text)
                    }
                }
            } else if (linked != FocusLink.None) {
                item {
                    PickerRow(stringResource(R.string.timer_picker_none), null, R.drawable.ic_link_off, Modifier.testTag(TimerTags.PICKER_NONE)) {
                        onPick(FocusLink.None)
                    }
                }
            }
            if (tasks != null && tasks.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.timer_picker_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            shown.forEach { task ->
                item(key = "task-${task.task.id}") { TaskRow(task, linked, onPick) }
                items(task.subtasks.filterNot { it.isCompleted }.sortedBy { it.sortOrder }, key = { "subtask-${it.id}" }) { subtask ->
                    val chosen = linked.subtaskId == subtask.id
                    PickerRow(
                        subtask.title,
                        null,
                        if (chosen) R.drawable.ic_check else R.drawable.ic_subdirectory_arrow_right,
                        Modifier.padding(start = 32.dp).testTag(TimerTags.pickSubtask(subtask.id)),
                        selected = chosen,
                    ) { onPick(FocusLink(taskId = task.task.id, subtaskId = subtask.id)) }
                }
            }
        }
    }
}

@Composable
private fun TaskRow(task: TaskWithDetails, linked: FocusLink, onPick: (FocusLink) -> Unit) {
    val time = LocalAppContainer.current.time
    val chosen = linked.taskId == task.task.id && linked.subtaskId == null
    PickerRow(
        task.task.title,
        listOfNotNull(task.project.name, task.task.dueDate?.let { dayText(it, time.today()) }).joinToString(" · "),
        if (chosen) R.drawable.ic_check else R.drawable.ic_radio_button_unchecked,
        Modifier.testTag(TimerTags.pickTask(task.task.id)),
        iconTint = task.project.color.asContentColor(),
        selected = chosen,
    ) { onPick(FocusLink(taskId = task.task.id)) }
}

@Composable
private fun PickerRow(
    title: String,
    summary: String?,
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    ListItem(
        onClick = onClick,
        modifier = modifier,
        colors = ListItemDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        leadingContent = { Icon(painterResource(icon), contentDescription = null, tint = iconTint) },
        supportingContent = summary?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    ) { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

private fun TaskWithDetails.matches(text: String) = text.isEmpty() ||
    task.title.contains(text, ignoreCase = true) ||
    project.name.contains(text, ignoreCase = true) ||
    subtasks.any { it.title.contains(text, ignoreCase = true) }
