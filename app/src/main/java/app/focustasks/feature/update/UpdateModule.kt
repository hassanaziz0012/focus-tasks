package app.focustasks.feature.update

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.UpdatesDest

/** Finds, verifies and installs new releases from GitHub. */
class UpdateModule(@Suppress("unused") private val container: AppContainer) : FeatureModule {
    // TODO(feature/update): replace with the real updater.
    val updater: Updater = NoUpdater

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.updates_title, R.string.updates_summary, R.drawable.ic_system_update, UpdatesDest, MoreGroup.DATA, order = 20),
    )
}
