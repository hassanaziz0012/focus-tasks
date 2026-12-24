package app.focustasks.feature.backup

import app.focustasks.data.db.DatabaseDump
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.settings.AppSettings
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Why a file cannot be restored. */
enum class BackupProblem { NOT_A_BACKUP, NEWER_VERSION, DAMAGED, TOO_LARGE, INVALID_DATA }

class BackupException(val problem: BackupProblem, cause: Throwable? = null) : Exception(problem.name, cause)

/** Everything a backup holds. */
@Serializable
data class BackupData(
    val database: DatabaseDump,
    val settings: AppSettings,
)

/** The first line of a backup file. */
@Serializable
data class BackupHeader(
    val app: String = BackupFormat.APP,
    val format: Int = BackupFormat.VERSION,
    val dbVersion: Int = BackupFormat.DB_VERSION,
    val appVersion: String,
    val createdAt: Long,
    /** Size and SHA-256 of everything after the first line. */
    val length: Int,
    val sha256: String,
)

class Backup(val header: BackupHeader, val data: BackupData)

/**
 * A backup file is one line of JSON ([BackupHeader]) followed by the JSON of [BackupData].
 * Raise [VERSION] when the layout changes, and keep reading the old ones.
 */
object BackupFormat {
    const val APP = "focus-tasks-backup"
    const val VERSION = 1

    /** The database version the data is from. Must match `AppDatabase`; a test checks it. */
    const val DB_VERSION = 1

    /** Years of heavy use are a few megabytes. */
    const val MAX_BYTES = 48 * 1024 * 1024
    private const val MAX_HEADER = 4096

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(data: BackupData, appVersion: String, createdAt: Long): ByteArray {
        val payload = json.encodeToString(BackupData.serializer(), data).encodeToByteArray()
        val header = BackupHeader(appVersion = appVersion, createdAt = createdAt, length = payload.size, sha256 = sha256(payload))
        val line = (json.encodeToString(BackupHeader.serializer(), header) + "\n").encodeToByteArray()
        return line + payload
    }

    /** Checks the header, the size, the checksum and the content. Never returns a partly read backup. */
    fun decode(bytes: ByteArray): Backup {
        if (bytes.size > MAX_BYTES) throw BackupException(BackupProblem.TOO_LARGE)
        val newline = bytes.indexOfFirstNewline()
        if (newline < 0) throw BackupException(BackupProblem.NOT_A_BACKUP)
        val header = readHeader(bytes.decodeToString(0, newline))
        val from = newline + 1
        if (header.length != bytes.size - from || !sha256(bytes, from).equals(header.sha256, ignoreCase = true)) {
            throw BackupException(BackupProblem.DAMAGED)
        }
        val data = try {
            json.decodeFromString(BackupData.serializer(), bytes.decodeToString(from, bytes.size))
        } catch (e: Exception) {
            throw BackupException(BackupProblem.INVALID_DATA, e)
        } catch (e: StackOverflowError) {
            throw BackupException(BackupProblem.INVALID_DATA, e)
        } catch (e: OutOfMemoryError) {
            throw BackupException(BackupProblem.TOO_LARGE, e)
        }
        check(data)
        return Backup(header, data)
    }

    private fun readHeader(line: String): BackupHeader {
        val fields: JsonObject = try {
            json.parseToJsonElement(line).jsonObject
        } catch (e: Exception) {
            throw BackupException(BackupProblem.NOT_A_BACKUP, e)
        }
        if ((fields["app"] as? JsonPrimitive)?.content != APP) throw BackupException(BackupProblem.NOT_A_BACKUP)
        try {
            // Looked at before the rest, because a newer format may have other header fields.
            val format = fields.getValue("format").jsonPrimitive.int
            val dbVersion = fields.getValue("dbVersion").jsonPrimitive.int
            if (format > VERSION || dbVersion > DB_VERSION) throw BackupException(BackupProblem.NEWER_VERSION)
            return json.decodeFromString(BackupHeader.serializer(), line)
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(BackupProblem.DAMAGED, e)
        }
    }

    /** What the database cannot check by itself. */
    private fun check(data: BackupData) {
        val inbox = data.database.projects.filter { it.isInbox }
        val timer = data.settings.timer
        val ok = inbox.size == 1 && inbox.single().id == ProjectEntity.INBOX_ID &&
            listOf(timer.pomodoroMinutes, timer.shortBreakMinutes, timer.longBreakMinutes).all { it in 1..1440 } &&
            timer.longBreakEvery >= 1 &&
            data.settings.general.dayStartMinutes in 0..1439
        if (!ok) throw BackupException(BackupProblem.INVALID_DATA)
    }

    private fun ByteArray.indexOfFirstNewline(): Int {
        for (i in 0 until minOf(size, MAX_HEADER)) if (this[i] == '\n'.code.toByte()) return i
        return -1
    }

    private fun sha256(bytes: ByteArray, from: Int = 0): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(bytes, from, bytes.size - from)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
