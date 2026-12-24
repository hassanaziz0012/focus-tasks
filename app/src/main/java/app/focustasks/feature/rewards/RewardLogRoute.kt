package app.focustasks.feature.rewards

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** What earned each award. */
@Composable
fun RewardLogRoute(navigator: Navigator) {
    // TODO(feature/rewards): build this screen.
    StubScreen(stringResource(R.string.reward_log_title), onBack = navigator::back)
}
