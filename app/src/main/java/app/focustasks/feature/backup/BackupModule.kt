package app.focustasks.feature.backup

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.BackupDest

/** Export and import of everything to one file. */
class BackupModule(container: AppContainer) : FeatureModule {
    val manager: BackupManager = BackupManager(container)

    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.backup_title, R.string.backup_summary, R.drawable.ic_backup, BackupDest, MoreGroup.DATA, order = 10),
    )
}
