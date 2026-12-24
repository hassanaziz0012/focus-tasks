package app.focustasks.feature.sound

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.SoundSettingsDest

/** Alarms and white noise. Follows the timer as a `FocusObserver`. */
class SoundModule(@Suppress("unused") private val container: AppContainer) : FeatureModule {
    // TODO(feature/sound): replace with the real player.
    val player: SoundPlayer = NoSoundPlayer

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.sound_settings_title, R.string.sound_settings_summary, R.drawable.ic_volume_up, SoundSettingsDest, MoreGroup.PREFERENCES, order = 20),
    )
}
