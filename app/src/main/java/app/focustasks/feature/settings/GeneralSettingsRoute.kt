package app.focustasks.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Start of week and day, visible lists and features. */
@Composable
fun GeneralSettingsRoute(navigator: Navigator) {
    // TODO(feature/settings): build this screen.
    StubScreen(stringResource(R.string.general_settings_title), onBack = navigator::back)
}
