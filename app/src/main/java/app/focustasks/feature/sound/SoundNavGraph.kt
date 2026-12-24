package app.focustasks.feature.sound

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.focustasks.core.nav.AmbientSoundDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.SoundSettingsDest

fun NavGraphBuilder.soundNavGraph(navigator: Navigator) {
    composable<SoundSettingsDest> { SoundSettingsRoute(navigator) }
    composable<AmbientSoundDest> { AmbientSoundRoute(navigator) }
}
