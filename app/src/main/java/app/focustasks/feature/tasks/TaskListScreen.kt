@file:OptIn(ExperimentalLayoutApi::class)

package app.focustasks.feature.tasks

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.ProjectEditorDest
import app.focustasks.core.nav.FolderEditorDest
import app.focustasks.core.nav.QuickAddDest
import app.focustasks.core.nav.TagsDest
import app.focustasks.core.nav.TaskDetailDest
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.LocalSnackbar
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ChoiceGroup
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.EmptyState
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.durationText
import app.focustasks.core.ui.formatDay
import app.focustasks.core.ui.theme.asContainerColor
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.db.ViewPrefsEntity
import app.focustasks.domain.tasks.ListSummary
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskGroup
import app.focustasks.domain.tasks.TaskGrouping
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.tasks.TaskSection
import app.focustasks.domain.tasks.TaskSort
import app.focustasks.domain.tasks.moved
import java.time.DayOfWeek
import java.time.LocalDate

object TaskListTags {
    const val LIST = "task_list"
    const val ADD = "task_add"
    const val SUMMARY = "task_list_summary"
    const val SORT = "task_list_sort"
    const val MENU = "task_list_menu"
    const val COMPLETED_HEADER = "task_list_completed"
    const val OLDER = "task_list_older"
    const val SELECT = "task_list_select"
    const val SELECT_ALL = "bulk_all"
    const val BULK_COMPLETE = "bulk_complete"
    const val BULK_DATE = "bulk_date"
    const val BULK_MOVE = "bulk_move"
    const val BULK_PRIORITY = "bulk_priority"
    const val BULK_TAGS = "bulk_tags"
    const val BULK_DELETE = "bulk_delete"
    const val MOVE_TO_TODAY = "overdue_to_today"
    fun sort(sort: TaskSort) = "sort_${sort.name}"
    fun group(key: String) = "group_$key"
}

/** What the list screen can ask for. */
interface TaskListCallbacks : TaskRowListener {
    fun onAdd(date: LocalDate? = null) {}
    /** Changes the stored preferences, which can be newer than the ones on screen. */
    fun onPrefs(change: (ViewPrefsEntity) -> ViewPrefsEntity) {}
    fun onReorder(ids: List<Long>) {}
    fun onOlder() {}
    fun onStartSelecting() {}
    fun onSelectAll() {}
    fun onClearSelection() {}
    fun onEditList() {}
    fun onMoveToToday(ids: Set<Long>) {}
    fun onBulkComplete(ids: Set<Long>, completed: Boolean) {}
    fun onBulkDelete(ids: Set<Long>) {}
    fun onBulkDate(ids: Set<Long>, date: LocalDate?) {}
    fun onBulkMove(ids: Set<Long>, projectId: Long) {}
    fun onBulkPriority(ids: Set<Long>, priority: Priority) {}
    fun onBulkTags(ids: Set<Long>, add: Set<Long>, remove: Set<Long>) {}
    fun onCreateTag(name: String, created: (Long) -> Unit) {}
}

/** One task list. [scope] is a `TaskScope.key`. */
@Composable
fun TaskListRoute(scope: String, navigator: Navigator) = TaskListPane(TaskScope.parse(scope), navigator, navigator::back)

