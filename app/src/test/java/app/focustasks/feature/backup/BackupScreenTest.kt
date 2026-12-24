package app.focustasks.feature.backup

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import app.focustasks.testing.seedTestData
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupScreenTest : ScreenTest() {
    @Test
    fun screenshots() {
        screenshot("backup") { BackupScreen(BackupUiState()) }
        screenshot("backup_confirm", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark)) {
            BackupScreen(BackupUiState(confirm = ConfirmRestore(BackupSummary(1_768_384_800_000, "1.0.0", 42, 6, 318, 4), stopsTimer = true)))
        }
        screenshot("backup_error", listOf(ScreenVariant.PhoneDark, ScreenVariant.PhoneLargeText)) {
            BackupScreen(BackupUiState(message = BackupMessage.NEWER_VERSION))
        }
    }

    /** The whole path through the screen, with the file picker's answer played in. */
    @Test
    fun openingABadFileSaysSo() {
        val file = File.createTempFile("bad", ".txt").apply { writeText("not a backup") }
        val viewModel = BackupViewModel(container)
        show { BackupRoute(RecordingNavigator()) }
        viewModel.open(Uri.fromFile(file))
        compose.waitForIdle()
        assertEquals(BackupMessage.NOT_A_BACKUP, viewModel.state.value.message)
    }

    @Test
    fun restoreAsksFirstAndThenRestores() {
        val file = File.createTempFile("good", ".ftbackup")
        runBlocking {
            container.seedTestData()
            container.backupModule.manager.export(Uri.fromFile(file))
        }
        val viewModel = BackupViewModel(container)
        show {
            val state by viewModel.state.collectAsStateWithLifecycle()
            BackupScreen(state, onConfirmRestore = viewModel::confirmRestore, onCancelRestore = viewModel::cancelRestore)
        }
        runBlocking { container.database.dumpDao().replaceAll(container.database.dumpDao().dump().let { it.copy(tasks = emptyList(), subtasks = emptyList(), taskTags = emptyList(), focusSessions = emptyList()) }) }

        viewModel.open(Uri.fromFile(file))
        compose.waitUntil(5_000) { compose.waitForIdle(); viewModel.state.value.confirm != null }
        compose.onNodeWithText("Replace everything?").assertIsDisplayed()
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); viewModel.state.value.message == BackupMessage.RESTORED }

        assertEquals(4, runBlocking { container.database.dumpDao().dump().tasks.size })
        compose.onNodeWithTag(BackupTags.MESSAGE).assertIsDisplayed()
    }

    @Test
    fun exportRowOpensTheSystemFilePicker() {
        var activity: Activity? = null
        show {
            activity = androidx.activity.compose.LocalActivity.current
            BackupRoute(RecordingNavigator())
        }
        compose.onNodeWithTag(BackupTags.EXPORT).performClick()
        compose.waitForIdle()
        val started = org.robolectric.Shadows.shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, started.action)
        assertEquals("focus-tasks-backup-2026-01-14.ftbackup", started.getStringExtra(Intent.EXTRA_TITLE))
    }
}
