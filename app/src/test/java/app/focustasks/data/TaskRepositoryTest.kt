package app.focustasks.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.data.Weekdays
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.TaskEntity
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.repo.NewTask
import app.focustasks.data.repo.TaskObserver
import app.focustasks.data.repo.TaskRepository
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.tasks.RecurrenceUnit
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.testing.TestContainer
import app.focustasks.testing.seedTestData
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TaskRepositoryTest {
    private val test = TestContainer()
    private val container = test.app
    private val changes = mutableListOf<Set<Long>>()
    private val completed = mutableListOf<TaskEntity>()
    private val observer = object : TaskObserver {
        override suspend fun onTasksChanged(taskIds: Set<Long>) {
            changes += taskIds
        }

        override suspend fun onTaskCompleted(task: TaskEntity) {
            completed += task
        }
    }
    private val failing = object : TaskObserver {
        override suspend fun onTasksChanged(taskIds: Set<Long>) = error("broken observer")
    }
    private val tasks = TaskRepository(container.database, test.clock) { listOf(failing, observer) }
    private val today: LocalDate = LocalDate.of(2026, 1, 14)

    @After
    fun close() = test.close()

    private suspend fun titles(scope: TaskScope) = tasks.observe(scope).first().map { it.task.title }
    private suspend fun titles(list: SmartList) = titles(TaskScope.Smart(list))
    private suspend fun task(id: Long): TaskWithDetails = checkNotNull(tasks.getTask(id))

    @Test
    fun `smart lists pick tasks by date`() = runTest {
        mapOf(
            "overdue" to today.minusDays(3),
            "today" to today,
            "tomorrow" to today.plusDays(1),
            "in 6 days" to today.plusDays(6),
            "in 7 days" to today.plusDays(7),
            "someday" to null,
        ).forEach { (title, due) -> tasks.create(NewTask(title, dueDate = due)) }

        assertEquals(listOf("overdue", "today"), titles(SmartList.TODAY))
        assertEquals(listOf("tomorrow"), titles(SmartList.TOMORROW))
        assertEquals(listOf("today", "tomorrow", "in 6 days"), titles(SmartList.WEEK))
        assertEquals(5, titles(SmartList.PLANNED).size)
        assertEquals(listOf("someday"), titles(SmartList.SOMEDAY))
        assertEquals(6, titles(SmartList.ALL).size)
    }

    @Test
    fun `the day changes at the user's day start`() = runTest {
        test.clock.setWallClock(LocalDateTime.of(2026, 1, 15, 2, 0))
        test.clock.dayStart = 4 * 60
        tasks.create(NewTask("late night", dueDate = today))
        assertEquals(listOf("late night"), titles(SmartList.TODAY))
    }

    @Test
    fun `completing a repeating task creates the next one and reopening removes it`() = runTest {
        val id = tasks.create(
            NewTask(
                "Water plants",
                dueDate = today,
                recurrence = RecurrenceRule.Weekly,
                subtasks = listOf("Balcony"),
                reminders = listOf(today.atTime(9, 0)),
            ),
        )
        tasks.setSubtaskCompleted(task(id).subtasks.single().id, true)
        tasks.setCompleted(setOf(id), true)

        val next = task(checkNotNull(task(id).task.nextOccurrenceId))
        assertEquals(today.plusDays(7), next.task.dueDate)
        assertEquals(task(id).task.seriesId, next.task.seriesId)
        assertEquals(0, next.completedSubtasks)
        assertEquals(today.plusDays(7).atTime(9, 0), next.reminders.single().remindAt)
        assertEquals(id, completed.single().id)

        tasks.setCompleted(setOf(id), false)
        assertNull(tasks.getTask(next.task.id))
        assertNull(task(id).task.nextOccurrenceId)
    }

    @Test
    fun `completing twice counts once`() = runTest {
        val id = tasks.create(NewTask("Once", recurrence = RecurrenceRule.Daily, dueDate = today))
        tasks.setCompleted(setOf(id), true)
        tasks.setCompleted(setOf(id), true)
        assertEquals(1, completed.size)
        assertEquals(1, titles(SmartList.ALL).size)
    }

    @Test
    fun `deleting can be undone and is purged later`() = runTest {
        val id = tasks.create(NewTask("Oops", dueDate = today))
        tasks.delete(setOf(id))
        assertTrue(titles(SmartList.TODAY).isEmpty())
        assertNull(tasks.getTask(id))

        tasks.restore(setOf(id))
        assertEquals(listOf("Oops"), titles(SmartList.TODAY))

        tasks.delete(setOf(id))
        test.clock.advanceMinutes(25 * 60)
        tasks.purgeDeleted()
        tasks.restore(setOf(id))
        assertNull(tasks.getTask(id))
    }

    @Test
    fun `search covers title note subtask and tag, and takes wildcards literally`() = runTest {
        val tag = container.tags.getOrCreate("#errand", 0)
        tasks.create(NewTask("Buy 100% juice"))
        tasks.create(NewTask("Other", note = "about juice"))
        tasks.create(NewTask("Third", subtasks = listOf("juice glasses")))
        tasks.create(NewTask("Post office", tagIds = listOf(tag)))

        assertEquals(3, tasks.search("JUICE").first().size)
        assertEquals(listOf("Buy 100% juice"), tasks.search("0%").first().map { it.task.title })
        assertEquals(listOf("Post office"), tasks.search("#errand").first().map { it.task.title })
        assertTrue(tasks.search("  ").first().isEmpty())
    }

    @Test
    fun `bulk edits change every task and report once`() = runTest {
        val ids = setOf(tasks.create(NewTask("a")), tasks.create(NewTask("b")))
        changes.clear()
        tasks.updateAll(ids) { it.copy(priority = Priority.HIGH, dueDate = today) }
        assertEquals(listOf(ids), changes)
        assertTrue(tasks.observe(TaskScope.Smart(SmartList.TODAY)).first().all { it.task.priority == Priority.HIGH })
    }

    @Test
    fun `manual order is kept`() = runTest {
        val a = tasks.create(NewTask("a"))
        val b = tasks.create(NewTask("b"))
        val c = tasks.create(NewTask("c", onTop = true))
        val inbox = TaskScope.Project(ProjectEntity.INBOX_ID)
        assertEquals(listOf("c", "a", "b"), titles(inbox))
        tasks.reorder(listOf(b, c, a))
        assertEquals(listOf("b", "c", "a"), titles(inbox))
    }

    @Test
    fun `editing reminders keeps unchanged ones`() = runTest {
        val id = tasks.create(NewTask("a", reminders = listOf(today.atTime(9, 0))))
        val kept = task(id).reminders.single()
        tasks.updateReminder(kept.copy(firedAt = 1))
        tasks.setReminders(id, listOf(today.atTime(9, 0), today.atTime(18, 30)))
        assertEquals(listOf(1L, null), task(id).reminders.sortedBy { it.remindAt }.map { it.firedAt })
        assertEquals(listOf(today.atTime(18, 30)), tasks.pendingReminders().map { it.remindAt })
    }

    @Test
    fun `focus totals include subtasks but not abandoned time`() = runTest {
        val data = container.seedTestData()
        val details = task(data.reportTask)
        assertEquals(3, details.completedPomodoros)
        assertEquals(75 * 60_000L, details.focusedMillis)
        assertNotNull(details.project)
        assertEquals(listOf("urgent"), details.tags.map { it.name })
    }

    @Test
    fun `a repeat every other week follows the first day of the week`() = runTest {
        container.settings.update { it.copy(general = it.general.copy(weekStart = DayOfWeek.SUNDAY)) }
        val rule = RecurrenceRule(RecurrenceUnit.WEEK, interval = 2, weekdays = Weekdays.of(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY))
        val sunday = LocalDate.of(2026, 1, 18)
        val id = container.tasks.create(NewTask("Water plants", dueDate = sunday, recurrence = rule))
        container.tasks.setCompleted(setOf(id), true)
        val next = container.tasks.observe(TaskScope.Smart(SmartList.PLANNED)).first().single()
        assertEquals("the Wednesday of the same week", sunday.plusDays(3), next.task.dueDate)
    }

    /** More ids than SQLite takes in one statement (999 up to Android 11, 32766 here). */
    @Test
    fun `a bulk edit has no size limit`() = runTest {
        val tag = container.tags.getOrCreate("bulk", 1)
        val id = tasks.create(NewTask("The only one", tagIds = listOf(tag)))
        val many = (1L..40_000L).toSet() + id
        tasks.updateAll(many) { it.copy(priority = Priority.HIGH) }
        assertEquals(Priority.HIGH, task(id).task.priority)
        tasks.removeTags(many, setOf(tag))
        assertTrue(task(id).tags.isEmpty())
        tasks.setCompleted(many, true)
        assertTrue(task(id).task.isCompleted)
        tasks.delete(many)
        assertNull(tasks.getTask(id))
        tasks.restore(many)
        assertNotNull(tasks.getTask(id))
    }
}
