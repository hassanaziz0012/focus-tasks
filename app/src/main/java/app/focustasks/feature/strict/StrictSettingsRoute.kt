package app.focustasks.feature.strict

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Strict mode switches with permission explanations. */
@Composable
fun StrictSettingsRoute(navigator: Navigator) {
    // TODO(feature/strict): build this screen.
    StubScreen(stringResource(R.string.strict_settings_title), onBack = navigator::back)
}
