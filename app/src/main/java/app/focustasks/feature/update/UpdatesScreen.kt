package app.focustasks.feature.update

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.focustasks.R
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.SwitchRow

object UpdateTags {
    const val CHECK = "update_check"
    const val AUTO = "update_auto"
    const val STATUS = "update_status"
    const val ERROR = "update_error"
    const val DOWNLOAD = "update_download"
    const val CANCEL = "update_cancel"
    const val PROGRESS = "update_progress"
    const val INSTALL = "update_install"
    const val LATER = "update_later"
    const val SKIP = "update_skip"
    const val CHANGELOG = "update_changelog"
    const val PROMPT = "update_prompt"
}

data class UpdateCallbacks(
    val check: () -> Unit = {},
    val download: () -> Unit = {},
    val cancel: () -> Unit = {},
    val install: () -> Unit = {},
    val later: () -> Unit = {},
    val skip: () -> Unit = {},
    val setAutoCheck: (Boolean) -> Unit = {},
)

@Composable
fun UpdatesScreen(state: UpdateState, autoCheck: Boolean, callbacks: UpdateCallbacks, onBack: () -> Unit) {
    AppScaffold(title = stringResource(R.string.updates_title), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                StatusCard(state, callbacks)
                state.release?.let { ReleaseCard(state, callbacks) }
                RowGroup(
                    listOf { position ->
                        SwitchRow(
                            position = position,
                            title = stringResource(R.string.updates_auto),
                            summary = stringResource(R.string.updates_auto_summary),
                            checked = autoCheck,
                            onCheckedChange = callbacks.setAutoCheck,
                            modifier = Modifier.testTag(UpdateTags.AUTO),
                        )
                    },
                )
                Text(
                    stringResource(R.string.updates_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }
        }
    }
}

@Composable
private fun StatusCard(state: UpdateState, callbacks: UpdateCallbacks) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.updates_installed, state.installedVersion),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            val status = when {
                state.checking -> stringResource(R.string.updates_checking)
                state.release != null -> stringResource(R.string.updates_available, state.release.version)
                state.error != null -> null
                state.lastCheckedAt != null -> stringResource(R.string.updates_up_to_date)
                else -> stringResource(R.string.updates_not_checked)
            }
            if (status != null) {
                Text(
                    status,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.testTag(UpdateTags.STATUS).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            state.lastCheckedAt?.let {
                Text(
                    stringResource(R.string.updates_last_checked, clockTime(it)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            // Errors about a downloaded file belong to the release card.
            if (state.release == null) ErrorText(state.error)
            Button(
                onClick = callbacks.check,
                enabled = !state.checking,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.testTag(UpdateTags.CHECK),
            ) { Text(stringResource(R.string.updates_check)) }
        }
    }
}

@Composable
private fun ReleaseCard(state: UpdateState, callbacks: UpdateCallbacks) {
    val release = state.release ?: return
    val context = LocalContext.current
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.updates_whats_new, release.version),
                style = MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            MarkdownText(release.notes, Modifier.testTag(UpdateTags.CHANGELOG))
            ErrorText(state.error)
            when {
                state.debugBuild -> Text(stringResource(R.string.updates_debug), style = MaterialTheme.typography.bodyMedium)

                state.stage == UpdateStage.DOWNLOADING -> {
                    val fraction = if (state.total > 0) state.downloaded.toFloat() / state.total else 0f
                    LinearWavyProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().testTag(UpdateTags.PROGRESS),
                    )
                    Text(
                        stringResource(
                            R.string.updates_downloading,
                            Formatter.formatShortFileSize(context, state.downloaded),
                            Formatter.formatShortFileSize(context, state.total),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(
                        onClick = callbacks.cancel,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.testTag(UpdateTags.CANCEL),
                    ) { Text(stringResource(R.string.action_cancel)) }
                }

                state.stage == UpdateStage.VERIFYING -> {
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.updates_verifying), style = MaterialTheme.typography.bodySmall)
                }

                else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.stage == UpdateStage.IDLE) {
                        Button(
                            onClick = callbacks.download,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.testTag(UpdateTags.DOWNLOAD),
                        ) {
                            Text(stringResource(if (state.error == null) R.string.updates_download else R.string.action_retry))
                        }
                    } else {
                        Button(
                            onClick = callbacks.install,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.testTag(UpdateTags.INSTALL),
                        ) { Text(stringResource(R.string.updates_install)) }
                    }
                    TextButton(onClick = callbacks.later, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag(UpdateTags.LATER)) {
                        Text(stringResource(R.string.updates_later))
                    }
                    TextButton(onClick = callbacks.skip, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag(UpdateTags.SKIP)) {
                        Text(stringResource(R.string.updates_skip))
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorText(error: UpdateError?) {
    if (error == null) return
    Text(
        errorMessage(error),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag(UpdateTags.ERROR).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun clockTime(millis: Long): String =
    DateUtils.formatDateTime(LocalContext.current, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)

@Composable
fun errorMessage(error: UpdateError): String = when (error) {
    UpdateError.Offline -> stringResource(R.string.updates_error_offline)
    UpdateError.Timeout -> stringResource(R.string.updates_error_timeout)
    is UpdateError.RateLimited -> stringResource(R.string.updates_error_rate_limit, clockTime(error.until))
    UpdateError.NotFound -> stringResource(R.string.updates_error_not_found)
    is UpdateError.Server -> stringResource(R.string.updates_error_server, error.code)
    UpdateError.BadResponse -> stringResource(R.string.updates_error_response)
    UpdateError.NoApk -> stringResource(R.string.updates_error_no_apk)
    UpdateError.Blocked -> stringResource(R.string.updates_error_blocked)
    UpdateError.NoSpace -> stringResource(R.string.updates_error_space)
    UpdateError.Checksum -> stringResource(R.string.updates_error_checksum)
    UpdateError.Unreadable -> stringResource(R.string.updates_error_unreadable)
    UpdateError.WrongPackage -> stringResource(R.string.updates_error_package)
    UpdateError.NotNewer -> stringResource(R.string.updates_error_not_newer)
    UpdateError.WrongSignature -> stringResource(R.string.updates_error_signature)
    UpdateError.NoInstaller -> stringResource(R.string.updates_error_installer)
}
