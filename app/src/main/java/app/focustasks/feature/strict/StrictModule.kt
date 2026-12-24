package app.focustasks.feature.strict

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.StrictSettingsDest

/** App blocking, flip mode and leave detection. Follows the timer as a `FocusObserver`. */
class StrictModule(@Suppress("unused") private val container: AppContainer) : FeatureModule {
    // TODO(feature/strict): replace with the real guard.
    val guard: StrictGuard = NoStrictGuard

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.strict_settings_title, R.string.strict_settings_summary, R.drawable.ic_shield, StrictSettingsDest, MoreGroup.PREFERENCES, order = 30),
    )
}
