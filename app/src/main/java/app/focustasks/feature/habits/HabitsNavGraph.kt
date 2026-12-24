package app.focustasks.feature.habits

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import app.focustasks.core.nav.HabitDetailDest
import app.focustasks.core.nav.HabitEditorDest
import app.focustasks.core.nav.HabitsDest
import app.focustasks.core.nav.Navigator

fun NavGraphBuilder.habitsNavGraph(navigator: Navigator) {
    composable<HabitsDest> { HabitsRoute(navigator) }
    composable<HabitDetailDest> { HabitDetailRoute(it.toRoute<HabitDetailDest>().habitId, navigator) }
    composable<HabitEditorDest> { HabitEditorRoute(it.toRoute<HabitEditorDest>().habitId, navigator) }
}
