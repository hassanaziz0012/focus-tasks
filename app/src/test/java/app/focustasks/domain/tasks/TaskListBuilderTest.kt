package app.focustasks.domain.tasks

import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.TaskEntity
import app.focustasks.data.db.TaskFocusView
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.db.ViewPrefsEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskListBuilderTest {
    private val today = LocalDate.of(2026, 1, 14)
    private val inbox = ProjectEntity(id = 1, name = "Tasks", color = 0, isInbox = true, createdAt = 0)
    private val work = ProjectEntity(id = 2, name = "Work", color = 0, sortOrder = 2, createdAt = 0)
    private val art = ProjectEntity(id = 3, name = "Art", color = 0, sortOrder = 1, createdAt = 0)

    private fun task(
        id: Long,
        title: String = "t$id",
        due: LocalDate? = null,
        priority: Priority = Priority.NONE,
        project: ProjectEntity = inbox,
        minute: Int? = null,
        pinned: Boolean = false,
        estimate: Int = 0,
        length: Int? = null,
        done: Int = 0,
        completedAt: Long? = null,
        order: Long = id,
    ) = TaskWithDetails(
        TaskEntity(
            id = id, projectId = project.id, title = title, dueDate = due, priority = priority, startMinute = minute, pinned = pinned,
            estimatedPomodoros = estimate, pomodoroMinutes = length, sortOrder = order, completedAt = completedAt, createdAt = id,
        ),
        project,
        focus = TaskFocusView(id, done, done * 1_000L),
    )

    private fun sorted(sort: TaskSort, descending: Boolean = false, vararg tasks: TaskWithDetails) =
        tasks.sortedWith(taskComparator(sort, descending)).map { it.task.id }

    @Test
    fun `due dates sort with undated tasks last in both directions`() {
        val tasks = arrayOf(task(1), task(2, due = today), task(3, due = today.minusDays(1)), task(4, due = today, minute = 60))
        assertEquals(listOf(3L, 4L, 2L, 1L), sorted(TaskSort.DUE_DATE, false, *tasks))
        assertEquals(listOf(4L, 2L, 3L, 1L), sorted(TaskSort.DUE_DATE, true, *tasks))
    }

    @Test
    fun `each sort orders as expected and pinned tasks lead`() {
        val a = task(1, "banana", priority = Priority.LOW, project = work, order = 3)
        val b = task(2, "Apple", priority = Priority.HIGH, project = art, order = 2)
        val c = task(3, "cherry", project = inbox, pinned = true, order = 9)
        assertEquals(listOf(3L, 2L, 1L), sorted(TaskSort.MANUAL, false, a, b, c))
        assertEquals(listOf(3L, 2L, 1L), sorted(TaskSort.TITLE, false, a, b, c))
        assertEquals(listOf(3L, 1L, 2L), sorted(TaskSort.TITLE, true, a, b, c))
        assertEquals(listOf(3L, 2L, 1L), sorted(TaskSort.PRIORITY, false, a, b, c))
        assertEquals(listOf(3L, 1L, 2L), sorted(TaskSort.PRIORITY, true, a, b, c))
        assertEquals(listOf(3L, 2L, 1L), sorted(TaskSort.CREATED, false, a, b, c))
        assertEquals(listOf(3L, 2L, 1L), sorted(TaskSort.PROJECT, false, a, b, c))
    }

    @Test
    fun `dates group into overdue, days and no date`() {
        val sections = buildSections(
            listOf(
                task(1), task(2, due = today.plusDays(2)), task(3, due = today.minusDays(5), priority = Priority.LOW),
                task(4, due = today), task(5, due = today.minusDays(1), priority = Priority.HIGH),
            ),
            ViewPrefsEntity("x", TaskSort.PRIORITY, grouping = TaskGrouping.DATE),
            today,
        )
        assertEquals(
            listOf(TaskGroup.Overdue, TaskGroup.Day(today), TaskGroup.Day(today.plusDays(2)), TaskGroup.NoDate),
            sections.map { it.group },
        )
        assertEquals("the sort holds over several overdue days", listOf(5L, 3L), sections.first().tasks.map { it.task.id })
    }

    @Test
    fun `projects group with the inbox first, priorities from high to none`() {
        val tasks = listOf(task(1, project = work), task(2, project = art, priority = Priority.HIGH), task(3))
        fun groups(grouping: TaskGrouping) = buildSections(tasks, ViewPrefsEntity("x", grouping = grouping), today).map { it.group.key }
        assertEquals(listOf("project:1", "project:3", "project:2"), groups(TaskGrouping.PROJECT))
        assertEquals(listOf("priority:HIGH", "priority:NONE"), groups(TaskGrouping.PRIORITY))
        assertEquals(listOf("all"), groups(TaskGrouping.NONE))
        assertTrue(buildSections(emptyList(), ViewPrefsEntity("x"), today).isEmpty())
    }

    @Test
    fun `completed tasks group by the day they were finished`() {
        val sections = completedSections(listOf(task(1, completedAt = 5), task(2, completedAt = 25), task(3), task(4, completedAt = 9))) {
            LocalDate.ofEpochDay(it / 10)
        }
        assertEquals(listOf(listOf(2L), listOf(4L, 1L)), sections.map { s -> s.tasks.map { it.task.id } })
    }

    @Test
    fun `the summary counts only pomodoros still ahead, in each task's own length`() {
        val open = listOf(task(1, estimate = 4, done = 1), task(2, estimate = 1, done = 3), task(3, estimate = 2, length = 50), task(4))
        val summary = summarize(open, completed = 7, focusedMillis = 9, defaultPomodoroMinutes = 25)
        assertEquals(ListSummary(openTasks = 4, estimatedMinutes = 3 * 25 + 2 * 50, focusedMillis = 9, completedTasks = 7), summary)
    }

    @Test
    fun `ranges work in both directions and survive a vanished anchor`() {
        val order = listOf(5L, 3L, 8L, 1L)
        assertEquals(setOf(3L, 8L, 1L), rangeBetween(order, 1, 3))
        assertEquals(setOf(5L, 3L), rangeBetween(order, 5, 3))
        assertEquals(setOf(8L), rangeBetween(order, 99, 8))
    }

    @Test
    fun `reminder presets skip the past and doubles`() {
        val now = LocalDateTime.of(2026, 1, 14, 10, 0)
        fun presets(due: LocalDate?, minute: Int?) = reminderPresets(due, minute, now).map { it.first }
        assertEquals(listOf(ReminderPreset.IN_AN_HOUR, ReminderPreset.TOMORROW_MORNING), presets(today, null))
        assertEquals(
            listOf(ReminderPreset.AT_START, ReminderPreset.TEN_MINUTES_BEFORE, ReminderPreset.HOUR_BEFORE, ReminderPreset.IN_AN_HOUR, ReminderPreset.TOMORROW_MORNING),
            presets(today, 15 * 60),
        )
        assertEquals("tomorrow at nine is offered once", 1, reminderPresets(today.plusDays(1), 9 * 60, now).count { it.second == today.plusDays(1).atTime(9, 0) })
    }

    @Test
    fun `reminders keep their distance to the due date`() {
        val at = today.atTime(9, 0)
        assertEquals(listOf(at.plusDays(3)), shiftReminders(listOf(at), today, today.plusDays(3)))
        assertEquals(listOf(at), shiftReminders(listOf(at), null, today))
    }

    @Test
    fun `new tasks take the list's date, project or tag`() {
        assertEquals(today, newTaskDefaults(TaskScope.Smart(SmartList.TODAY), today).dueDate)
        assertEquals(today.plusDays(1), newTaskDefaults(TaskScope.Smart(SmartList.TOMORROW), today).dueDate)
        assertEquals(NewTaskDefaults(), newTaskDefaults(TaskScope.Smart(SmartList.SOMEDAY), today))
        assertEquals(4L, newTaskDefaults(TaskScope.Project(4), today).projectId)
        assertEquals(4L, newTaskDefaults(TaskScope.Tag(4), today).tagId)
    }

    @Test
    fun `calendar pages lead back to their dates`() {
        assertEquals(YearMonth.of(2026, 1), CalendarPages.month(CalendarPages.monthPage(today)))
        DayOfWeek.entries.forEach { start ->
            val week = CalendarPages.week(CalendarPages.weekPage(today, start), start)
            assertTrue(today in week)
            assertEquals(start, week.first().dayOfWeek)
            assertEquals(42, monthGrid(YearMonth.of(2026, 2), start).size)
            assertEquals(start, monthGrid(YearMonth.of(2026, 2), start).first().dayOfWeek)
        }
        assertEquals(LocalDate.of(2026, 2, 28), dayInMonth(YearMonth.of(2026, 2), LocalDate.of(2026, 1, 31), today))
        assertEquals(today, dayInMonth(YearMonth.of(2026, 1), LocalDate.of(2026, 2, 3), today))
    }

    @Test
    fun `overlapping blocks share the width, others get all of it`() {
        val placed = placeBlocks(listOf(TimeBlock("a", 0, 60), TimeBlock("b", 30, 90), TimeBlock("c", 60, 100), TimeBlock("d", 100, 120)))
        assertEquals(
            mapOf("a" to (0 to 2), "b" to (1 to 2), "c" to (0 to 2), "d" to (0 to 1)),
            placed.associate { it.block.item to (it.lane to it.lanes) },
        )
    }
}
