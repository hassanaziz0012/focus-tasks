package app.focustasks.feature.settings

import app.focustasks.R
import app.focustasks.core.AppContainer
import app.focustasks.core.FeatureModule
import app.focustasks.core.MoreEntry
import app.focustasks.core.MoreGroup
import app.focustasks.core.nav.AboutDest
import app.focustasks.core.nav.AppearanceDest
import app.focustasks.core.nav.GeneralSettingsDest
import app.focustasks.core.nav.NotificationSettingsDest
import app.focustasks.core.nav.PermissionsDest

/** The More tab and the general settings screens. */
class SettingsModule(@Suppress("unused") private val container: AppContainer) : FeatureModule {
    override val moreEntries: List<MoreEntry> = listOf(
        MoreEntry(R.string.general_settings_title, R.string.general_settings_summary, R.drawable.ic_tune, GeneralSettingsDest, MoreGroup.PREFERENCES, order = 40),
        MoreEntry(R.string.appearance_title, R.string.appearance_summary, R.drawable.ic_palette, AppearanceDest, MoreGroup.PREFERENCES, order = 50),
        MoreEntry(R.string.notification_settings_title, R.string.notification_settings_summary, R.drawable.ic_notifications, NotificationSettingsDest, MoreGroup.PREFERENCES, order = 60),
        MoreEntry(R.string.permissions_title, R.string.permissions_summary, R.drawable.ic_lock_open, PermissionsDest, MoreGroup.PREFERENCES, order = 70),
        MoreEntry(R.string.about_title, R.string.about_summary, R.drawable.ic_info, AboutDest, MoreGroup.DATA, order = 90),
    )
}
