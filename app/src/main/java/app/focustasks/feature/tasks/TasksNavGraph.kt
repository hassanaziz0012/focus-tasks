package app.focustasks.feature.tasks

import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.toRoute
import app.focustasks.core.nav.ArchivedProjectsDest
import app.focustasks.core.nav.CalendarDest
import app.focustasks.core.nav.FolderEditorDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.ProjectEditorDest
import app.focustasks.core.nav.QuickAddDest
import app.focustasks.core.nav.TagsDest
import app.focustasks.core.nav.TaskDetailDest
import app.focustasks.core.nav.TaskListDest
import app.focustasks.core.nav.TaskSearchDest
import app.focustasks.core.nav.TaskSettingsDest
import app.focustasks.core.nav.TasksDest

fun NavGraphBuilder.tasksNavGraph(navigator: Navigator) {
    composable<TasksDest> { TasksRoute(navigator) }
    composable<CalendarDest> { CalendarRoute(navigator) }
    composable<TaskListDest> { TaskListRoute(it.toRoute<TaskListDest>().scope, navigator) }
    composable<TaskDetailDest> { TaskDetailRoute(it.toRoute<TaskDetailDest>().taskId, navigator) }
    composable<TaskSearchDest> { TaskSearchRoute(navigator) }
    // Full width, so that it can sit on the keyboard.
    dialog<QuickAddDest>(
        dialogProperties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) { entry ->
        val args = entry.toRoute<QuickAddDest>()
        QuickAddRoute(args.scope, args.date, navigator, args.startMinute)
    }
    composable<ProjectEditorDest> { entry ->
        val args = entry.toRoute<ProjectEditorDest>()
        ProjectEditorRoute(args.projectId, args.folderId, navigator)
    }
    composable<FolderEditorDest> { FolderEditorRoute(it.toRoute<FolderEditorDest>().folderId, navigator) }
    composable<TagsDest> { TagsRoute(navigator) }
    composable<TaskSettingsDest> { TaskSettingsRoute(navigator) }
    composable<ArchivedProjectsDest> { ArchivedProjectsRoute(navigator) }
}
