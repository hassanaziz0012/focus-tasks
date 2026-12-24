package app.focustasks.feature.backup

import android.net.Uri
import app.focustasks.data.Weekdays
import app.focustasks.data.db.AchievementEntity
import app.focustasks.data.db.HandledRunEntity
import app.focustasks.data.db.AppListType
import app.focustasks.data.db.DatabaseDump
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.FolderEntity
import app.focustasks.data.db.GoalEntity
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.db.HabitCheckInEntity
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitFocusLink
import app.focustasks.data.db.HabitReminderEntity
import app.focustasks.data.db.HabitSchedule
import app.focustasks.data.db.PlantEntity
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.ProjectStatus
import app.focustasks.data.db.RewardEntryEntity
import app.focustasks.data.db.RewardKind
import app.focustasks.data.db.SessionStatus
import app.focustasks.data.db.StrictAppEntity
import app.focustasks.data.db.SubtaskEntity
import app.focustasks.data.db.TagEntity
import app.focustasks.data.db.TaskEntity
import app.focustasks.data.db.TaskReminderEntity
import app.focustasks.data.db.TaskTagCrossRef
import app.focustasks.data.db.ViewPrefsEntity
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.ThemeMode
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.tasks.RecurrenceUnit
import app.focustasks.domain.tasks.TaskGrouping
import app.focustasks.domain.tasks.TaskSort
import app.focustasks.domain.timer.FocusLink
import app.focustasks.domain.timer.StopReason
import app.focustasks.domain.timer.TimerMode
import app.focustasks.domain.timer.TimerStatus
import app.focustasks.testing.TestContainer
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackupManagerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val test = TestContainer()
    private val app = test.app
    private val manager get() = app.backupModule.manager
    private val dao get() = app.database.dumpDao()

    @After
    fun close() = test.close()

    private val date = LocalDate.of(2026, 1, 10)

    /** A row in every table with every column set to something other than its default. */
    private val full = DatabaseDump(
        folders = listOf(FolderEntity(4, "Folder", -5, 2, true, 11)),
        projects = listOf(
            ProjectEntity(1, "Inbox renamed", 9, "inbox", "", null, 0, true, ProjectStatus.ACTIVE, null, 1),
            ProjectEntity(7, "Ünïcode 🌱 \"quoted\"", -1, "work", "note\nlines", 4, 3, false, ProjectStatus.ARCHIVED, 55, 2),
        ),
        tasks = listOf(
            TaskEntity(
                12, 7, "Task", "Note", Priority.HIGH, date, 540, 30,
                RecurrenceRule(RecurrenceUnit.WEEK, 2, Weekdays.Workdays, 3, date.plusYears(1)),
                "series", 13, 4, 50, 6, true, 77, 78, 79, 80,
            ),
            TaskEntity(13, 7, "Next", createdAt = 81),
        ),
        subtasks = listOf(SubtaskEntity(21, 12, "Sub", 1, 2, 3)),
        taskReminders = listOf(TaskReminderEntity(31, 12, LocalDateTime.of(2026, 1, 10, 9, 30), 5, 6)),
        tags = listOf(TagEntity(41, "tag", 8, 9, 10)),
        taskTags = listOf(TaskTagCrossRef(12, 41)),
        viewPrefs = listOf(ViewPrefsEntity("smart:TODAY", TaskSort.PRIORITY, true, TaskGrouping.PROJECT, false)),
        focusSessions = listOf(
            FocusSessionEntity(
                51, "run", 12, 21, 7, "Task", "Sub", "Project", -1, 1000, 5000, 3000, 4000,
                mode = TimerMode.COUNT_UP, status = SessionStatus.ABANDONED, stopReason = StopReason.LEFT_APP,
                manual = true, note = "n", createdAt = 1, updatedAt = 2,
            ),
        ),
        goals = listOf(GoalEntity(61, GoalMetric.TASKS, GoalPeriod.WEEK, 5, 7, date, 3)),
        strictApps = listOf(StrictAppEntity("com.example", AppListType.ALLOW, "Example", 4)),
        habits = listOf(
            HabitEntity(
                71, "Habit", "why", "water_drop", 5, HabitSchedule.TIMES_PER_WEEK, Weekdays.Workdays, 4, 8, "glasses",
                date, HabitFocusLink.TAG, 7, 12, 41, 50, 2, 90, 91,
            ),
        ),
        habitReminders = listOf(HabitReminderEntity(81, 71, 600, false)),
        habitCheckIns = listOf(HabitCheckInEntity(71, date, 3, 1234, "ok", 9)),
        plants = listOf(PlantEntity(91, "fern", 10, 100, 1, 2, 3)),
        rewardEntries = listOf(RewardEntryEntity(95, "session:51", RewardKind.FOCUS, 25, "Task", date, 1, 2, 91)),
        achievements = listOf(AchievementEntity("first", 5, true)),
        handledRuns = listOf(HandledRunEntity("habits:run", 5)),
    )

    private val settings = AppSettings().let {
        it.copy(
            appearance = it.appearance.copy(themeMode = ThemeMode.DARK, dynamicColor = false),
            timer = it.timer.copy(pomodoroMinutes = 40, floatingTimerOpacity = 0.35f),
            general = it.general.copy(dayStartMinutes = 240),
        )
    }

    private fun uri(name: String = "backup") = Uri.fromFile(File(folder.root, name))

    private suspend fun fill() {
        dao.replaceAll(full)
        app.settings.update { settings }
    }

    private suspend fun wipe() {
        dao.replaceAll(DatabaseDump(projects = listOf(ProjectEntity(1, "Other", 0, isInbox = true, createdAt = 0))))
        app.settings.update { AppSettings() }
    }

    @Test
    fun theSampleFillsEveryTable() {
        val json = Json.encodeToJsonElement(DatabaseDump.serializer(), full).jsonObject
        assertEquals(DatabaseDump.serializer().descriptor.elementsCount, json.size)
        assertTrue(json.filterValues { it.jsonArray.isEmpty() }.isEmpty())
        val tables = app.database.openHelper.readableDatabase
            .query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('android_metadata', 'room_master_table')")
            .use { it.count }
        assertEquals("A new table must be in DatabaseDump and in this test", tables, json.size)
        assertEquals(BackupFormat.DB_VERSION, app.database.openHelper.readableDatabase.version)
    }

    @Test
    fun exportThenImportRestoresAnIdenticalState() = runTest {
        fill()
        val before = dao.dump()
        manager.export(uri())
        wipe()

        val backup = manager.read(uri())
        assertEquals(1, manager.summary(backup).records)
        manager.restore(backup)

        assertEquals(before, dao.dump())
        assertEquals(settings, app.settings.settings.value)
    }

    @Test
    fun exportOverALongerFileLeavesNoTail() = runTest {
        File(folder.root, "backup").writeBytes(ByteArray(1_000_000))
        fill()
        manager.export(uri())
        manager.read(uri())
    }

    @Test
    fun readingABadFileChangesNothing() = runTest {
        fill()
        manager.export(uri())
        val bytes = File(folder.root, "backup").readBytes()
        File(folder.root, "cut").writeBytes(bytes.copyOf(bytes.size / 2))
        // Correct checksum, but a task in a project that does not exist.
        val orphan = BackupData(full.copy(tasks = listOf(TaskEntity(1, 999, "Orphan", createdAt = 0))), settings)
        File(folder.root, "orphan").writeBytes(BackupFormat.encode(orphan, "1", 0))
        val twice = BackupData(full.copy(tags = full.tags + full.tags), settings)
        File(folder.root, "twice").writeBytes(BackupFormat.encode(twice, "1", 0))
        File(folder.root, "huge").writeBytes(ByteArray(BackupFormat.MAX_BYTES + 10))
        wipe()
        val before = dao.dump()

        val expected = mapOf(
            "cut" to BackupProblem.DAMAGED,
            "orphan" to BackupProblem.INVALID_DATA,
            "twice" to BackupProblem.INVALID_DATA,
            "huge" to BackupProblem.TOO_LARGE,
        )
        for ((name, problem) in expected) {
            val error = assertThrows(BackupException::class.java) { kotlinx.coroutines.runBlocking { manager.read(uri(name)) } }
            assertEquals(name, problem, error.problem)
        }
        assertEquals(before, dao.dump())
        assertEquals(AppSettings(), app.settings.settings.value)
    }

    /** Skipping [BackupManager.read] still cannot leave half a restore behind. */
    @Test
    fun aFailingRestoreRollsBack() = runTest {
        fill()
        val before = dao.dump()
        val header = BackupHeader(appVersion = "1", createdAt = 0, length = 0, sha256 = "")
        val bad = Backup(header, BackupData(full.copy(subtasks = listOf(SubtaskEntity(1, 999, "x", createdAt = 0))), AppSettings()))

        assertThrows(Exception::class.java) { kotlinx.coroutines.runBlocking { manager.restore(bad) } }

        assertEquals(before, dao.dump())
        assertEquals(settings, app.settings.settings.value)
    }

    @Test
    fun aRunningTimerIsStoppedAndUnlinked() = runTest {
        fill()
        manager.export(uri())
        test.timer.linkTask(FocusLink(taskId = 13, projectId = 7))
        test.timer.start()
        assertTrue(manager.timerIsBusy)

        manager.restore(manager.read(uri()))

        assertEquals(TimerStatus.IDLE, test.timer.state.value.status)
        assertEquals(FocusLink.None, test.timer.state.value.link)
    }

    @Test
    fun csvFilesAreWritten() = runTest {
        fill()
        manager.exportCsv(uri("records.csv"), CsvKind.FOCUS_RECORDS)
        manager.exportCsv(uri("tasks.csv"), CsvKind.TASKS)
        assertEquals(2, File(folder.root, "records.csv").readText().trimEnd().split("\r\n").size)
        assertTrue(File(folder.root, "tasks.csv").readText().contains("Ünïcode"))
    }
}
