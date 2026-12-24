package app.focustasks.feature.backup

import android.net.Uri
import app.focustasks.BuildConfig
import app.focustasks.core.AppContainer
import app.focustasks.core.SystemEvent
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.DatabaseDump
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.TimerStatus
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What a backup contains, to show before it replaces anything. */
data class BackupSummary(
    val createdAt: Long,
    val appVersion: String,
    val tasks: Int,
    val projects: Int,
    val records: Int,
    val habits: Int,
)

enum class CsvKind { FOCUS_RECORDS, TASKS }

/** Reads and writes backup files chosen by the user. File functions throw [IOException] or [BackupException]. */
class BackupManager(private val container: AppContainer) {
    private val mutex = Mutex()
    private val io get() = container.dispatchers.io
    private val resolver get() = container.context.contentResolver

    fun fileName(kind: CsvKind? = null): String {
        val day = container.time.today()
        return when (kind) {
            null -> "focus-tasks-backup-$day.ftbackup"
            CsvKind.FOCUS_RECORDS -> "focus-records-$day.csv"
            CsvKind.TASKS -> "tasks-$day.csv"
        }
    }

    suspend fun export(uri: Uri) = withContext(io) {
        val data = BackupData(container.database.dumpDao().dump(), container.settings.settings.value)
        val bytes = BackupFormat.encode(data, BuildConfig.VERSION_NAME, container.time.nowMillis())
        // Never write a file that could not be restored.
        BackupFormat.decode(bytes)
        write(uri, bytes)
    }

    suspend fun exportCsv(uri: Uri, kind: CsvKind) = withContext(io) {
        val dump = container.database.dumpDao().dump()
        val text = when (kind) {
            CsvKind.FOCUS_RECORDS -> CsvExport.focusRecords(dump, container.time.zone())
            CsvKind.TASKS -> CsvExport.tasks(dump, container.time.zone())
        }
        write(uri, text.encodeToByteArray())
    }

    /** Reads and fully checks a file. Changes nothing. */
    suspend fun read(uri: Uri): Backup = withContext(io) {
        val stream = resolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
        val backup = BackupFormat.decode(stream.use { it.readLimited(BackupFormat.MAX_BYTES) })
        tryOut(backup.data.database)
        backup
    }

    fun summary(backup: Backup) = BackupSummary(
        createdAt = backup.header.createdAt,
        appVersion = backup.header.appVersion,
        tasks = backup.data.database.tasks.count { it.deletedAt == null },
        projects = backup.data.database.projects.size,
        records = backup.data.database.focusSessions.size,
        habits = backup.data.database.habits.size,
    )

    /** True when restoring would stop a session. */
    val timerIsBusy: Boolean get() = container.focusController.state.value.status != TimerStatus.IDLE

    /**
     * Replaces all data and settings with [backup]. The database changes in one transaction; if the settings cannot
     * be written afterwards the old data is put back.
     */
    suspend fun restore(backup: Backup) = mutex.withLock {
        withContext(NonCancellable + io) {
            // Its task may not exist, or be another one, after the restore.
            val timer = container.focusController
            if (timer.state.value.status != TimerStatus.IDLE) timer.stop()
            if (timer.state.value.link != FocusLink.None) timer.linkTask(FocusLink.None)

            container.onSystemEvent(SystemEvent.BEFORE_RESTORE)
            try {
                val dao = container.database.dumpDao()
                val before = dao.dump()
                dao.replaceAll(backup.data.database)
                try {
                    container.settings.update { backup.data.settings }
                } catch (e: Exception) {
                    dao.replaceAll(before)
                    throw e
                }
            } finally {
                container.onSystemEvent(SystemEvent.DATA_RESTORED)
            }
        }
    }

    /** Inserts into a throwaway database, so that broken links or duplicate ids are found before anything changes. */
    private suspend fun tryOut(dump: DatabaseDump) {
        val scratch = AppDatabase.createInMemory(container.context)
        try {
            scratch.dumpDao().replaceAll(dump)
        } catch (e: Exception) {
            throw BackupException(BackupProblem.INVALID_DATA, e)
        } finally {
            scratch.close()
        }
    }

    private fun write(uri: Uri, bytes: ByteArray) {
        // "wt" truncates, so an older, longer file leaves no tail behind.
        val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot write $uri")
        stream.use { it.write(bytes) }
    }

    /** Stops reading as soon as the file is known to be too large. */
    private fun InputStream.readLimited(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = read(buffer)
            if (read < 0) return out.toByteArray()
            out.write(buffer, 0, read)
            if (out.size() > limit) throw BackupException(BackupProblem.TOO_LARGE)
        }
    }
}
