package app.focustasks.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Open source libraries, fonts, icons and sounds. */
@Composable
fun LicensesRoute(navigator: Navigator) {
    // TODO(feature/settings): build this screen.
    StubScreen(stringResource(R.string.licenses_title), onBack = navigator::back)
}
