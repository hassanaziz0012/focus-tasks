package app.focustasks.feature.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.core.nav.Navigator
import app.focustasks.core.notifications.Channels
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.AppTimePickerDialog
import app.focustasks.core.ui.components.BoxRow
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.NumberStepper
import app.focustasks.core.ui.components.PermissionExplainerSheet
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.RowPosition
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.core.ui.components.SwitchRow
import app.focustasks.core.ui.timeText
import app.focustasks.data.settings.NotificationSettings
import kotlinx.coroutines.launch

/** What Android currently allows. */
data class NotificationAccess(
    val notifications: Boolean = true,
    val exactAlarms: Boolean = true,
    /** Channels the user switched off in Android. */
    val blockedChannels: Set<String> = emptySet(),
) {
    companion object {
        fun read(context: Context): NotificationAccess {
            val manager = NotificationManagerCompat.from(context)
            return NotificationAccess(
                notifications = AppPermission.NOTIFICATIONS.isGranted(context),
                exactAlarms = AppPermission.EXACT_ALARMS.isGranted(context),
                blockedChannels = manager.notificationChannelsCompat
                    .filter { it.importance == NotificationManagerCompat.IMPORTANCE_NONE }
                    .map { it.id }
                    .toSet(),
            )
        }
    }
}

private val channelNames = listOf(
    Channels.TIMER to R.string.channel_timer,
    Channels.TIMER_DONE to R.string.channel_timer_done,
    Channels.TASK_REMINDERS to R.string.channel_task_reminders,
    Channels.HABIT_REMINDERS to R.string.channel_habit_reminders,
    Channels.DAILY to R.string.channel_daily,
    Channels.STRICT to R.string.channel_strict,
    Channels.UPDATES to R.string.channel_updates,
)

/** Daily reminders and links to the notification channels. */
@Composable
fun NotificationSettingsRoute(navigator: Navigator) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var access by remember { mutableStateOf(NotificationAccess.read(context)) }
    LifecycleResumeEffect(Unit) {
        access = NotificationAccess.read(context)
        onPauseOrDispose {}
    }
    var explaining by rememberSaveable { mutableStateOf<AppPermission?>(null) }
    val prompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        access = NotificationAccess.read(context)
        // After two refusals Android no longer asks; only its settings page helps.
        if (!granted) context.open(AppPermission.NOTIFICATIONS.settingsIntent(context))
    }
    NotificationSettingsScreen(
        settings = settings.notifications,
        access = access,
        onChange = { transform ->
            container.appScope.launch { container.settings.update { it.copy(notifications = transform(it.notifications)) } }
        },
        onAllow = { explaining = it },
        onOpenChannel = { channel ->
            context.open(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, channel),
            )
        },
        onOpenAll = { context.open(AppPermission.NOTIFICATIONS.settingsIntent(context)) },
        onBack = navigator::back,
    )
    explaining?.let { permission ->
        val notifications = permission == AppPermission.NOTIFICATIONS
        PermissionExplainerSheet(
            icon = if (notifications) R.drawable.ic_notifications else R.drawable.ic_alarm,
            title = stringResource(if (notifications) R.string.notify_allow_title else R.string.notify_exact_title),
            why = stringResource(if (notifications) R.string.notify_allow_why else R.string.notify_exact_why),
            ifDenied = stringResource(if (notifications) R.string.notify_allow_denied else R.string.notify_exact_denied),
            onContinue = {
                explaining = null
                val runtime = permission.runtimePermission
                if (runtime != null) prompt.launch(runtime) else context.open(permission.settingsIntent(context))
            },
            onDismiss = { explaining = null },
        )
    }
}

/** Some devices lack a settings page; then nothing happens rather than a crash. */
private fun Context.open(intent: Intent) {
    runCatching { startActivity(intent) }
}

