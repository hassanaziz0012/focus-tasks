package app.focustasks.feature.timer

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.PermissionExplainerSheet
import kotlinx.coroutines.launch

class TimerPermissions(
    val exactAlarms: Boolean,
    /** Runs its block, the first time only after explaining and asking for notifications. */
    val beforeFirstStart: (() -> Unit) -> Unit,
    val askExactAlarms: () -> Unit,
)

@Composable
fun rememberTimerPermissions(): TimerPermissions {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    var exactAlarms by remember { mutableStateOf(AppPermission.EXACT_ALARMS.isGranted(context)) }
    LifecycleResumeEffect(Unit) {
        exactAlarms = AppPermission.EXACT_ALARMS.isGranted(context)
        onPauseOrDispose {}
    }

    var askingFor by remember { mutableStateOf<AppPermission?>(null) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }

    // The timer starts whatever the answer is.
    fun proceed() {
        askingFor = null
        pending?.invoke()
        pending = null
    }

    val prompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { proceed() }

    when (askingFor) {
        AppPermission.NOTIFICATIONS -> PermissionExplainerSheet(
            icon = R.drawable.ic_notifications,
            title = stringResource(R.string.timer_notifications_title),
            why = stringResource(R.string.timer_notifications_why),
            ifDenied = stringResource(R.string.timer_notifications_denied),
            onContinue = {
                askingFor = null
                val permission = AppPermission.NOTIFICATIONS.runtimePermission
                if (permission != null) {
                    prompt.launch(permission)
                } else {
                    context.open(AppPermission.NOTIFICATIONS.settingsIntent(context))
                    proceed()
                }
            },
            onDismiss = { proceed() },
        )

        AppPermission.EXACT_ALARMS -> PermissionExplainerSheet(
            icon = R.drawable.ic_alarm,
            title = stringResource(R.string.timer_alarms_title),
            why = stringResource(R.string.timer_alarms_why),
            ifDenied = stringResource(R.string.timer_alarms_denied),
            onContinue = {
                askingFor = null
                context.open(AppPermission.EXACT_ALARMS.settingsIntent(context))
            },
            onDismiss = { askingFor = null },
        )

        else -> Unit
    }

    return TimerPermissions(
        exactAlarms = exactAlarms,
        beforeFirstStart = { start ->
            if (AppPermission.NOTIFICATIONS.isGranted(context)) {
                start()
            } else {
                container.appScope.launch(container.dispatchers.main) {
                    val prompts = container.timerModule.prompts
                    if (prompts.get().notificationsAsked) {
                        start()
                    } else {
                        prompts.update { it.copy(notificationsAsked = true) }
                        pending = start
                        askingFor = AppPermission.NOTIFICATIONS
                    }
                }
            }
        },
        askExactAlarms = { askingFor = AppPermission.EXACT_ALARMS },
    )
}

/** Some devices lack a settings page. */
internal fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Log.w("FocusTimer", "No such settings page", e)
    }
}
