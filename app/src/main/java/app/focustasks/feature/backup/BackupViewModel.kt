package app.focustasks.feature.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import app.focustasks.core.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BackupMessage {
    EXPORTED,
    CSV_EXPORTED,
    RESTORED,
    NOT_A_BACKUP,
    NEWER_VERSION,
    DAMAGED,
    TOO_LARGE,
    INVALID_DATA,
    READ_FAILED,
    WRITE_FAILED,
    RESTORE_FAILED,
    NO_FILE_APP,
    ;

    val isError: Boolean get() = ordinal > RESTORED.ordinal
}

data class ConfirmRestore(val summary: BackupSummary, val stopsTimer: Boolean)

data class BackupUiState(
    val busy: Boolean = false,
    val confirm: ConfirmRestore? = null,
    val message: BackupMessage? = null,
)

class BackupViewModel(private val container: AppContainer) : ViewModel() {
    private val manager = container.backupModule.manager
    private val mutableState = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = mutableState.asStateFlow()
    private var pending: Backup? = null

    fun fileName(kind: CsvKind? = null) = manager.fileName(kind)

    fun export(uri: Uri) = work(BackupMessage.WRITE_FAILED) {
        manager.export(uri)
        BackupUiState(message = BackupMessage.EXPORTED)
    }

    fun exportCsv(uri: Uri, kind: CsvKind) = work(BackupMessage.WRITE_FAILED) {
        manager.exportCsv(uri, kind)
        BackupUiState(message = BackupMessage.CSV_EXPORTED)
    }

    fun open(uri: Uri) = work(BackupMessage.READ_FAILED) {
        val backup = manager.read(uri)
        pending = backup
        BackupUiState(confirm = ConfirmRestore(manager.summary(backup), manager.timerIsBusy))
    }

    fun confirmRestore() {
        val backup = pending ?: return
        pending = null
        work(BackupMessage.RESTORE_FAILED) {
            manager.restore(backup)
            BackupUiState(message = BackupMessage.RESTORED)
        }
    }

    fun cancelRestore() {
        pending = null
        mutableState.value = BackupUiState()
    }

    fun noFileApp() = mutableState.update { it.copy(message = BackupMessage.NO_FILE_APP) }

    /** Runs in the app scope: leaving the screen must not leave half a file behind. */
    private fun work(failure: BackupMessage, block: suspend () -> BackupUiState) {
        if (state.value.busy) return
        mutableState.value = BackupUiState(busy = true)
        container.appScope.launch {
            mutableState.value = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                BackupUiState(message = BackupMessage.valueOf(e.problem.name))
            } catch (e: Exception) {
                BackupUiState(message = failure)
            }
        }
    }
}
