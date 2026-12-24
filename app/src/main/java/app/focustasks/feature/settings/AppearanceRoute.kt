package app.focustasks.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Theme mode, colour scheme, dynamic colour. */
@Composable
fun AppearanceRoute(navigator: Navigator) {
    // TODO(feature/settings): build this screen.
    StubScreen(stringResource(R.string.appearance_title), onBack = navigator::back)
}
