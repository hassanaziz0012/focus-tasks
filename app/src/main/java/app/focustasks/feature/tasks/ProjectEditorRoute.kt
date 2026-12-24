package app.focustasks.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Creates a project (in [folderId]) when [projectId] is null. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun ProjectEditorRoute(projectId: Long?, folderId: Long?, navigator: Navigator) {
    // TODO(feature/tasks): build this screen.
    StubScreen(stringResource(R.string.project_editor_title), onBack = navigator::back)
}