/** [onBack] is null when the list stands next to the overview on a wide window. */
@Composable
fun TaskListPane(scope: TaskScope, navigator: Navigator, onBack: (() -> Unit)?) {
    val container = LocalAppContainer.current
    val vm = appViewModel(key = scope.key) { TaskListViewModel(it, scope) }
    val actions = rememberTaskActions()
    val state by vm.state.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val folds by vm.foldChanged.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()

    LaunchedEffect(scope) {
        container.settings.update { it.copy(tasks = it.tasks.copy(lastScope = scope.key)) }
    }
    // An old "Undo" message would lie on top of the bar with the bulk actions.
    val snackbar = LocalSnackbar.current
    LaunchedEffect(selection.isNullOrEmpty()) { if (!selection.isNullOrEmpty()) snackbar.currentSnackbarData?.dismiss() }
    if (state.header == ListHeader.Missing && onBack != null) LaunchedEffect(Unit) { onBack() }

    val callbacks = remember(vm, actions, navigator) {
        object : TaskListCallbacks {
            override fun onOpen(id: Long) = navigator.navigate(TaskDetailDest(id))
            override fun onCheck(id: Long, completed: Boolean) = actions.setCompleted(setOf(id), completed)
            override fun onPlay(id: Long, subtaskId: Long?) {
                actions.startFocus(id, subtaskId)
                navigator.navigate(TimerDest)
            }
            override fun onSelect(id: Long) = vm.toggleSelected(id)
            override val onLongPress: (Long) -> Unit = vm::longPress
            override fun onExpand(id: Long) = vm.toggleFold(id)
            override fun onCheckSubtask(id: Long, completed: Boolean) = actions.setSubtaskCompleted(id, completed)
            override fun onAdd(date: LocalDate?) = navigator.navigate(QuickAddDest(scope.key, date?.toString()))
            override fun onPrefs(change: (ViewPrefsEntity) -> ViewPrefsEntity) = vm.changePrefs(change)
            override fun onReorder(ids: List<Long>) = vm.reorder(ids)
            override fun onOlder() = vm.showOlder()
            override fun onStartSelecting() = vm.startSelecting()
            override fun onSelectAll() = vm.selectAll()
            override fun onClearSelection() = vm.clearSelection()
            override fun onEditList() = when (scope) {
                is TaskScope.Project -> navigator.navigate(ProjectEditorDest(scope.id))
                is TaskScope.Folder -> navigator.navigate(FolderEditorDest(scope.id))
                else -> navigator.navigate(TagsDest)
            }
            override fun onMoveToToday(ids: Set<Long>) = actions.setDue(ids, container.time.today())
            override fun onBulkComplete(ids: Set<Long>, completed: Boolean) = done { actions.setCompleted(ids, completed) }
            override fun onBulkDelete(ids: Set<Long>) = done { actions.delete(ids) }
            override fun onBulkDate(ids: Set<Long>, date: LocalDate?) = done { actions.setDue(ids, date) }
            override fun onBulkMove(ids: Set<Long>, projectId: Long) = done { actions.move(ids, projectId) }
            override fun onBulkPriority(ids: Set<Long>, priority: Priority) = done { actions.setPriority(ids, priority) }
            override fun onBulkTags(ids: Set<Long>, add: Set<Long>, remove: Set<Long>) = done { actions.changeTags(ids, add, remove) }
            override fun onCreateTag(name: String, created: (Long) -> Unit) = createTag(container, actions, name, created)

            private fun done(action: () -> Unit) {
                action()
                vm.clearSelection()
            }
        }
    }
    TaskListScreen(
        state = state,
        selection = selection,
        foldChanged = folds,
        lists = lists,
        weekStart = settings.general.firstDayOfWeek(),
        callbacks = callbacks,
        onBack = onBack,
    )
}

@Composable
fun TaskListScreen(
    state: TaskListState,
    selection: Set<Long>?,
    foldChanged: Set<Long>,
    lists: PickerLists,
    weekStart: DayOfWeek,
    callbacks: TaskListCallbacks,
    onBack: (() -> Unit)?,
) {
    // A task that was completed or deleted elsewhere is no longer selected.
    val visible = remember(state) { state.visibleIds.toSet() }
    val selected = remember(selection, visible) { selection?.filterTo(mutableSetOf()) { it in visible } }
    BackHandler(selection != null, callbacks::onClearSelection)
    var sorting by rememberSaveable { mutableStateOf(false) }
    if (sorting) SortSheet(state.scope, state.prefs, callbacks::onPrefs) { sorting = false }

    AppScaffold(
        title = when {
            selected == null -> headerTitle(state.header)
            selected.isEmpty() -> stringResource(R.string.tasks_select_tasks)
            else -> pluralStringResource(R.plurals.tasks_selected_count, selected.size, selected.size)
        },
        onBack = if (selection != null) callbacks::onClearSelection else onBack,
        actions = {
            if (selection != null) {
                BarAction(R.drawable.ic_select_all, R.string.tasks_select_all, TaskListTags.SELECT_ALL, callbacks::onSelectAll)
            } else if (!state.loading) {
                ListActions(state, callbacks) { sorting = true }
            }
        },
        floatingActionButton = {
            if (selection == null && !state.loading && state.scope != TaskScope.Smart(SmartList.COMPLETED)) AddButton { callbacks.onAdd() }
        },
    ) { padding ->
        if (state.loading) return@AppScaffold LoadingState(Modifier.padding(padding))
        Box(Modifier.fillMaxSize()) {
            if (state.sections.isEmpty() && state.completed.isEmpty() && state.summary.completedTasks == 0) {
                EmptyList(state.scope, callbacks, Modifier.padding(padding))
            } else {
                TaskListContent(state, selected, foldChanged, callbacks, padding)
            }
            AnimatedVisibility(
                visible = !selected.isNullOrEmpty(),
                enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeIn(),
                exit = slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding() + 16.dp),
            ) {
                val items = remember(state, selected) { state.allTasks.filter { it.task.id in selected.orEmpty() } }
                BulkBar(items, lists, state.today, weekStart, callbacks)
            }
        }
    }
}

