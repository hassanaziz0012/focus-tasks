package app.focustasks.feature.update

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.UpdatesDest

fun NavGraphBuilder.updateNavGraph(navigator: Navigator) {
    composable<UpdatesDest> { UpdatesRoute(navigator) }
}
