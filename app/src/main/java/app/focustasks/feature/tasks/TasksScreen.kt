@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.AppIcon
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.LoadingState
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.durationText
import app.focustasks.core.ui.theme.asContainerColor
import app.focustasks.core.ui.theme.asContentColor
import app.focustasks.core.ui.theme.tabularDigits
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.tasks.moved

object TasksTags {
    const val HOME = "tasks_home"
    const val WELCOME = "tasks_welcome"
    const val WELCOME_ADD = "tasks_welcome_add"
    const val WELCOME_FOCUS = "tasks_welcome_focus"
    const val SEARCH = "tasks_search"
    const val MENU = "tasks_menu"
    const val NEW_PROJECT = "tasks_new_project"
    const val NEW_FOLDER = "tasks_new_folder"
    const val REORDER = "tasks_reorder"
    const val REORDER_DONE = "tasks_reorder_done"
    const val ARCHIVED = "tasks_archived"
    const val MANAGE_TAGS = "tasks_tags"
    const val SETTINGS = "tasks_settings"

    /** The tile or row that opens a list, by `TaskScope.key`. */
    fun list(scope: TaskScope) = "open_${scope.key}"
    fun collapse(folderId: Long) = "collapse_$folderId"
    fun handle(key: String) = "handle_$key"
}

interface TasksCallbacks : TaskRowListener {
    fun onOpenList(scope: TaskScope) {}
    fun onAdd() {}
    fun onTimer() {}
    fun onSearch() {}
    fun onNewProject(folderId: Long? = null) {}
    fun onNewFolder() {}
    fun onEditProject(id: Long) {}
    fun onEditFolder(id: Long) {}
    fun onTags() {}
    fun onArchived() {}
    fun onSettings() {}
    fun onCollapse(folderId: Long, collapsed: Boolean) {}
    fun onReorderProjects(ids: List<Long>) {}
    fun onReorderFolders(ids: List<Long>) {}
}

/** [selected] is the list shown beside this one on wide windows, null on phones. */
@Composable
fun TasksScreen(state: TasksState, callbacks: TasksCallbacks, selected: TaskScope? = null) {
    var reordering by rememberSaveable { mutableStateOf(false) }
    AppScaffold(
        title = stringResource(if (reordering) R.string.tasks_reorder_lists else R.string.tasks_title),
        actions = {
            if (reordering) {
                TextButton({ reordering = false }, ButtonDefaults.shapes(), Modifier.testTag(TasksTags.REORDER_DONE)) {
                    Text(stringResource(R.string.action_done))
                }
            } else {
                BarAction(R.drawable.ic_search, R.string.tasks_search_tasks, TasksTags.SEARCH, callbacks::onSearch)
                HomeMenu(state, callbacks) { reordering = true }
            }
        },
        floatingActionButton = { if (selected == null && !reordering) AddButton(onClick = callbacks::onAdd) },
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))
            reordering -> ReorderLists(state, callbacks, padding)
            else -> Overview(state, callbacks, selected, padding)
        }
    }
}

@Composable
private fun HomeMenu(state: TasksState, callbacks: TasksCallbacks, onReorder: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    @Composable
    fun item(text: Int, icon: Int, tag: String, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(stringResource(text)) },
        leadingIcon = { Icon(painterResource(icon), null) },
        onClick = {
            open = false
            onClick()
        },
        modifier = Modifier.testTag(tag),
    )
    Box {
        BarAction(R.drawable.ic_more_vert, R.string.tasks_more_options, TasksTags.MENU) { open = true }
        DropdownMenu(open, { open = false }) {
            item(R.string.tasks_new_project, R.drawable.ic_add, TasksTags.NEW_PROJECT) { callbacks.onNewProject() }
            item(R.string.tasks_new_folder, R.drawable.ic_folder, TasksTags.NEW_FOLDER, callbacks::onNewFolder)
            if (state.projects.size + state.folders.sumOf { it.projects.size } > 1 || state.folders.size > 1) {
                item(R.string.tasks_reorder_lists, R.drawable.ic_drag_indicator, TasksTags.REORDER, onReorder)
            }
            item(R.string.tags_title, R.drawable.ic_sell, TasksTags.MANAGE_TAGS, callbacks::onTags)
            item(R.string.archived_projects_title, R.drawable.ic_archive, TasksTags.ARCHIVED, callbacks::onArchived)
            item(R.string.task_settings_title, R.drawable.ic_tune, TasksTags.SETTINGS, callbacks::onSettings)
        }
    }
}

