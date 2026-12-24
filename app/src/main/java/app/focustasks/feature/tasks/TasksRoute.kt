package app.focustasks.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Smart lists, folders and projects. The start screen. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun TasksRoute(navigator: Navigator) {
    // TODO(feature/tasks): build this screen.
    StubScreen(stringResource(R.string.tasks_title))
}
