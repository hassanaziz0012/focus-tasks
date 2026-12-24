package app.focustasks.feature.timer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.focustasks.core.AppPermission
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.feature.settings.rememberMissingPermissions
import app.focustasks.feature.settings.rememberPermissionRequester
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Asks once to show notifications, the first time a session runs, wherever it was started. The timer does not wait for the
 * answer.
 */
@Composable
fun AskForTimerNotifications(sessionActive: Boolean) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val permissions = rememberPermissionRequester()
    LaunchedEffect(sessionActive) {
        if (!sessionActive || AppPermission.NOTIFICATIONS.isGranted(context)) return@LaunchedEffect
        val prompts = container.timerModule.prompts
        if (prompts.get().notificationsAsked) return@LaunchedEffect
        // Not on a screen that is just being left for the full-screen clock.
        lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        permissions.request(listOf(AppPermission.NOTIFICATIONS)) {
            // The running session's notification was dropped until now.
            if (container.focusController.state.value.isActive) container.timerModule.notifications.showOngoing()
        }
        container.appScope.launch { prompts.update { it.copy(notificationsAsked = true) } }
    }
}

/** What to do about alarms that may come late, or null when they are exact. */
@Composable
fun rememberAlarmFix(): (() -> Unit)? {
    val permissions = rememberPermissionRequester()
    val missing = rememberMissingPermissions(ExactAlarms)
    return if (missing.isEmpty()) null else ({ permissions.request(missing) })
}

private val ExactAlarms = listOf(AppPermission.EXACT_ALARMS)
