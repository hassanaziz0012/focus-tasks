package app.focustasks.feature.backup

import app.focustasks.data.db.DatabaseDump
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.TimerSettings
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupFormatTest {
    private val inbox = ProjectEntity(id = 1, name = "Tasks", color = 0, isInbox = true, createdAt = 0)
    private val data = BackupData(DatabaseDump(projects = listOf(inbox)), AppSettings())
    private val good = BackupFormat.encode(data, "1.0", 1234)

    private fun problem(bytes: ByteArray) = assertThrows(BackupException::class.java) { BackupFormat.decode(bytes) }.problem

    /** A file with a correct checksum around [payload]. */
    private fun file(payload: String, format: Int = 1, dbVersion: Int = 1): ByteArray {
        val bytes = payload.encodeToByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return """{"app":"focus-tasks-backup","format":$format,"dbVersion":$dbVersion,"appVersion":"1","createdAt":0,"length":${bytes.size},"sha256":"$sha"}
""".encodeToByteArray() + bytes
    }

    @Test
    fun readsWhatItWrote() {
        val backup = BackupFormat.decode(good)
        assertEquals(data, backup.data)
        assertEquals("1.0", backup.header.appVersion)
    }

    @Test
    fun otherFilesAreNotBackups() {
        listOf(ByteArray(0), "hello".toByteArray(), "{}\n{}".toByteArray(), "[1]\n".toByteArray(), ByteArray(100_000) { 7 })
            .forEach { assertEquals(BackupProblem.NOT_A_BACKUP, problem(it)) }
        assertEquals(BackupProblem.NOT_A_BACKUP, problem("""{"app":{"a":1}}""".plus("\n").toByteArray()))
    }

    @Test
    fun truncatedAndChangedFilesAreDamaged() {
        assertEquals(BackupProblem.DAMAGED, problem(good.copyOf(good.size - 1)))
        assertEquals(BackupProblem.DAMAGED, problem(good + 0))
        val flipped = good.copyOf().also { it[it.size - 5] = (it[it.size - 5] + 1).toByte() }
        assertEquals(BackupProblem.DAMAGED, problem(flipped))
    }

    @Test
    fun newerFormatsAreRefused() {
        assertEquals(BackupProblem.NEWER_VERSION, problem(file("{}", format = 2)))
        assertEquals(BackupProblem.NEWER_VERSION, problem(file("{}", dbVersion = 2)))
        assertEquals(BackupProblem.NEWER_VERSION, problem("""{"app":"focus-tasks-backup","format":9,"dbVersion":1}""".plus("\n").toByteArray()))
    }

    @Test
    fun nonsenseContentIsInvalid() {
        assertEquals(BackupProblem.INVALID_DATA, problem(file("nonsense")))
        assertEquals(BackupProblem.INVALID_DATA, problem(file("""{"database":{}}""")))
        assertEquals(BackupProblem.INVALID_DATA, problem(file("""{"database":{},"settings":{}}""")))
        assertEquals(BackupProblem.INVALID_DATA, problem(file("[".repeat(100_000))))
        val noInbox = BackupFormat.encode(BackupData(DatabaseDump(), AppSettings()), "1", 0)
        assertEquals(BackupProblem.INVALID_DATA, problem(noInbox))
        val broken = data.copy(settings = AppSettings(timer = TimerSettings(pomodoroMinutes = 0)))
        assertEquals(BackupProblem.INVALID_DATA, problem(BackupFormat.encode(broken, "1", 0)))
    }

    @Test
    fun hugeFilesAreRefused() {
        assertEquals(BackupProblem.TOO_LARGE, problem(ByteArray(BackupFormat.MAX_BYTES + 1)))
    }
}
