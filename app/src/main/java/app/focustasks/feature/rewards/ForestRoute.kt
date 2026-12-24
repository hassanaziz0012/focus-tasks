package app.focustasks.feature.rewards

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Growing plant, points to collect and the grown forest. */
@Composable
fun ForestRoute(navigator: Navigator) {
    // TODO(feature/rewards): build this screen.
    StubScreen(stringResource(R.string.forest_title), onBack = navigator::back)
}
