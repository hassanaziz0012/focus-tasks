package app.focustasks.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Quick add, also opened by widgets. [scope] is a `TaskScope.key`, [date] an ISO date. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun QuickAddRoute(scope: String?, date: String?, navigator: Navigator) {
    // TODO(feature/tasks): build this screen.
    StubScreen(stringResource(R.string.quick_add_title), onBack = navigator::back)
}
