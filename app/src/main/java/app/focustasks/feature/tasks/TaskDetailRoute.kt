package app.focustasks.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Shows and edits one task. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun TaskDetailRoute(taskId: Long, navigator: Navigator) {
    // TODO(feature/tasks): build this screen.
    StubScreen(stringResource(R.string.task_detail_title), onBack = navigator::back)
}
