package app.focustasks.feature.timer

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Lengths, auto-start, clock style and the rest of `TimerSettings`. */
@Composable
fun TimerSettingsRoute(navigator: Navigator) {
    // TODO(feature/timer): build this screen.
    StubScreen(stringResource(R.string.timer_settings_title), onBack = navigator::back)
}
