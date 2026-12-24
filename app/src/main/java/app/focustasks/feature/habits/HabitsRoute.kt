package app.focustasks.feature.habits

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Today's habits. */
@Composable
fun HabitsRoute(navigator: Navigator) {
    // TODO(feature/habits): build this screen.
    StubScreen(stringResource(R.string.habits_title), onBack = navigator::back)
}