@Composable
fun NotificationSettingsScreen(
    settings: NotificationSettings,
    access: NotificationAccess,
    onChange: ((NotificationSettings) -> NotificationSettings) -> Unit,
    onAllow: (AppPermission) -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenAll: () -> Unit,
    onBack: () -> Unit,
) {
    // True while picking the plan time, false the review time, null when closed.
    var picking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val setPlan = { on: Boolean ->
        onChange { it.copy(dailyPlan = on) }
        if (on && !access.notifications) onAllow(AppPermission.NOTIFICATIONS)
    }
    val setReview = { on: Boolean ->
        onChange { it.copy(dailyReview = on) }
        if (on && !access.notifications) onAllow(AppPermission.NOTIFICATIONS)
    }
    AppScaffold(title = stringResource(R.string.notification_settings_title), onBack = onBack) { padding ->
        SettingsColumn(padding) {
            if (!access.notifications) {
                Warning(
                    icon = R.drawable.ic_notifications_off,
                    title = stringResource(R.string.notify_off_title),
                    text = stringResource(R.string.notify_allow_denied),
                    tag = SettingsTags.ALLOW_NOTIFICATIONS,
                    onAllow = { onAllow(AppPermission.NOTIFICATIONS) },
                )
            }
            if (!access.exactAlarms) {
                Warning(
                    icon = R.drawable.ic_alarm,
                    title = stringResource(R.string.notify_exact_off_title),
                    text = stringResource(R.string.notify_exact_denied),
                    tag = SettingsTags.ALLOW_EXACT_ALARMS,
                    onAllow = { onAllow(AppPermission.EXACT_ALARMS) },
                )
            }

            SectionHeader(stringResource(R.string.notify_daily))
            RowGroup(
                listOf(
                    { position ->
                        SwitchRow(
                            position = position,
                            title = stringResource(R.string.notify_plan),
                            summary = stringResource(R.string.notify_plan_summary),
                            icon = R.drawable.ic_wb_sunny,
                            checked = settings.dailyPlan,
                            onCheckedChange = setPlan,
                            modifier = Modifier.testTag(SettingsTags.DAILY_PLAN),
                        )
                    },
                    { position ->
                        LinkRow(
                            position = position,
                            title = stringResource(R.string.notify_plan_time),
                            value = timeText(settings.dailyPlanMinute),
                            enabled = settings.dailyPlan,
                            onClick = { picking = true },
                            modifier = Modifier.testTag(SettingsTags.DAILY_PLAN_TIME),
                        )
                    },
                    { position ->
                        SwitchRow(
                            position = position,
                            title = stringResource(R.string.notify_review),
                            summary = stringResource(R.string.notify_review_summary),
                            icon = R.drawable.ic_bedtime,
                            checked = settings.dailyReview,
                            onCheckedChange = setReview,
                            modifier = Modifier.testTag(SettingsTags.DAILY_REVIEW),
                        )
                    },
                    { position ->
                        LinkRow(
                            position = position,
                            title = stringResource(R.string.notify_review_time),
                            value = timeText(settings.dailyReviewMinute),
                            enabled = settings.dailyReview,
                            onClick = { picking = false },
                            modifier = Modifier.testTag(SettingsTags.DAILY_REVIEW_TIME),
                        )
                    },
                ),
            )

            SectionHeader(stringResource(R.string.notify_reminders))
            RowGroup(
                listOf { position ->
                    BoxRow(position) {
                        Text(stringResource(R.string.notify_snooze), Modifier.padding(bottom = 8.dp))
                        NumberStepper(
                            value = settings.snoozeMinutes,
                            onValueChange = { minutes -> onChange { it.copy(snoozeMinutes = minutes) } },
                            range = 5..120,
                            step = 5,
                            label = stringResource(R.string.notify_snooze),
                            valueText = stringResource(R.string.duration_minutes, settings.snoozeMinutes),
                        )
                    }
                },
            )

            SectionHeader(stringResource(R.string.notify_channels))
            val off = stringResource(R.string.notify_channel_off)
            val rows = channelNames.map<Pair<String, Int>, @Composable (RowPosition) -> Unit> { (id, name) ->
                { position ->
                    LinkRow(
                        position = position,
                        title = stringResource(name),
                        value = if (id in access.blockedChannels) off else null,
                        onClick = { onOpenChannel(id) },
                        modifier = Modifier.testTag(SettingsTags.channel(id)),
                    )
                }
            }
            val all: @Composable (RowPosition) -> Unit = { position ->
                LinkRow(
                    position = position,
                    title = stringResource(R.string.notify_all),
                    icon = R.drawable.ic_settings,
                    onClick = onOpenAll,
                    modifier = Modifier.testTag(SettingsTags.ALL_NOTIFICATION_SETTINGS),
                )
            }
            RowGroup(rows + all)
        }
    }
    picking?.let { plan ->
        AppTimePickerDialog(
            title = stringResource(if (plan) R.string.notify_plan_time else R.string.notify_review_time),
            initialMinuteOfDay = if (plan) settings.dailyPlanMinute else settings.dailyReviewMinute,
            onPick = { minute ->
                picking = null
                onChange { if (plan) it.copy(dailyPlanMinute = minute) else it.copy(dailyReviewMinute = minute) }
            },
            onDismiss = { picking = null },
        )
    }
}

/** Says what is missing, what that breaks, and offers the fix. */
@Composable
private fun Warning(@DrawableRes icon: Int, title: String, text: String, tag: String, onAllow: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        androidx.compose.foundation.layout.Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(icon), contentDescription = null)
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            }
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = onAllow,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.align(Alignment.End).testTag(tag),
            ) { Text(stringResource(R.string.notify_allow)) }
        }
    }
}
