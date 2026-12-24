package app.focustasks.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Daily reminders and links to the notification channels. */
@Composable
fun NotificationSettingsRoute(navigator: Navigator) {
    // TODO(feature/settings): build this screen.
    StubScreen(stringResource(R.string.notification_settings_title), onBack = navigator::back)
}
