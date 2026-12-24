package app.focustasks.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.TaskListDest
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.EmptyState
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.ProjectStatus
import app.focustasks.domain.tasks.TaskScope
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.flow.map

fun restoreTag(projectId: Long) = "restore_project_$projectId"

/** Completed and archived projects, to look into or restore them. */
@Composable
fun ArchivedProjectsRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val actions = rememberTaskActions()
    val projects by remember {
        container.projects.observeAllProjects().map { all -> all.filter { it.status != ProjectStatus.ACTIVE } }
    }.collectAsStateWithLifecycle(null)
    ArchivedProjectsScreen(
        projects = projects,
        onOpen = { navigator.navigate(TaskListDest(TaskScope.Project(it).key)) },
        onRestore = { actions.setProjectStatus(it.id, it.name, ProjectStatus.ACTIVE) },
        onBack = navigator::back,
    )
}

@Composable
fun ArchivedProjectsScreen(projects: List<ProjectEntity>?, onOpen: (Long) -> Unit, onRestore: (ProjectEntity) -> Unit, onBack: () -> Unit) {
    AppScaffold(stringResource(R.string.archived_projects_title), onBack = onBack) { padding ->
        if (projects == null) return@AppScaffold
        if (projects.isEmpty()) {
            return@AppScaffold EmptyState(
                R.drawable.ic_archive,
                stringResource(R.string.tasks_empty_archive_title),
                stringResource(R.string.tasks_empty_archive_text),
                Modifier.padding(padding),
            )
        }
        LazyColumn(
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            listOf(ProjectStatus.COMPLETED to R.string.tasks_completed, ProjectStatus.ARCHIVED to R.string.tasks_archived).forEach { (status, title) ->
                val group = projects.filter { it.status == status }
                if (group.isEmpty()) return@forEach
                item(key = status.name) {
                    SectionHeader(stringResource(title), Modifier.widthIn(max = ListMaxWidth).padding(top = 8.dp).padding(horizontal = 8.dp))
                }
                itemsIndexed(group, key = { _, it -> it.id }) { index, project ->
                    SegmentedListItem(
                        onClick = { onOpen(project.id) },
                        shapes = ListItemDefaults.segmentedShapes(index, group.size),
                        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.widthIn(max = ListMaxWidth).padding(horizontal = 16.dp).animateItem(),
                        leadingContent = { ProjectBadge(project.icon, project.color) },
                        trailingContent = {
                            TextButton({ onRestore(project) }, ButtonDefaults.shapes(), Modifier.testTag(restoreTag(project.id))) {
                                Text(stringResource(R.string.tasks_restore))
                            }
                        },
                    ) { Text(project.name) }
                }
            }
        }
    }
}
