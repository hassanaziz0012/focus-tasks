package app.focustasks.feature.backup

import app.focustasks.data.db.DatabaseDump
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.SubtaskEntity
import app.focustasks.data.db.TagEntity
import app.focustasks.data.db.TaskEntity
import app.focustasks.data.db.TaskTagCrossRef
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvExportTest {
    private val utc = ZoneId.of("UTC")

    @Test
    fun quotesCommasQuotesAndFormulas() {
        assertEquals("plain", CsvExport.cell("plain"))
        assertEquals("\"a,b\"", CsvExport.cell("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", CsvExport.cell("say \"hi\""))
        assertEquals("\"two\nlines\"", CsvExport.cell("two\nlines"))
        assertEquals("'=1+1", CsvExport.cell("=1+1"))
        assertEquals("'@cmd", CsvExport.cell("@cmd"))
    }

    @Test
    fun recordsAndTasks() {
        val dump = DatabaseDump(
            projects = listOf(ProjectEntity(id = 1, name = "Tasks", color = 0, createdAt = 0)),
            tasks = listOf(TaskEntity(id = 3, title = "Write, then edit", createdAt = 0)),
            subtasks = listOf(SubtaskEntity(taskId = 3, title = "a", completedAt = 1, createdAt = 0)),
            tags = listOf(TagEntity(id = 2, name = "deep", color = 0, createdAt = 0)),
            taskTags = listOf(TaskTagCrossRef(3, 2)),
            focusSessions = listOf(
                FocusSessionEntity(taskId = 3, taskTitle = "Write, then edit", startAt = 0, endAt = 1_500_000, focusedMillis = 1_500_000, createdAt = 0),
            ),
        )
        val records = CsvExport.focusRecords(dump, utc).removePrefix("\uFEFF").trimEnd().split("\r\n")
        assertEquals("1970-01-01 00:00:00,1970-01-01 00:25:00,25.00,pomodoro,completed,no,\"Write, then edit\",,,", records[1])
        val tasks = CsvExport.tasks(dump, utc).trimEnd().split("\r\n")
        assertEquals("\"Write, then edit\",Tasks,none,,,1970-01-01 00:00:00,0,1,25.00,deep,1/1,", tasks[1])
    }
}
