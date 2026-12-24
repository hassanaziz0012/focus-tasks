package app.focustasks.feature.reports

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Adds a record (on the ISO [date]) when [sessionId] is null. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun RecordEditorRoute(sessionId: Long?, date: String?, navigator: Navigator) {
    // TODO(feature/reports): build this screen.
    StubScreen(stringResource(R.string.record_editor_title), onBack = navigator::back)
}
