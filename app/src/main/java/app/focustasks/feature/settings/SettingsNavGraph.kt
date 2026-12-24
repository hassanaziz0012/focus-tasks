package app.focustasks.feature.settings

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.focustasks.core.nav.AboutDest
import app.focustasks.core.nav.AppearanceDest
import app.focustasks.core.nav.GeneralSettingsDest
import app.focustasks.core.nav.LicensesDest
import app.focustasks.core.nav.MoreDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.NotificationSettingsDest
import app.focustasks.core.nav.PermissionsDest

fun NavGraphBuilder.settingsNavGraph(navigator: Navigator) {
    composable<MoreDest> { MoreRoute(navigator) }
    composable<GeneralSettingsDest> { GeneralSettingsRoute(navigator) }
    composable<AppearanceDest> { AppearanceRoute(navigator) }
    composable<NotificationSettingsDest> { NotificationSettingsRoute(navigator) }
    composable<PermissionsDest> { PermissionsRoute(navigator) }
    composable<AboutDest> { AboutRoute(navigator) }
    composable<LicensesDest> { LicensesRoute(navigator) }
}
