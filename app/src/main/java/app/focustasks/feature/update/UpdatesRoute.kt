package app.focustasks.feature.update

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Installed version, manual check, changelog, download and install. */
@Composable
fun UpdatesRoute(navigator: Navigator) {
    // TODO(feature/update): build this screen.
    StubScreen(stringResource(R.string.updates_title), onBack = navigator::back)
}