@Composable
private fun listPadding(padding: PaddingValues): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = padding.calculateStartPadding(direction),
        end = padding.calculateEndPadding(direction),
        top = padding.calculateTopPadding(),
        bottom = padding.calculateBottomPadding() + 112.dp,
    )
}

@Composable
private fun Overview(state: TasksState, callbacks: TasksCallbacks, selected: TaskScope?, padding: PaddingValues) {
    val model = remember(state) { TaskRowModel(today = state.today, showDate = false, focusing = state.focusing) }
    LazyColumn(
        contentPadding = listPadding(padding),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize().testTag(TasksTags.HOME),
    ) {
        if (state.newcomer) item(key = "welcome", contentType = "welcome") { WelcomeCard(callbacks) }
        item(key = "today", contentType = "today") { TodayCard(state) { callbacks.onOpenList(TaskScope.Smart(SmartList.TODAY)) } }
        // Beside an open list these would be shown twice.
        if (selected == null) {
            taskItems(state.upNext, model, callbacks, itemModifier = { Modifier.widthIn(max = ListMaxWidth).animateItem() })
        }
        item(key = "lists", contentType = "lists") { SmartTiles(state, selected, callbacks) }
        item(key = "projects_header", contentType = "header") {
            SectionHeader(
                stringResource(R.string.tasks_projects),
                Modifier.widthIn(max = ListMaxWidth).padding(top = 8.dp).padding(start = 8.dp, end = 0.dp),
            ) {
                IconButton({ callbacks.onNewProject() }, IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.tasks_new_project), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        projectRows(state.projects, callbacks, selected, first = 0, count = state.projects.size)
        state.folders.forEach { item ->
            val shown = if (item.folder.collapsed) emptyList() else item.projects
            item(key = "folder:${item.folder.id}", contentType = "folder") {
                FolderRow(item, RowPosition(0, shown.size + 1), selected, callbacks, Modifier.padding(top = 6.dp).animateItem())
            }
            projectRows(shown, callbacks, selected, first = 1, count = shown.size + 1)
        }
        if (state.tags.isNotEmpty()) {
            item(key = "tags", contentType = "tags") { TagChips(state, callbacks) }
        }
    }
}

/** The first thing anybody sees. It goes away with the first task or focus. */
@Composable
private fun WelcomeCard(callbacks: TasksCallbacks) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
        shape = MaterialTheme.shapes.extraLargeIncreased,
        modifier = Modifier
            .widthIn(max = ListMaxWidth)
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 10.dp)
            .testTag(TasksTags.WELCOME),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                stringResource(R.string.tasks_welcome_title),
                style = MaterialTheme.typography.headlineMediumEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.tasks_welcome_text), style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(
                    onClick = callbacks::onAdd,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.tertiary, contentColor = colors.onTertiary),
                    modifier = Modifier.testTag(TasksTags.WELCOME_ADD),
                ) { Text(stringResource(R.string.tasks_welcome_add)) }
                TextButton(
                    onClick = callbacks::onTimer,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onTertiaryContainer),
                    modifier = Modifier.testTag(TasksTags.WELCOME_FOCUS),
                ) { Text(stringResource(R.string.tasks_welcome_focus)) }
            }
        }
    }
}

