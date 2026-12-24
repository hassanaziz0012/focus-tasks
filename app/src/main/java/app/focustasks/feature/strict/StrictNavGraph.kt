package app.focustasks.feature.strict

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.StrictAppsDest
import app.focustasks.core.nav.StrictSettingsDest

fun NavGraphBuilder.strictNavGraph(navigator: Navigator) {
    composable<StrictSettingsDest> { StrictSettingsRoute(navigator) }
    composable<StrictAppsDest> { StrictAppsRoute(navigator) }
}
