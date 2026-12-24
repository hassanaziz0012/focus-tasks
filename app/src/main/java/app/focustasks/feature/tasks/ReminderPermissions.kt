package app.focustasks.feature.tasks

import android.content.Context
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.AppPermission

val ReminderAccess = listOf(AppPermission.NOTIFICATIONS, AppPermission.EXACT_ALARMS)

/** What reminders still lack. Without the first they are silent, without the second they can be late. */
fun missingReminderAccess(context: Context): List<AppPermission> =
    ReminderAccess.filterNot { it.isGranted(context) }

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
