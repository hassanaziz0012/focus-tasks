package app.focustasks.feature.reports

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.core.nav.FocusRecordsDest
import app.focustasks.core.nav.GoalsDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.appViewModel
import app.focustasks.feature.strict.openOutside
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The reports tab. */
@Composable
fun ReportsRoute(navigator: Navigator) {
    val viewModel = appViewModel { ReportsViewModel(it) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val palette = SharePalette(
        background = colors.surface.toArgb(),
        card = colors.surfaceContainer.toArgb(),
        text = colors.onSurface.toArgb(),
        muted = colors.onSurfaceVariant.toArgb(),
        accent = colors.primary.toArgb(),
    )
    val content = shareContent(state)

    ReportsScreen(
        state,
        ReportsActions(
            period = viewModel::selectPeriod,
            move = viewModel::move,
            customFrom = viewModel::setCustomFrom,
            customTo = viewModel::setCustomTo,
            openDay = viewModel::openDay,
            filter = viewModel::filter,
            records = { navigator.navigate(FocusRecordsDest) },
            goals = { navigator.navigate(GoalsDest) },
            share = {
                if (content != null) {
                    scope.launch {
                        val uri = withContext(container.dispatchers.io) { writeShareImage(context, content, palette) }
                        container.strictModule.guard.openOutside { shareImage(context, uri) }
                    }
                }
            },
        ),
    )
}
