package app.focustasks.feature.backup

import app.focustasks.data.db.DatabaseDump
import app.focustasks.data.db.SessionStatus
import app.focustasks.domain.timer.TimerPhase
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Spreadsheet exports. Times are local, numbers use a dot, the columns are the same in every language. */
object CsvExport {
    private val dateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    fun focusRecords(dump: DatabaseDump, zone: ZoneId): String {
        val rows = dump.focusSessions.filter { it.kind == TimerPhase.FOCUS }.sortedBy { it.startAt }.map { s ->
            listOf(
                time(s.startAt, zone),
                time(s.endAt, zone),
                minutes(s.focusedMillis),
                s.mode.name.lowercase(),
                s.status.name.lowercase(),
                if (s.manual) "yes" else "no",
                s.taskTitle.orEmpty(),
                s.subtaskTitle.orEmpty(),
                s.projectName.orEmpty(),
                s.note,
            )
        }
        return table(
            listOf("start", "end", "focus_minutes", "mode", "status", "added_by_hand", "task", "subtask", "project", "note"),
            rows,
        )
    }

    fun tasks(dump: DatabaseDump, zone: ZoneId): String {
        val projects = dump.projects.associateBy { it.id }
        val tags = dump.tags.associateBy { it.id }
        val tagsOfTask = dump.taskTags.groupBy({ it.taskId }, { tags[it.tagId]?.name.orEmpty() })
        val subtasks = dump.subtasks.groupBy { it.taskId }
        val sessions = dump.focusSessions
            .filter { it.kind == TimerPhase.FOCUS && it.status != SessionStatus.ABANDONED }
            .groupBy { it.taskId }
        val rows = dump.tasks.filter { it.deletedAt == null }.sortedBy { it.createdAt }.map { task ->
            val own = sessions[task.id].orEmpty()
            val subs = subtasks[task.id].orEmpty()
            listOf(
                task.title,
                projects[task.projectId]?.name.orEmpty(),
                task.priority.name.lowercase(),
                task.dueDate?.toString().orEmpty(),
                task.completedAt?.let { time(it, zone) }.orEmpty(),
                time(task.createdAt, zone),
                task.estimatedPomodoros.toString(),
                own.count { it.isPomodoro }.toString(),
                minutes(own.sumOf { it.focusedMillis }),
                tagsOfTask[task.id].orEmpty().joinToString(" "),
                if (subs.isEmpty()) "" else "${subs.count { it.isCompleted }}/${subs.size}",
                task.note,
            )
        }
        return table(
            listOf(
                "title", "project", "priority", "due_date", "completed_at", "created_at",
                "estimated_pomodoros", "completed_pomodoros", "focus_minutes", "tags", "subtasks_done", "note",
            ),
            rows,
        )
    }

    /** RFC 4180, with a byte order mark so spreadsheets read it as UTF-8. */
    private fun table(header: List<String>, rows: List<List<String>>): String =
        "\uFEFF" + (listOf(header) + rows).joinToString("") { row -> row.joinToString(",", postfix = "\r\n", transform = ::cell) }

    /** A leading apostrophe stops spreadsheets from running text that looks like a formula. */
    internal fun cell(value: String): String {
        val safe = if (value.isNotEmpty() && value[0] in "=+-@\t\r") "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }

    private fun time(millis: Long, zone: ZoneId): String = dateTime.format(Instant.ofEpochMilli(millis).atZone(zone))

    private fun minutes(millis: Long): String = String.format(Locale.ROOT, "%.2f", millis / 60_000.0)
}