/** The hero of the tab: what is left today, and how far the day is. */
@Composable
private fun TodayCard(state: TasksState, onOpen: () -> Unit) {
    val summary = state.summary
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onOpen,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        shape = MaterialTheme.shapes.extraLargeIncreased,
        modifier = Modifier
            .widthIn(max = ListMaxWidth)
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 10.dp)
            .testTag(TasksTags.list(TaskScope.Smart(SmartList.TODAY))),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.day_today), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        when {
                            summary.openTasks > 0 -> pluralStringResource(R.plurals.tasks_left, summary.openTasks, summary.openTasks)
                            summary.completedTasks > 0 -> stringResource(R.string.tasks_today_all_done)
                            else -> stringResource(R.string.tasks_today_nothing)
                        },
                        style = MaterialTheme.typography.headlineLargeEmphasized,
                    )
                }
                Box(
                    Modifier.size(56.dp).background(colors.primary, MaterialShapes.Sunny.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(if (summary.openTasks == 0 && summary.completedTasks > 0) R.drawable.ic_check else R.drawable.ic_arrow_forward),
                        contentDescription = null,
                        tint = colors.onPrimary,
                    )
                }
            }
            val all = summary.openTasks + summary.completedTasks
            if (all > 0) {
                LinearWavyProgressIndicator(
                    progress = { summary.completedTasks / all.toFloat() },
                    color = colors.primary,
                    trackColor = colors.onPrimaryContainer.copy(alpha = 0.16f),
                    // The text below says the same.
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val color = colors.onPrimaryContainer
                Fact(R.drawable.ic_check_circle, pluralStringResource(R.plurals.tasks_done_count, summary.completedTasks, summary.completedTasks), color = color)
                if (summary.estimatedMinutes > 0) {
                    Fact(R.drawable.ic_hourglass_top, stringResource(R.string.tasks_time_left, minutesText(summary.estimatedMinutes)), color = color)
                }
                if (summary.focusedMillis > 0) {
                    Fact(R.drawable.ic_timer, stringResource(R.string.tasks_time_focused, durationText(summary.focusedMillis)), color = color)
                }
                if (state.overdue > 0) {
                    Fact(R.drawable.ic_error, pluralStringResource(R.plurals.tasks_overdue_count, state.overdue, state.overdue), color = colors.error)
                }
            }
        }
    }
}

