package app.focustasks.feature.rewards

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.ForestDest

/** Turns focus events, tasks and streaks into points and plants. */
class RewardsModule(@Suppress("unused") private val container: AppContainer) : FeatureModule {
    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.forest_title, R.string.forest_summary, R.drawable.ic_forest, ForestDest, MoreGroup.EXTRAS, order = 20),
    )
}
