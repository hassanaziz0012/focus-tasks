@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.focustasks.feature.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.R
import app.focustasks.core.nav.Navigator
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.appViewModel
import app.focustasks.core.ui.components.AppScaffold
import app.focustasks.core.ui.components.ConfirmDialog
import app.focustasks.core.ui.components.ContentMaxWidth
import app.focustasks.core.ui.components.LinkRow
import app.focustasks.core.ui.components.RowGroup
import app.focustasks.core.ui.components.SectionHeader
import app.focustasks.feature.strict.openOutside
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object BackupTags {
    const val EXPORT = "backup_export"
    const val IMPORT = "backup_import"
    const val CSV_RECORDS = "backup_csv_records"
    const val CSV_TASKS = "backup_csv_tasks"
    const val MESSAGE = "backup_message"
    const val BUSY = "backup_busy"
}

/** Export, import and CSV. */
@Composable
fun BackupRoute(navigator: Navigator) {
    val viewModel = appViewModel { BackupViewModel(it) }
    val state by viewModel.state.collectAsStateWithLifecycle()

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri?.let(viewModel::export)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::open) }
    val records = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { viewModel.exportCsv(it, CsvKind.FOCUS_RECORDS) }
    }
    val tasks = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { viewModel.exportCsv(it, CsvKind.TASKS) }
    }
    val guard = LocalAppContainer.current.strictModule.guard
    fun pick(launch: () -> Unit) {
        if (!guard.openOutside(launch)) viewModel.noFileApp()
    }

    BackupScreen(
        state = state,
        onBack = navigator::back,
        onExport = { pick { create.launch(viewModel.fileName()) } },
        onImport = { pick { open.launch(arrayOf("*/*")) } },
        onExportRecords = { pick { records.launch(viewModel.fileName(CsvKind.FOCUS_RECORDS)) } },
        onExportTasks = { pick { tasks.launch(viewModel.fileName(CsvKind.TASKS)) } },
        onConfirmRestore = viewModel::confirmRestore,
        onCancelRestore = viewModel::cancelRestore,
    )
}

@Composable
fun BackupScreen(
    state: BackupUiState,
    onBack: () -> Unit = {},
    onExport: () -> Unit = {},
    onImport: () -> Unit = {},
    onExportRecords: () -> Unit = {},
    onExportTasks: () -> Unit = {},
    onConfirmRestore: () -> Unit = {},
    onCancelRestore: () -> Unit = {},
) {
    AppScaffold(title = stringResource(R.string.backup_title), onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = ContentMaxWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Intro()
                if (state.busy) Busy()
                state.message?.let { Message(it) }
                SectionHeader(stringResource(R.string.backup_section_backup))
                RowGroup(
                    listOf(
                        { position ->
                            LinkRow(
                                position,
                                stringResource(R.string.backup_export),
                                onExport,
                                Modifier.testTag(BackupTags.EXPORT),
                                summary = stringResource(R.string.backup_export_summary),
                                icon = R.drawable.ic_upload,
                                enabled = !state.busy,
                            )
                        },
                        { position ->
                            LinkRow(
                                position,
                                stringResource(R.string.backup_import),
                                onImport,
                                Modifier.testTag(BackupTags.IMPORT),
                                summary = stringResource(R.string.backup_import_summary),
                                icon = R.drawable.ic_restore,
                                enabled = !state.busy,
                            )
                        },
                    ),
                )
                SectionHeader(stringResource(R.string.backup_section_csv))
                RowGroup(
                    listOf(
                        { position ->
                            LinkRow(
                                position,
                                stringResource(R.string.backup_csv_records),
                                onExportRecords,
                                Modifier.testTag(BackupTags.CSV_RECORDS),
                                icon = R.drawable.ic_table_view,
                                enabled = !state.busy,
                            )
                        },
                        { position ->
                            LinkRow(
                                position,
                                stringResource(R.string.backup_csv_tasks),
                                onExportTasks,
                                Modifier.testTag(BackupTags.CSV_TASKS),
                                icon = R.drawable.ic_checklist,
                                enabled = !state.busy,
                            )
                        },
                    ),
                )
            }
        }
    }
    state.confirm?.let { RestoreDialog(it, onConfirmRestore, onCancelRestore) }
}

@Composable
private fun Intro() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(64.dp).background(MaterialTheme.colorScheme.tertiaryContainer, MaterialShapes.Cookie9Sided.toShape()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_backup),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(stringResource(R.string.backup_intro), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Busy() {
    val description = stringResource(R.string.backup_busy)
    Box(
        Modifier.fillMaxWidth().testTag(BackupTags.BUSY).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { LoadingIndicator() }
}

@Composable
private fun Message(message: BackupMessage) {
    val error = message.isError
    Surface(
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(BackupTags.MESSAGE)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(if (error) R.drawable.ic_error else R.drawable.ic_check_circle), contentDescription = null)
            Text(stringResource(message.text), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        }
    }
}

private val BackupMessage.text: Int
    get() = when (this) {
        BackupMessage.EXPORTED -> R.string.backup_done_export
        BackupMessage.CSV_EXPORTED -> R.string.backup_done_csv
        BackupMessage.RESTORED -> R.string.backup_done_restore
        BackupMessage.NOT_A_BACKUP -> R.string.backup_error_not_a_backup
        BackupMessage.NEWER_VERSION -> R.string.backup_error_newer
        BackupMessage.DAMAGED -> R.string.backup_error_damaged
        BackupMessage.TOO_LARGE -> R.string.backup_error_too_large
        BackupMessage.INVALID_DATA -> R.string.backup_error_invalid
        BackupMessage.READ_FAILED -> R.string.backup_error_read
        BackupMessage.WRITE_FAILED -> R.string.backup_error_write
        BackupMessage.RESTORE_FAILED -> R.string.backup_error_restore
        BackupMessage.NO_FILE_APP -> R.string.backup_error_no_app
    }

@Composable
private fun RestoreDialog(confirm: ConfirmRestore, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val summary = confirm.summary
    val locale = LocalConfiguration.current.locales[0]
    val date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(locale)
        .format(Instant.ofEpochMilli(summary.createdAt).atZone(ZoneId.systemDefault()))
    val contents = listOf(
        pluralStringResource(R.plurals.backup_tasks, summary.tasks, summary.tasks),
        pluralStringResource(R.plurals.backup_projects, summary.projects, summary.projects),
        pluralStringResource(R.plurals.backup_records, summary.records, summary.records),
        pluralStringResource(R.plurals.backup_habits, summary.habits, summary.habits),
    ).joinToString("\n")
    val text = listOfNotNull(
        stringResource(R.string.backup_confirm_from, date, summary.appVersion),
        contents,
        stringResource(R.string.backup_confirm_warning),
        stringResource(R.string.backup_confirm_timer).takeIf { confirm.stopsTimer },
    ).joinToString("\n\n")
    ConfirmDialog(
        title = stringResource(R.string.backup_confirm_title),
        text = text,
        confirmLabel = stringResource(R.string.backup_confirm_action),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
    )
}