private val TaskListState.allTasks: List<TaskWithDetails> get() = sections.flatMap { it.tasks } + completed

@Composable
fun AddButton(modifier: Modifier = Modifier, onClick: () -> Unit) = FloatingActionButton(
    onClick = onClick,
    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    modifier = modifier.testTag(TaskListTags.ADD),
) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.tasks_add_task)) }

@Composable
internal fun BarAction(@DrawableRes icon: Int, label: Int, tag: String, onClick: () -> Unit) =
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes(), modifier = Modifier.testTag(tag)) {
        Icon(painterResource(icon), stringResource(label))
    }

@Composable
private fun RowScope.ListActions(state: TaskListState, callbacks: TaskListCallbacks, onSort: () -> Unit) {
    if (state.scope != TaskScope.Smart(SmartList.COMPLETED)) {
        BarAction(R.drawable.ic_sort, R.string.tasks_sort_and_group, TaskListTags.SORT, onSort)
    }
    var open by remember { mutableStateOf(false) }
    Box {
        BarAction(R.drawable.ic_more_vert, R.string.tasks_more_options, TaskListTags.MENU) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = {
                    Text(stringResource(if (state.prefs.sort == TaskSort.MANUAL && state.sections.isNotEmpty()) R.string.tasks_select_or_reorder else R.string.tasks_select_tasks))
                },
                leadingIcon = { Icon(painterResource(R.drawable.ic_checklist), null) },
                onClick = {
                    open = false
                    callbacks.onStartSelecting()
                },
                modifier = Modifier.testTag(TaskListTags.SELECT),
            )
            val edit = when (state.scope) {
                is TaskScope.Project -> R.string.tasks_edit_project
                is TaskScope.Folder -> R.string.tasks_edit_folder
                is TaskScope.Tag -> R.string.tasks_edit_tags
                is TaskScope.Smart -> null
            }
            if (edit != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(edit)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_edit), null) },
                    onClick = {
                        open = false
                        callbacks.onEditList()
                    },
                )
            }
        }
    }
}

