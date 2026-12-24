package app.focustasks.feature.rewards

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.focustasks.core.nav.AchievementsDest
import app.focustasks.core.nav.ForestDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.RewardLogDest
import app.focustasks.core.nav.SpeciesDest

fun NavGraphBuilder.rewardsNavGraph(navigator: Navigator) {
    composable<ForestDest> { ForestRoute(navigator) }
    composable<SpeciesDest> { SpeciesRoute(navigator) }
    composable<RewardLogDest> { RewardLogRoute(navigator) }
    composable<AchievementsDest> { AchievementsRoute(navigator) }
}
