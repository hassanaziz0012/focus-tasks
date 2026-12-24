package app.focustasks.feature.timer

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Large clock without any app chrome. */
@Composable
fun FullScreenTimerRoute(navigator: Navigator) {
    // TODO(feature/timer): build this screen.
    StubScreen(stringResource(R.string.full_screen_timer_title), onBack = navigator::back)
}
