package app.focustasks.feature.habits

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Streaks, heatmap and past days. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun HabitDetailRoute(habitId: Long, navigator: Navigator) {
    // TODO(feature/habits): build this screen.
    StubScreen(stringResource(R.string.habit_detail_title), onBack = navigator::back)
}
