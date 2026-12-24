package app.focustasks.feature.reports

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** History of focus sessions. */
@Composable
fun FocusRecordsRoute(navigator: Navigator) {
    // TODO(feature/reports): build this screen.
    StubScreen(stringResource(R.string.focus_records_title), onBack = navigator::back)
}
