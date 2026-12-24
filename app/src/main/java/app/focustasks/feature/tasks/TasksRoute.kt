package app.focustasks.feature.tasks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import app.focustasks.core.nav.ArchivedProjectsDest
import app.focustasks.core.nav.FolderEditorDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.ProjectEditorDest
import app.focustasks.core.nav.QuickAddDest
import app.focustasks.core.nav.TagsDest
import app.focustasks.core.nav.TaskDetailDest
import app.focustasks.core.nav.TaskListDest
import app.focustasks.core.nav.TaskSearchDest
import app.focustasks.core.nav.TaskSettingsDest
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.appViewModel
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope

/** The Tasks tab: all lists on phones, with the open list beside them on wide windows. */
@Composable
fun TasksRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val vm = appViewModel { TasksViewModel(it) }
    val actions = rememberTaskActions()
    val state by vm.state.collectAsStateWithLifecycle()
    val twoPane = currentWindowAdaptiveInfoV2().windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    var selectedKey by rememberSaveable {
        mutableStateOf(container.settings.settings.value.tasks.lastScope ?: TaskScope.Smart(SmartList.TODAY).key)
    }
    val callbacks = remember(actions, navigator, twoPane) {
        object : TasksCallbacks {
            override fun onOpen(id: Long) = navigator.navigate(TaskDetailDest(id))
            override fun onCheck(id: Long, completed: Boolean) = actions.setCompleted(setOf(id), completed)
            override fun onPlay(id: Long, subtaskId: Long?) {
                actions.startFocus(id, subtaskId)
                navigator.navigate(TimerDest)
            }
            override fun onOpenList(scope: TaskScope) {
                if (twoPane) selectedKey = scope.key else navigator.navigate(TaskListDest(scope.key))
            }
            override fun onAdd() = navigator.navigate(QuickAddDest())
            override fun onTimer() = navigator.navigate(TimerDest)
            override fun onSearch() = navigator.navigate(TaskSearchDest)
            override fun onNewProject(folderId: Long?) = navigator.navigate(ProjectEditorDest(folderId = folderId))
            override fun onNewFolder() = navigator.navigate(FolderEditorDest())
            override fun onEditProject(id: Long) = navigator.navigate(ProjectEditorDest(id))
            override fun onEditFolder(id: Long) = navigator.navigate(FolderEditorDest(id))
            override fun onTags() = navigator.navigate(TagsDest)
            override fun onArchived() = navigator.navigate(ArchivedProjectsDest)
            override fun onSettings() = navigator.navigate(TaskSettingsDest)
            override fun onCollapse(folderId: Long, collapsed: Boolean) =
                actions.launch { container.projects.setCollapsed(folderId, collapsed) }
            override fun onReorderProjects(ids: List<Long>) = actions.launch { container.projects.reorderProjects(ids) }
            override fun onReorderFolders(ids: List<Long>) = actions.launch { container.projects.reorderFolders(ids) }
        }
    }
    if (!twoPane) return TasksScreen(state, callbacks)
    val scope = existingScope(TaskScope.parse(selectedKey), state)
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.width(360.dp).fillMaxHeight()) { TasksScreen(state, callbacks, selected = scope) }
        Box(Modifier.weight(1f)) {
            key(scope.key) { TaskListPane(scope, navigator, onBack = null) }
        }
    }
}

/** The remembered list may have been deleted or archived. */
private fun existingScope(scope: TaskScope, state: TasksState): TaskScope {
    val exists = state.loading || when (scope) {
        is TaskScope.Smart -> true
        is TaskScope.Project -> (state.projects + state.folders.flatMap { it.projects }).any { it.project.id == scope.id }
        is TaskScope.Folder -> state.folders.any { it.folder.id == scope.id }
        is TaskScope.Tag -> state.tags.any { it.tag.id == scope.id }
    }
    return if (exists) scope else TaskScope.Smart(SmartList.TODAY)
}