@Composable
private fun TaskListContent(
    state: TaskListState,
    selection: Set<Long>?,
    foldChanged: Set<Long>,
    callbacks: TaskListCallbacks,
    padding: PaddingValues,
) {
    val listState = rememberLazyListState()
    // While dragging, and until the database has the new order, rows follow this instead of the state.
    val dragOrder = remember(state.sections) { mutableStateMapOf<String, List<Long>>() }
    val sections = state.sections.map { section ->
        dragOrder[section.group.key]?.let { order -> section.copy(tasks = section.tasks.sortedBy { order.indexOf(it.task.id) }) } ?: section
    }
    val canReorder = selection != null && state.prefs.sort == TaskSort.MANUAL && state.scope != TaskScope.Smart(SmartList.COMPLETED)
    fun move(from: Any, to: Any): Boolean {
        val section = sections.firstOrNull { it.contains(from) && it.contains(to) } ?: return false
        val ids = section.tasks.map { it.task.id }
        dragOrder[section.group.key] = ids.moved(ids.indexOf("$from".toLong()), ids.indexOf("$to".toLong()))
        return true
    }
    val reorder = rememberReorderState(listState, ::move) {
        dragOrder.values.forEach { ids -> callbacks.onReorder(if (state.prefs.descending) ids.reversed() else ids) }
    }
    val expanded = remember(state, foldChanged) {
        state.allTasks.map { it.task.id }.filterTo(mutableSetOf()) { (it in foldChanged) != state.subtasksOpen }
    }
    val model = remember(state, selection, expanded) {
        TaskRowModel(
            today = state.today,
            showProject = state.scope !is TaskScope.Project && state.prefs.grouping != TaskGrouping.PROJECT,
            showDate = true,
            focusing = state.focusing,
            selection = selection,
            expanded = if (canReorder) emptySet() else expanded,
        )
    }
    // Under a heading with the date, only overdue rows still need theirs.
    val datedModel = model.copy(showDate = state.prefs.grouping != TaskGrouping.DATE)
    val direction = LocalLayoutDirection.current
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            start = padding.calculateStartPadding(direction),
            end = padding.calculateEndPadding(direction),
            top = padding.calculateTopPadding(),
            bottom = padding.calculateBottomPadding() + 112.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize().testTag(TaskListTags.LIST),
    ) {
        item(key = "summary", contentType = "summary") { SummaryCard(state.summary, state.header, state.scope) }
        if (sections.isEmpty()) {
            item(key = "all_done", contentType = "note") { AllDone() }
        }
        sections.forEach { section ->
            if (section.group != TaskGroup.All) {
                item(key = "header:${section.group.key}", contentType = "header") {
                    GroupHeader(section, state.today, callbacks, selection == null, Modifier.animateItem())
                }
            }
            taskItems(
                tasks = section.tasks,
                model = datedModel,
                listener = callbacks,
                itemModifier = { item ->
                    val key = "${item.task.id}"
                    // The dragged row follows the finger, so it must not animate to its place as well.
                    Modifier.widthIn(max = ListMaxWidth)
                        .then(if (reorder.draggingKey == key) Modifier.reorderable(reorder, key) else Modifier.animateItem())
                },
                handle = if (!canReorder) {
                    null
                } else {
                    { item, index ->
                        val ids = section.tasks.map { it.task.id }
                        fun shift(to: Int) = callbacks.onReorder(ids.moved(index, to).let { if (state.prefs.descending) it.reversed() else it })
                        DragHandle(
                            state = reorder,
                            key = "${item.task.id}",
                            name = item.task.title,
                            onMoveUp = if (index > 0) ({ shift(index - 1) }) else null,
                            onMoveDown = if (index < ids.lastIndex) ({ shift(index + 1) }) else null,
                            modifier = Modifier.testTag(TaskRowTags.handle(item.task.id)),
                        )
                    }
                },
            )
        }
        if (state.completed.isNotEmpty()) {
            item(key = "header:completed", contentType = "header") {
                CompletedHeader(state.completed.size, state.prefs.showCompleted, state.scope is TaskScope.Smart, Modifier.animateItem()) {
                    val show = !state.prefs.showCompleted
                    callbacks.onPrefs { it.copy(showCompleted = show) }
                }
            }
            if (state.prefs.showCompleted) {
                // Open and completed tasks come from two queries, so for a moment a task can be in both.
                taskItems(state.completed, model, callbacks, keyPrefix = "done:", itemModifier = { Modifier.widthIn(max = ListMaxWidth).animateItem() })
            }
        }
        if (state.hasOlder) {
            item(key = "older") {
                TextButton(callbacks::onOlder, ButtonDefaults.shapes(), Modifier.testTag(TaskListTags.OLDER)) {
                    Text(stringResource(R.string.tasks_show_older))
                }
            }
        }
    }
}

internal val ListMaxWidth = ContentMaxWidth

private fun TaskSection.contains(key: Any) = tasks.any { "${it.task.id}" == key }

@Composable
private fun AllDone() = Text(
    stringResource(R.string.tasks_all_done),
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
)

