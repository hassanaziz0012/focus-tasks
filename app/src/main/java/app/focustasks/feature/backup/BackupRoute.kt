package app.focustasks.feature.backup

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Export, import and CSV. */
@Composable
fun BackupRoute(navigator: Navigator) {
    // TODO(feature/backup): build this screen.
    StubScreen(stringResource(R.string.backup_title), onBack = navigator::back)
}
