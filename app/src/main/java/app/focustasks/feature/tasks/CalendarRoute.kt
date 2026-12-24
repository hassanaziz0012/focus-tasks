package app.focustasks.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Month and week calendar with the day's tasks and timeline. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun CalendarRoute(navigator: Navigator) {
    // TODO(feature/tasks): build this screen.
    StubScreen(stringResource(R.string.calendar_title))
}