/** Estimated time, tasks left, time focused and tasks completed. */
@Composable
private fun SummaryCard(summary: ListSummary, header: ListHeader?, scope: TaskScope) {
    val color = when (header) {
        is ListHeader.InProject -> header.project.color.asContainerColor()
        is ListHeader.InFolder -> header.folder.color.asContainerColor()
        is ListHeader.Tagged -> header.tag.color.asContainerColor()
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val completedList = scope == TaskScope.Smart(SmartList.COMPLETED)
    Surface(
        color = color,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.widthIn(max = ListMaxWidth).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp).testTag(TaskListTags.SUMMARY),
    ) {
        FlowRow(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            // As wide as they need to be; what does not fit goes to the next line.
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!completedList) {
                Stat(minutesText(summary.estimatedMinutes), stringResource(R.string.tasks_stat_estimated))
                Stat("${summary.openTasks}", stringResource(R.string.tasks_stat_to_do))
            }
            val today = scope is TaskScope.Smart && scope.list in setOf(SmartList.TODAY, SmartList.COMPLETED)
            Stat(durationText(summary.focusedMillis), stringResource(if (today) R.string.tasks_stat_focused_today else R.string.tasks_stat_focused))
            Stat("${summary.completedTasks}", stringResource(R.string.tasks_stat_completed))
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(Modifier.padding(end = 8.dp).semantics(mergeDescendants = true) {}) {
        Text(value, style = MaterialTheme.typography.titleMediumEmphasized.tabularDigits(), maxLines = 1, softWrap = false)
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun GroupHeader(section: TaskSection, today: LocalDate, callbacks: TaskListCallbacks, enabled: Boolean, modifier: Modifier) {
    val title = groupTitle(section.group, today)
    SectionHeader(
        "$title · ${section.tasks.size}",
        modifier.widthIn(max = ListMaxWidth).padding(top = 12.dp).padding(horizontal = 8.dp).testTag(TaskListTags.group(section.group.key)),
    ) {
        if (section.group == TaskGroup.Overdue && enabled) {
            TextButton(
                { callbacks.onMoveToToday(section.tasks.map { it.task.id }.toSet()) },
                ButtonDefaults.shapes(),
                Modifier.testTag(TaskListTags.MOVE_TO_TODAY),
            ) { Text(stringResource(R.string.tasks_move_to_today)) }
        }
    }
}

@Composable
private fun CompletedHeader(count: Int, open: Boolean, today: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val state = stringResource(if (open) R.string.tasks_state_expanded else R.string.tasks_state_collapsed)
    Box(modifier.widthIn(max = ListMaxWidth).fillMaxWidth().padding(horizontal = 8.dp).padding(top = 12.dp)) {
        TextButton(
            onToggle,
            ButtonDefaults.shapes(),
            Modifier.heightIn(min = 48.dp).testTag(TaskListTags.COMPLETED_HEADER).semantics { stateDescription = state },
        ) {
            Text("${stringResource(if (today) R.string.tasks_completed_today else R.string.tasks_completed)} · $count")
            Icon(
                painterResource(R.drawable.ic_expand_more),
                null,
                Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = if (open) 180f else 0f },
            )
        }
    }
}

@Composable
private fun EmptyList(scope: TaskScope, callbacks: TaskListCallbacks, modifier: Modifier) {
    val (icon, title, text) = when ((scope as? TaskScope.Smart)?.list) {
        SmartList.TODAY -> Triple(R.drawable.ic_wb_sunny, R.string.tasks_empty_today_title, R.string.tasks_empty_today_text)
        SmartList.TOMORROW -> Triple(R.drawable.ic_wb_twilight, R.string.tasks_empty_tomorrow_title, R.string.tasks_empty_tomorrow_text)
        SmartList.WEEK -> Triple(R.drawable.ic_date_range, R.string.tasks_empty_week_title, R.string.tasks_empty_week_text)
        SmartList.PLANNED -> Triple(R.drawable.ic_event_upcoming, R.string.tasks_empty_planned_title, R.string.tasks_empty_planned_text)
        SmartList.SOMEDAY -> Triple(R.drawable.ic_potted_plant, R.string.tasks_empty_someday_title, R.string.tasks_empty_someday_text)
        SmartList.COMPLETED -> Triple(R.drawable.ic_check_circle, R.string.tasks_empty_completed_title, R.string.tasks_empty_completed_text)
        SmartList.ALL, null -> Triple(R.drawable.ic_checklist, R.string.tasks_empty_list_title, R.string.tasks_empty_list_text)
    }
    EmptyState(
        icon = icon,
        title = stringResource(title),
        text = stringResource(text),
        modifier = modifier,
        actionLabel = if (scope == TaskScope.Smart(SmartList.COMPLETED)) null else stringResource(R.string.tasks_add_task),
        onAction = { callbacks.onAdd() },
    )
}

private enum class BulkSheet { DATE, MOVE, PRIORITY, TAGS }

/** The actions for the selected tasks. */
@Composable
private fun BulkBar(items: List<TaskWithDetails>, lists: PickerLists, today: LocalDate, weekStart: DayOfWeek, callbacks: TaskListCallbacks) {
    val ids = items.map { it.task.id }.toSet()
    var sheet by rememberSaveable { mutableStateOf<BulkSheet?>(null) }
    val close = { sheet = null }
    val allDone = items.isNotEmpty() && items.all { it.task.isCompleted }
    HorizontalFloatingToolbar(expanded = true, colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()) {
        BarAction(
            if (allDone) R.drawable.ic_undo else R.drawable.ic_check_circle,
            if (allDone) R.string.tasks_bulk_reopen else R.string.tasks_bulk_complete,
            TaskListTags.BULK_COMPLETE,
        ) { callbacks.onBulkComplete(ids, !allDone) }
        BarAction(R.drawable.ic_event, R.string.tasks_bulk_date, TaskListTags.BULK_DATE) { sheet = BulkSheet.DATE }
        BarAction(R.drawable.ic_move_item, R.string.tasks_bulk_move, TaskListTags.BULK_MOVE) { sheet = BulkSheet.MOVE }
        BarAction(R.drawable.ic_flag, R.string.tasks_bulk_priority, TaskListTags.BULK_PRIORITY) { sheet = BulkSheet.PRIORITY }
        BarAction(R.drawable.ic_sell, R.string.tasks_bulk_tags, TaskListTags.BULK_TAGS) { sheet = BulkSheet.TAGS }
        BarAction(R.drawable.ic_delete, R.string.action_delete, TaskListTags.BULK_DELETE) { callbacks.onBulkDelete(ids) }
    }
    when (sheet) {
        BulkSheet.DATE -> DuePickerSheet(items.commonOrNull { it.task.dueDate }, today, weekStart, { close(); callbacks.onBulkDate(ids, it) }, close)
        BulkSheet.MOVE -> ProjectPickerSheet(lists.projects, lists.folders, items.commonOrNull { it.project.id }, { close(); callbacks.onBulkMove(ids, it) }, close)
        BulkSheet.PRIORITY -> PriorityPickerSheet(items.commonOrNull { it.task.priority }, { close(); callbacks.onBulkPriority(ids, it) }, close)
        BulkSheet.TAGS -> {
            val tagSets = items.map { item -> item.tags.map { it.id }.toSet() }
            val onAll = tagSets.reduceOrNull { a, b -> a intersect b }.orEmpty()
            TagPickerSheet(
                tags = lists.tags,
                onAll = onAll,
                onSome = tagSets.flatten().toSet() - onAll,
                onCreate = callbacks::onCreateTag,
                onApply = { add, remove ->
                    close()
                    callbacks.onBulkTags(ids, add, remove)
                },
                onDismiss = close,
            )
        }
        null -> Unit
    }
}

private fun <T, R> List<T>.commonOrNull(value: (T) -> R): R? = map(value).distinct().singleOrNull()

@Composable
private fun SortSheet(scope: TaskScope, prefs: ViewPrefsEntity, onChange: ((ViewPrefsEntity) -> ViewPrefsEntity) -> Unit, onDismiss: () -> Unit) =
    PickerSheet(stringResource(R.string.tasks_sort_and_group), onDismiss) {
        TaskSort.entries.filter { it != TaskSort.PROJECT || scope !is TaskScope.Project }.forEach { sort ->
            PickRow(
                text = stringResource(sort.label),
                onClick = { onChange { it.copy(sort = sort) } },
                icon = sort.icon,
                selected = prefs.sort == sort,
                modifier = Modifier.testTag(TaskListTags.sort(sort)),
            )
        }
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceGroup(listOf(false, true), prefs.descending, { reversed -> onChange { it.copy(descending = reversed) } }) {
                stringResource(if (it) R.string.tasks_order_reversed else R.string.tasks_order_normal)
            }
            Text(stringResource(R.string.tasks_group_by), style = MaterialTheme.typography.titleSmallEmphasized)
            ChoiceGroup(
                TaskGrouping.entries.filter { it != TaskGrouping.PROJECT || scope !is TaskScope.Project },
                prefs.grouping,
                { grouping -> onChange { it.copy(grouping = grouping) } },
            ) {
                stringResource(
                    when (it) {
                        TaskGrouping.NONE -> R.string.tasks_group_none
                        TaskGrouping.PROJECT -> R.string.tasks_sort_project
                        TaskGrouping.DATE -> R.string.tasks_group_date
                        TaskGrouping.PRIORITY -> R.string.tasks_sort_priority
                    },
                )
            }
        }
    }

private val TaskSort.label: Int
    get() = when (this) {
        TaskSort.MANUAL -> R.string.tasks_sort_manual
        TaskSort.DUE_DATE -> R.string.tasks_sort_due
        TaskSort.PRIORITY -> R.string.tasks_sort_priority
        TaskSort.CREATED -> R.string.tasks_sort_created
        TaskSort.TITLE -> R.string.tasks_sort_title
        TaskSort.PROJECT -> R.string.tasks_sort_project
    }

private val TaskSort.icon: Int
    get() = when (this) {
        TaskSort.MANUAL -> R.drawable.ic_drag_indicator
        TaskSort.DUE_DATE -> R.drawable.ic_event
        TaskSort.PRIORITY -> R.drawable.ic_flag
        TaskSort.CREATED -> R.drawable.ic_history
        TaskSort.TITLE -> R.drawable.ic_text_fields
        TaskSort.PROJECT -> R.drawable.ic_folder
    }

@Composable
fun headerTitle(header: ListHeader?): String = when (header) {
    is ListHeader.Smart -> stringResource(header.list.title)
    is ListHeader.InProject -> header.project.name
    is ListHeader.InFolder -> header.folder.name
    is ListHeader.Tagged -> "#${header.tag.name}"
    ListHeader.Missing, null -> ""
}

val SmartList.title: Int
    get() = when (this) {
        SmartList.TODAY -> R.string.day_today
        SmartList.TOMORROW -> R.string.day_tomorrow
        SmartList.WEEK -> R.string.tasks_list_week
        SmartList.PLANNED -> R.string.tasks_list_planned
        SmartList.SOMEDAY -> R.string.tasks_list_someday
        SmartList.ALL -> R.string.tasks_list_all
        SmartList.COMPLETED -> R.string.tasks_completed
    }

val SmartList.icon: Int
    get() = when (this) {
        SmartList.TODAY -> R.drawable.ic_wb_sunny
        SmartList.TOMORROW -> R.drawable.ic_wb_twilight
        SmartList.WEEK -> R.drawable.ic_date_range
        SmartList.PLANNED -> R.drawable.ic_event_upcoming
        SmartList.SOMEDAY -> R.drawable.ic_potted_plant
        SmartList.ALL -> R.drawable.ic_checklist
        SmartList.COMPLETED -> R.drawable.ic_check_circle
    }

@Composable
private fun groupTitle(group: TaskGroup, today: LocalDate): String = when (group) {
    TaskGroup.All -> ""
    TaskGroup.Overdue -> stringResource(R.string.tasks_overdue)
    TaskGroup.NoDate -> stringResource(R.string.tasks_no_date)
    is TaskGroup.Day -> formatDay(LocalContext.current, group.date, today)
    is TaskGroup.InProject -> group.project.name
    is TaskGroup.WithPriority ->
        if (group.priority == Priority.NONE) stringResource(R.string.tasks_priority_none) else stringResource(R.string.tasks_priority_state, stringResource(group.priority.label))
}
