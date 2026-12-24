@file:OptIn(ExperimentalLayoutApi::class)

package app.focustasks.feature.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.TaskDetailDest
import app.focustasks.core.ui.AppIcon
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.formatDay
import app.focustasks.core.ui.formatTime
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.repo.NewTask
import app.focustasks.data.settings.TaskSettings
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.tasks.newTaskDefaults
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object QuickAddTags {
    const val TITLE = "quick_add_title"
    const val SAVE = "quick_add_save"
    const val DUE = "quick_add_due"
    const val PROJECT = "quick_add_project"
    const val PRIORITY = "quick_add_priority"
    const val TAGS = "quick_add_tags"
    const val ESTIMATE = "quick_add_estimate"
    const val DETAILS = "quick_add_details"
    const val SCRIM = "quick_add_scrim"
}

/** Quick add, also opened by widgets. [scope] is a `TaskScope.key`, [date] an ISO date. */
@Composable
fun QuickAddRoute(scope: String?, date: String?, navigator: Navigator, startMinute: Int? = null) {
    val container = LocalAppContainer.current
    val actions = rememberTaskActions()
    val lists by remember { container.pickerLists() }.collectAsStateWithLifecycle(PickerLists())
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val today = remember { container.time.today() }
    if (lists.projects.isEmpty()) return
    val defaults = remember {
        val fromScope = newTaskDefaults(scope?.let(TaskScope::parse), today)
        val folderProject = fromScope.folderId?.let { id -> lists.projects.firstOrNull { it.folderId == id }?.id }
        val draft = settings.tasks.newTask()
        draft.copy(
            projectId = (fromScope.projectId ?: folderProject)?.takeIf { id -> lists.projects.any { it.id == id } } ?: ProjectEntity.INBOX_ID,
            dueDate = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: fromScope.dueDate,
            startMinute = startMinute,
            tagIds = listOfNotNull(fromScope.tagId),
        )
    }
    QuickAddSheet(
        defaults = defaults,
        lists = lists,
        today = today,
        weekStart = settings.general.firstDayOfWeek(),
        onAdd = { task, open ->
            if (open) navigator.back()
            actions.launch {
                val id = container.tasks.create(task)
                if (open) withContext(Dispatchers.Main) { navigator.navigate(TaskDetailDest(id)) }
            }
        },
        onCreateTag = { name, created -> createTag(container, actions, name, created) },
        onDismiss = navigator::back,
    )
}

private fun TaskSettings.newTask() = NewTask("", priority = defaultPriority, estimatedPomodoros = defaultEstimate, onTop = newTasksOnTop)

private enum class QuickAddPicker { DUE, PROJECT, PRIORITY, TAGS, ESTIMATE }

