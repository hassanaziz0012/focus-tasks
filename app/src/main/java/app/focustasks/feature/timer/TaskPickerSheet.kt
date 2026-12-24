@file:OptIn(ExperimentalMaterial3Api::class)

package app.focustasks.feature.timer

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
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
        val rows = pickerRows(shown, linked, text, onPick, onCreate)
        LazyColumn(
            Modifier.weight(1f, fill = false).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            itemsIndexed(rows, key = { _, row -> row.tag }) { index, row -> PickerRow(row, index, rows.size) }
            if (tasks != null && tasks.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.timer_picker_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}

private class PickerRow(
    val tag: String,
    val title: String,
    @param:DrawableRes val icon: Int,
    val onClick: () -> Unit,
    val summary: String? = null,
    /** ARGB of the project, for the icon. */
    val color: Int? = null,
    val selected: Boolean = false,
    val indented: Boolean = false,
)

@Composable
private fun pickerRows(
    tasks: List<TaskWithDetails>,
    linked: FocusLink,
    query: String,
    onPick: (FocusLink) -> Unit,
    onCreate: (String) -> Unit,
): List<PickerRow> {
    val today = LocalAppContainer.current.time.today()
    return buildList {
        if (query.isNotEmpty()) {
            add(PickerRow(TimerTags.PICKER_CREATE, stringResource(R.string.timer_picker_create, query), R.drawable.ic_add, { onCreate(query) }))
        } else if (linked != FocusLink.None) {
            add(PickerRow(TimerTags.PICKER_NONE, stringResource(R.string.timer_picker_none), R.drawable.ic_link_off, { onPick(FocusLink.None) }))
        }
        tasks.forEach { task ->
            val chosen = linked.taskId == task.task.id && linked.subtaskId == null
            add(
                PickerRow(
                    TimerTags.pickTask(task.task.id),
                    task.task.title,
                    if (chosen) R.drawable.ic_check else R.drawable.ic_radio_button_unchecked,
                    { onPick(FocusLink(taskId = task.task.id)) },
                    summary = listOfNotNull(task.project.name, task.task.dueDate?.let { dayText(it, today) }).joinToString(" · "),
                    color = task.project.color,
                    selected = chosen,
                ),
            )
            task.subtasks.filterNot { it.isCompleted }.sortedBy { it.sortOrder }.forEach { subtask ->
                val isChosen = linked.subtaskId == subtask.id
                add(
                    PickerRow(
                        TimerTags.pickSubtask(subtask.id),
                        subtask.title,
                        if (isChosen) R.drawable.ic_check else R.drawable.ic_subdirectory_arrow_right,
                        { onPick(FocusLink(taskId = task.task.id, subtaskId = subtask.id)) },
                        selected = isChosen,
                        indented = true,
                    ),
                )
            }
        }
    }
}

@Composable
private fun PickerRow(row: PickerRow, index: Int, count: Int) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = row.onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = ListItemDefaults.segmentedColors(containerColor = if (row.selected) colors.secondaryContainer else colors.surfaceContainerHigh),
        modifier = Modifier.testTag(row.tag),
        contentPadding = PaddingValues(start = if (row.indented) 40.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        leadingContent = { Icon(painterResource(row.icon), contentDescription = null, tint = row.color?.asContentColor() ?: colors.onSurfaceVariant) },
        supportingContent = row.summary?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    ) { Text(row.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

private fun TaskWithDetails.matches(text: String) = text.isEmpty() ||
    task.title.contains(text, ignoreCase = true) ||
    project.name.contains(text, ignoreCase = true) ||
    subtasks.any { it.title.contains(text, ignoreCase = true) }
