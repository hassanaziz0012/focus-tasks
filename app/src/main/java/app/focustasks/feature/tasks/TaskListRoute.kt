package app.focustasks.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** One list; [scope] is a `TaskScope.key`. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun TaskListRoute(scope: String, navigator: Navigator) {
    // TODO(feature/tasks): build this screen.
    StubScreen(stringResource(R.string.task_list_title), onBack = navigator::back)
}