/** Stays open after adding, for the next task. [onAdd]'s second argument asks to open the new task. */
@Composable
fun QuickAddSheet(
    defaults: NewTask,
    lists: PickerLists,
    today: LocalDate,
    weekStart: DayOfWeek,
    onAdd: (NewTask, Boolean) -> Unit,
    onCreateTag: (String, (Long) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf(defaults.dueDate) }
    var projectId by rememberSaveable { mutableLongStateOf(defaults.projectId) }
    var priority by rememberSaveable { mutableStateOf(defaults.priority) }
    var estimate by rememberSaveable { mutableIntStateOf(defaults.estimatedPomodoros) }
    var tagIds by rememberSaveable { mutableStateOf(defaults.tagIds) }
    var added by rememberSaveable { mutableIntStateOf(0) }
    var picker by rememberSaveable { mutableStateOf<QuickAddPicker?>(null) }
    val focus = remember { FocusRequester() }
    val close = { picker = null }

    fun save(open: Boolean) {
        if (title.isBlank()) return
        onAdd(
            defaults.copy(
                title = title.trim(),
                dueDate = due,
                startMinute = defaults.startMinute.takeIf { due != null },
                projectId = projectId,
                priority = priority,
                estimatedPomodoros = estimate,
                tagIds = tagIds,
            ),
            open,
        )
        title = ""
        added++
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        // The dialog's own dimming is behind this.
        Box(
            Modifier.fillMaxSize().testTag(QuickAddTags.SCRIM)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
                .clearAndSetSemantics { },
        )
        val visible = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visible,
            enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier.statusBarsPadding(),
        ) {
            LaunchedEffect(Unit) { focus.requestFocus() }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)),
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextField(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = { Text(stringResource(R.string.tasks_quick_add_hint), style = MaterialTheme.typography.titleLarge) },
                        textStyle = MaterialTheme.typography.titleLarge,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions { save(false) },
                        maxLines = 4,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag(QuickAddTags.TITLE),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val project = lists.projects.firstOrNull { it.id == projectId }
                        AddChip(
                            due?.let { listOfNotNull(formatDay(context, it, today), defaults.startMinute?.let { m -> formatTime(context, m) }).joinToString(", ") }
                                ?: stringResource(R.string.tasks_due_date),
                            R.drawable.ic_event, due != null, QuickAddTags.DUE,
                        ) { picker = QuickAddPicker.DUE }
                        AddChip(project?.name.orEmpty(), AppIcon.of(project?.icon.orEmpty()).drawable, projectId != ProjectEntity.INBOX_ID, QuickAddTags.PROJECT) {
                            picker = QuickAddPicker.PROJECT
                        }
                        AddChip(
                            if (priority == Priority.NONE) stringResource(R.string.tasks_priority) else stringResource(priority.label),
                            if (priority == Priority.NONE) R.drawable.ic_flag else R.drawable.ic_flag_fill,
                            priority != Priority.NONE,
                            QuickAddTags.PRIORITY,
                            tint = if (priority == Priority.NONE) null else priorityContentColor(priority),
                        ) { picker = QuickAddPicker.PRIORITY }
                        AddChip(
                            if (estimate == 0) stringResource(R.string.tasks_estimate_short) else pluralStringResource(R.plurals.tasks_pomodoros, estimate, estimate),
                            R.drawable.ic_timer, estimate > 0, QuickAddTags.ESTIMATE,
                        ) { picker = QuickAddPicker.ESTIMATE }
                        AddChip(
                            lists.tags.filter { it.id in tagIds }.joinToString(" ") { "#${it.name}" }.ifEmpty { stringResource(R.string.tags_title) },
                            R.drawable.ic_sell, tagIds.isNotEmpty(), QuickAddTags.TAGS,
                        ) { picker = QuickAddPicker.TAGS }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (added > 0) pluralStringResource(R.plurals.tasks_added_count, added, added) else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(start = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        TextButton({ save(true) }, ButtonDefaults.shapes(), Modifier.testTag(QuickAddTags.DETAILS), enabled = title.isNotBlank()) {
                            Text(stringResource(R.string.tasks_more_details))
                        }
                        FilledIconButton(
                            onClick = { save(false) },
                            enabled = title.isNotBlank(),
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()).testTag(QuickAddTags.SAVE),
                        ) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.tasks_add_task), Modifier.size(IconButtonDefaults.mediumIconSize)) }
                    }
                }
            }
        }
    }
    when (picker) {
        QuickAddPicker.DUE -> DuePickerSheet(due, today, weekStart, { due = it; close() }, close)
        QuickAddPicker.PROJECT -> ProjectPickerSheet(lists.projects, lists.folders, projectId, { projectId = it; close() }, close)
        QuickAddPicker.PRIORITY -> PriorityPickerSheet(priority, { priority = it; close() }, close)
        QuickAddPicker.TAGS -> TagPickerSheet(
            tags = lists.tags,
            onAll = tagIds.toSet(),
            onCreate = onCreateTag,
            onApply = { add, remove ->
                tagIds = tagIds - remove + add
                close()
            },
            onDismiss = close,
        )
        QuickAddPicker.ESTIMATE -> EstimateSheet(estimate, { estimate = it }, close)
        null -> Unit
    }
}

@Composable
internal fun EstimateSheet(value: Int, onChange: (Int) -> Unit, onDismiss: () -> Unit) = PickerSheet(stringResource(R.string.tasks_estimate), onDismiss) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.tasks_estimate_help), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp))
        NumberStepper(value, onChange, 0..99, label = stringResource(R.string.tasks_estimate))
    }
}

@Composable
private fun AddChip(text: String, icon: Int, set: Boolean, tag: String, tint: Color? = null, onClick: () -> Unit) = FilterChip(
    selected = set,
    onClick = onClick,
    label = { Text(text, maxLines = 1) },
    leadingIcon = {
        Icon(painterResource(icon), contentDescription = null, tint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(FilterChipDefaults.IconSize))
    },
    modifier = Modifier.testTag(tag),
)
