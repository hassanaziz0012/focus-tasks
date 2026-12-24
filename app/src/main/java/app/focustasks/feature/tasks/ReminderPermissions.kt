package app.focustasks.feature.tasks

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.ui.components.PermissionExplainerSheet

/** What reminders still lack. Without the first they are silent, without the second they can be late. */
fun missingReminderAccess(context: Context): List<AppPermission> =
    listOf(AppPermission.NOTIFICATIONS, AppPermission.EXACT_ALARMS).filterNot { it.isGranted(context) }

/** [missingReminderAccess], checked again whenever the user comes back from settings. */
@Composable
fun rememberMissingReminderAccess(): List<AppPermission> {
    val context = LocalContext.current
    var missing by remember { mutableStateOf(missingReminderAccess(context)) }
    LifecycleResumeEffect(Unit) {
        missing = missingReminderAccess(context)
        onPauseOrDispose { }
    }
    return missing
}

/** Explains and then asks for one permission after the other. Leaves the composition by calling [onDone]. */
@Composable
fun ReminderPermissionFlow(onDone: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var queue by remember { mutableStateOf(missingReminderAccess(context)) }
    val permission = queue.firstOrNull()
    if (permission == null) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    fun next() {
        queue = queue.drop(1)
    }
    var askedBefore by remember { mutableStateOf(false) }
    val prompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // No dialog appears after "don't ask again": then only the settings page can help.
        if (!granted && !askedBefore && activity?.canExplain(permission) == false) openSettings(context, permission)
        next()
    }
    val exact = permission == AppPermission.EXACT_ALARMS
    PermissionExplainerSheet(
        icon = if (exact) R.drawable.ic_alarm else R.drawable.ic_notifications,
        title = stringResource(if (exact) R.string.tasks_exact_alarm_title else R.string.tasks_notification_permission_title),
        why = stringResource(if (exact) R.string.tasks_exact_alarm_why else R.string.tasks_notification_permission_why),
        ifDenied = stringResource(if (exact) R.string.tasks_exact_alarm_denied else R.string.tasks_notification_permission_denied),
        onContinue = {
            val runtime = permission.runtimePermission
            if (runtime != null && activity != null) {
                askedBefore = activity.canExplain(permission)
                prompt.launch(runtime)
            } else {
                openSettings(context, permission)
                next()
            }
        },
        onDismiss = ::next,
    )
}

private fun Activity.canExplain(permission: AppPermission): Boolean =
    permission.runtimePermission?.let { ActivityCompat.shouldShowRequestPermissionRationale(this, it) } == true

private fun openSettings(context: Context, permission: AppPermission) {
    try {
        context.startActivity(permission.settingsIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // Nothing we can open on this device.
    }
}

const val REMINDER_WARNING_TAG = "reminder_warning"

/** Says that reminders will not arrive (on time) and offers to fix it. */
@Composable
fun ReminderWarning(missing: List<AppPermission>, onFix: () -> Unit, modifier: Modifier = Modifier) {
    if (missing.isEmpty()) return
    val silent = AppPermission.NOTIFICATIONS in missing
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth().testTag(REMINDER_WARNING_TAG),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(if (silent) R.drawable.ic_notifications_off else R.drawable.ic_alarm), contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (silent) R.string.tasks_reminders_silent else R.string.tasks_reminders_late), style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(
                onFix,
                ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
            ) { Text(stringResource(R.string.tasks_fix)) }
        }
    }
}