@Composable
private fun SmartTiles(state: TasksState, selected: TaskScope?, callbacks: TasksCallbacks) {
    val lists = SmartList.entries.filter { it != SmartList.TODAY && it !in state.hiddenLists }
    if (lists.isEmpty()) return
    // Two short columns hold the names, unless the text is very large.
    val columns = if (LocalConfiguration.current.fontScale > 1.5f) 1 else 2
    Column(
        Modifier.widthIn(max = ListMaxWidth).padding(horizontal = 16.dp).padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        lists.chunked(columns).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { list ->
                    val scope = TaskScope.Smart(list)
                    SmartTile(list, state.counts[list], scope == selected, Modifier.weight(1f).fillMaxHeight()) { callbacks.onOpenList(scope) }
                }
                if (pair.size < columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SmartTile(list: SmartList, count: Int?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainer,
        shape = if (selected) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.large,
        modifier = modifier.heightIn(min = 56.dp).testTag(TasksTags.list(TaskScope.Smart(list))),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(list.icon), contentDescription = null, tint = colors.primary)
            Text(
                stringResource(list.title),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (count != null) Text("$count", style = MaterialTheme.typography.titleMediumEmphasized.tabularDigits(), color = colors.onSurfaceVariant)
        }
    }
}

private fun LazyListScope.projectRows(items: List<ProjectItem>, callbacks: TasksCallbacks, selected: TaskScope?, first: Int, count: Int) {
    itemsIndexed(items, key = { _, it -> "project:${it.project.id}" }, contentType = { _, _ -> "project" }) { index, item ->
        val scope = TaskScope.Project(item.project.id)
        ListRow(
            position = RowPosition(first + index, count),
            name = item.project.name,
            minutes = item.minutes,
            count = item.openTasks,
            selected = scope == selected,
            onClick = { callbacks.onOpenList(scope) },
            onLongClick = { callbacks.onEditProject(item.project.id) },
            modifier = Modifier.animateItem().testTag(TasksTags.list(scope)),
            indent = first > 0,
        ) { ProjectBadge(item.project.icon, item.project.color) }
    }
}

@Composable
internal fun ProjectBadge(icon: String, color: Int) {
    Box(Modifier.size(40.dp).background(color.asContainerColor(), MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
        Icon(painterResource(AppIcon.of(icon).drawable), contentDescription = null, tint = color.asContentColor(), modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun FolderRow(item: FolderItem, position: RowPosition, selected: TaskScope?, callbacks: TasksCallbacks, modifier: Modifier) {
    val folder = item.folder
    val scope = TaskScope.Folder(folder.id)
    val state = stringResource(if (folder.collapsed) R.string.tasks_state_collapsed else R.string.tasks_state_expanded)
    ListRow(
        position = position,
        name = folder.name,
        minutes = item.projects.sumOf { it.minutes },
        count = item.projects.sumOf { it.openTasks },
        selected = scope == selected,
        onClick = { callbacks.onOpenList(scope) },
        onLongClick = { callbacks.onEditFolder(folder.id) },
        modifier = modifier.testTag(TasksTags.list(scope)),
        trailing = {
            IconButton(
                { callbacks.onCollapse(folder.id, !folder.collapsed) },
                IconButtonDefaults.shapes(),
                Modifier.testTag(TasksTags.collapse(folder.id)).semantics { stateDescription = state },
            ) {
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    stringResource(R.string.tasks_fold, folder.name),
                    Modifier.graphicsLayer { rotationZ = if (folder.collapsed) 0f else 180f },
                )
            }
        },
    ) {
        Icon(
            painterResource(if (folder.collapsed) R.drawable.ic_folder_fill else R.drawable.ic_folder_open),
            contentDescription = null,
            tint = folder.color.asContentColor(),
            modifier = Modifier.padding(8.dp),
        )
    }
}

/** A project or folder with its open tasks and planned time. */
@Composable
private fun ListRow(
    position: RowPosition,
    name: String,
    minutes: Int,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier,
    indent: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    leading: @Composable () -> Unit,
) {
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(position.index, position.count),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        onLongClick = onLongClick,
        onLongClickLabel = stringResource(R.string.action_edit),
        modifier = modifier.widthIn(max = ListMaxWidth).padding(horizontal = 16.dp),
        contentPadding = PaddingValues(start = if (indent) 24.dp else 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        leadingContent = leading,
        supportingContent = if (minutes > 0) ({ Text(stringResource(R.string.tasks_time_planned, minutesText(minutes))) }) else null,
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val left = pluralStringResource(R.plurals.tasks_left, count, count)
                Text(
                    if (count > 0) "$count" else "",
                    style = MaterialTheme.typography.titleMedium.tabularDigits(),
                    modifier = Modifier.padding(end = if (trailing == null) 16.dp else 0.dp).clearAndSetSemantics { contentDescription = left },
                )
                trailing?.invoke()
            }
        },
    ) { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun TagChips(state: TasksState, callbacks: TasksCallbacks) {
    Column(Modifier.widthIn(max = ListMaxWidth)) {
        SectionHeader(stringResource(R.string.tags_title), Modifier.padding(top = 8.dp).padding(horizontal = 8.dp)) {
            TextButton(callbacks::onTags, ButtonDefaults.shapes()) { Text(stringResource(R.string.tasks_manage)) }
        }
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.tags.forEach { item ->
                val scope = TaskScope.Tag(item.tag.id)
                AssistChip(
                    onClick = { callbacks.onOpenList(scope) },
                    label = { Text("#${item.tag.name}  ${item.openTasks}", color = item.tag.color.asContentColor()) },
                    modifier = Modifier.testTag(TasksTags.list(scope)),
                )
            }
        }
    }
}

/** Folders and projects with drag handles. Projects move within their folder; the editor changes the folder. */
@Composable
private fun ReorderLists(state: TasksState, callbacks: TasksCallbacks, padding: PaddingValues) {
    val listState = rememberLazyListState()
    val groups: List<Pair<String, List<String>>> = buildList {
        if (state.folders.size > 1) add("folders" to state.folders.map { "folder:${it.folder.id}" })
        val loose = state.projects.filterNot { it.project.isInbox }
        if (loose.isNotEmpty()) add("projects" to loose.map { "project:${it.project.id}" })
        state.folders.filter { it.projects.isNotEmpty() }
            .forEach { item -> add("in:${item.folder.id}" to item.projects.map { "project:${it.project.id}" }) }
    }
    val dragOrder = remember(groups) { mutableStateMapOf<String, List<String>>() }
    val names = remember(state) {
        state.folders.associate { "folder:${it.folder.id}" to it.folder.name } +
            (state.projects + state.folders.flatMap { it.projects }).associate { "project:${it.project.id}" to it.project.name }
    }
    fun commit(group: String, keys: List<String>) {
        val ids = keys.map { it.substringAfter(':').toLong() }
        if (group == "folders") callbacks.onReorderFolders(ids) else callbacks.onReorderProjects(allProjects(state, keys))
    }
    val shown = groups.map { (group, keys) -> group to (dragOrder[group] ?: keys) }
    val reorder = rememberReorderState(
        listState,
        onMove = { from, to ->
            val (group, keys) = shown.firstOrNull { from in it.second && to in it.second } ?: return@rememberReorderState false
            dragOrder[group] = keys.moved(keys.indexOf(from), keys.indexOf(to))
            true
        },
        onDrop = { dragOrder.forEach { (group, keys) -> commit(group, keys) } },
    )
    LazyColumn(
        state = listState,
        contentPadding = listPadding(padding),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize(),
    ) {
        shown.forEach { (group, keys) ->
            item(key = group) {
                val title = when (group) {
                    "folders" -> stringResource(R.string.tasks_folders)
                    "projects" -> stringResource(R.string.tasks_projects)
                    else -> names["folder:${group.substringAfter(':')}"].orEmpty()
                }
                SectionHeader(title, Modifier.widthIn(max = ListMaxWidth).padding(top = 12.dp).padding(horizontal = 8.dp))
            }
            itemsIndexed(keys, key = { _, key -> key }) { index, key ->
                val id = key.substringAfter(':').toLong()
                SegmentedListItem(
                    onClick = { if (key.startsWith("folder")) callbacks.onEditFolder(id) else callbacks.onEditProject(id) },
                    shapes = ListItemDefaults.segmentedShapes(index, keys.size),
                    colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier
                        .widthIn(max = ListMaxWidth)
                        .then(if (reorder.draggingKey == key) Modifier.reorderable(reorder, key) else Modifier.animateItem())
                        .padding(horizontal = 16.dp),
                    trailingContent = {
                        DragHandle(
                            state = reorder,
                            key = key,
                            name = names[key].orEmpty(),
                            onMoveUp = if (index > 0) ({ commit(group, keys.moved(index, index - 1)) }) else null,
                            onMoveDown = if (index < keys.lastIndex) ({ commit(group, keys.moved(index, index + 1)) }) else null,
                            modifier = Modifier.testTag(TasksTags.handle(key)),
                        )
                    },
                ) { Text(names[key].orEmpty()) }
            }
        }
    }
}

/** `reorderProjects` numbers what it gets, so it needs all projects, with the new order for one group. */
private fun allProjects(state: TasksState, group: List<String>): List<Long> {
    val changed = group.map { it.substringAfter(':').toLong() }
    val all = (state.projects + state.folders.flatMap { it.projects }).filterNot { it.project.isInbox }.sortedBy { it.project.sortOrder }.map { it.project.id }
    val queue = ArrayDeque(changed)
    return all.map { if (it in changed) queue.removeFirst() else it }
}
