package app.focustasks.feature.timer

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.focustasks.core.nav.FullScreenTimerDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.nav.TimerSettingsDest

fun NavGraphBuilder.timerNavGraph(navigator: Navigator) {
    composable<TimerDest> { TimerRoute(navigator) }
    composable<FullScreenTimerDest> { FullScreenTimerRoute(navigator) }
    composable<TimerSettingsDest> { TimerSettingsRoute(navigator) }
}
