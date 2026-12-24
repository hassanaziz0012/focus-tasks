package app.focustasks.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Completed and archived projects, to restore them. */
@Composable
fun ArchivedProjectsRoute(navigator: Navigator) {
    // TODO(feature/tasks): build this screen.
    StubScreen(stringResource(R.string.archived_projects_title), onBack = navigator::back)
}
