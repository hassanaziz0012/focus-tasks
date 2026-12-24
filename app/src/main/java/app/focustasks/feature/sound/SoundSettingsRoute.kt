package app.focustasks.feature.sound

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Alarm sounds, volume and vibration. */
@Composable
fun SoundSettingsRoute(navigator: Navigator) {
    // TODO(feature/sound): build this screen.
    StubScreen(stringResource(R.string.sound_settings_title), onBack = navigator::back)
}
