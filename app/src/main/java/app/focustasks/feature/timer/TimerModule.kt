package app.focustasks.feature.timer

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.TimerSettingsDest
import app.focustasks.domain.timer.FakeFocusController
import app.focustasks.domain.timer.FocusController

/** Owns the one [FocusController]. */
class TimerModule(private val container: AppContainer) : FeatureModule {
    // TODO(feature/timer): replace the fake with the real engine; keep the override for tests.
    val controller: FocusController by lazy {
        container.overrides.focusController ?: FakeFocusController(
            time = container.time,
            observers = { container.focusObservers },
            targetMillis = { container.settings.settings.value.timer.minutesOf(it) * container.overrides.millisPerMinute },
        )
    }

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.timer_settings_title, R.string.timer_settings_summary, R.drawable.ic_timer, TimerSettingsDest, MoreGroup.PREFERENCES, order = 10),
    )
}
