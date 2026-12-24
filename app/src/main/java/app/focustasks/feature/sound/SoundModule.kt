package app.focustasks.feature.sound

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.SoundSettingsDest
import app.focustasks.domain.timer.FocusObserver

/** Alarms and white noise. Follows the timer as a `FocusObserver`. */
class SoundModule(private val container: AppContainer) : FeatureModule {
    private val controller: SoundController by lazy {
        val context = container.context.applicationContext
        SoundController(
            scope = container.appScope,
            settings = container.settings,
            time = container.time,
            millisPerMinute = container.overrides.millisPerMinute,
            outputs = androidSoundOutputs(context),
            spokenRemaining = { context.resources.getQuantityString(R.plurals.minutes_left, it, it) },
        )
    }

    val player: SoundPlayer get() = controller

    override val focusObservers: List<FocusObserver> get() = listOf(controller)

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.sound_settings_title, R.string.sound_settings_summary, R.drawable.ic_volume_up, SoundSettingsDest, MoreGroup.PREFERENCES, order = 20),
    )

    override suspend fun onAppStart() = controller.sync(container.focusController.state.value)
}
