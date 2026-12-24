package app.focustasks.feature.habits

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.components.StubScreen

/** Creates a habit when [habitId] is null. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun HabitEditorRoute(habitId: Long?, navigator: Navigator) {
    // TODO(feature/habits): build this screen.
    StubScreen(stringResource(R.string.habit_editor_title), onBack = navigator::back)
}
