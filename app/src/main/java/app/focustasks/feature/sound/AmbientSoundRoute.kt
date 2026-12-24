package app.focustasks.feature.sound

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Picks the sound that plays during focus. */
@Composable
fun AmbientSoundRoute(navigator: Navigator) {
    // TODO(feature/sound): build this screen.
    StubScreen(stringResource(R.string.ambient_sound_title), onBack = navigator::back)
}
