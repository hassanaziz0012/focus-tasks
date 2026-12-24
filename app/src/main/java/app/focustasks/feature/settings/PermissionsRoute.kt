package app.focustasks.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** State and explanation of every `AppPermission`. */
@Composable
fun PermissionsRoute(navigator: Navigator) {
    // TODO(feature/settings): build this screen.
    StubScreen(stringResource(R.string.permissions_title), onBack = navigator::back)
}
