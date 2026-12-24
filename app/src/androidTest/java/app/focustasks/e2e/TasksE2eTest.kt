package app.focustasks.e2e

import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import app.focustasks.core.nav.TopLevel
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.feature.tasks.CalendarTags
import app.focustasks.feature.tasks.EditorTags
import app.focustasks.feature.tasks.PickerTags
import app.focustasks.feature.tasks.QuickAddTags
import app.focustasks.feature.tasks.ReminderScheduler
import app.focustasks.feature.tasks.SearchTags
import app.focustasks.feature.tasks.TaskDetailTags
import app.focustasks.feature.tasks.TaskListTags
import app.focustasks.feature.tasks.TaskRowTags
import app.focustasks.feature.tasks.TasksTags
import app.focustasks.testing.TestData
import app.focustasks.testing.seedTestData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class TasksE2eTest : E2eTest() {
    private lateinit var data: TestData

    override suspend fun prepare() {
        data = container.seedTestData()
    }

    private fun task(id: Long): TaskWithDetails? = runBlocking { container.tasks.getTask(id) }
    private fun find(title: String): TaskWithDetails? =
        runBlocking { container.tasks.search(title).first() }.firstOrNull { it.task.title == title }

    private fun eventually(condition: () -> Boolean) = compose.waitUntil(TIMEOUT, condition)

    private fun tap(tag: String) {
        waitForTag(tag, TIMEOUT)
        compose.onNodeWithTag(tag).performClick()
    }

    private fun openList(scope: TaskScope) {
        waitForTag(TasksTags.HOME, TIMEOUT)
        compose.onNodeWithTag(TasksTags.HOME).performScrollToNode(hasTestTag(TasksTags.list(scope)))
        tap(TasksTags.list(scope))
        waitForTag(TaskListTags.LIST, TIMEOUT)
    }

    private fun scrollDetailTo(tag: String) {
        waitForTag(TaskDetailTags.LIST, TIMEOUT)
        compose.onNodeWithTag(TaskDetailTags.LIST).performScrollToNode(hasTestTag(tag))
    }

    @Test
    fun addEditAndCompleteATask() {
        tap(TaskListTags.ADD)
        waitForTag(QuickAddTags.TITLE, TIMEOUT)
        compose.onNodeWithTag(QuickAddTags.TITLE).performTextInput("Book the train")
        tap(QuickAddTags.DUE)
        tap(PickerTags.TODAY)
        tap(QuickAddTags.DETAILS)

        waitForTag(TaskDetailTags.TITLE, TIMEOUT)
        val id = checkNotNull(find("Book the train")).task.id
        assertEquals(container.time.today(), task(id)!!.task.dueDate)
        compose.onNodeWithTag(TaskDetailTags.TITLE).performTextReplacement("Book the night train")
        eventually { task(id)!!.task.title == "Book the night train" }
        scrollDetailTo(TaskDetailTags.NEW_SUBTASK)
        compose.onNodeWithTag(TaskDetailTags.NEW_SUBTASK).performTextInput("Compare prices")
        compose.onNodeWithTag(CommonTags.BACK).performClick()

        openList(TaskScope.Smart(SmartList.TODAY))
        compose.onNodeWithTag(TaskListTags.LIST).performScrollToNode(hasTestTag(TaskRowTags.check(id)))
        tap(TaskRowTags.check(id))
        eventually { task(id)!!.task.isCompleted }
    }

    @Test
    fun completingARepeatingTaskPlansTheNextOne() {
        val today = container.time.today()
        val id = runBlocking { container.tasks.create(NewTask("Stretch", dueDate = today, recurrence = RecurrenceRule.Daily)) }
        openList(TaskScope.Smart(SmartList.TODAY))
        compose.onNodeWithTag(TaskListTags.LIST).performScrollToNode(hasTestTag(TaskRowTags.check(id)))
        tap(TaskRowTags.check(id))
        eventually { task(id)!!.task.isCompleted }
        val next = checkNotNull(task(checkNotNull(task(id)!!.task.nextOccurrenceId)))
        assertEquals(today.plusDays(1), next.task.dueDate)
    }

    @Test
    fun bulkEditAndUndoADelete() {
        openList(TaskScope.Smart(SmartList.TODAY))
        waitForTag(TaskRowTags.row(data.laundryTask), TIMEOUT)
        compose.onNodeWithTag(TaskRowTags.row(data.laundryTask)).performTouchInput { longClick() }
        tap(TaskRowTags.row(data.reportTask))
        tap(TaskListTags.BULK_PRIORITY)
        tap(PickerTags.priority(Priority.LOW))
        eventually { listOf(data.laundryTask, data.reportTask).all { task(it)!!.task.priority == Priority.LOW } }

        compose.onNodeWithTag(TaskRowTags.row(data.laundryTask)).performTouchInput { longClick() }
        tap(TaskListTags.BULK_DELETE)
        eventually { task(data.laundryTask) == null }
        eventually { runCatching { compose.onNodeWithText("Undo").assertExists() }.isSuccess }
        compose.onNodeWithText("Undo").performClick()
        eventually { task(data.laundryTask) != null }
    }

    @Test
    fun createAProjectInAFolder() {
        tap(TasksTags.MENU)
        tap(TasksTags.NEW_PROJECT)
        waitForTag(EditorTags.NAME, TIMEOUT)
        compose.onNodeWithTag(EditorTags.NAME).performTextInput("Garden")
        hideKeyboard()
        compose.onNodeWithTag(EditorTags.FOLDER).performScrollTo()
        tap(EditorTags.FOLDER)
        tap(EditorTags.folder(data.folder))
        tap(EditorTags.SAVE)
        eventually { runBlocking { container.projects.observeProjects().first() }.any { it.name == "Garden" && it.folderId == data.folder } }
        waitForTag(TasksTags.HOME, TIMEOUT)
    }

    @Test
    fun searchFindsASubtask() {
        tap(TasksTags.SEARCH)
        waitForTag(SearchTags.FIELD, TIMEOUT)
        compose.onNodeWithTag(SearchTags.FIELD).performTextInput("Collect num")
        waitForTag(TaskRowTags.row(data.reportTask), TIMEOUT)
    }

    @Test
    fun playStartsFocusOnTheTask() {
        openList(TaskScope.Smart(SmartList.TODAY))
        tap(TaskRowTags.play(data.laundryTask))
        eventually { container.focusController.state.value.link.taskId == data.laundryTask }
        waitForTag(TopLevel.TIMER.testTag, TIMEOUT)
        compose.onNodeWithTag(TopLevel.TIMER.testTag).assertIsSelected()
    }

    @Test
    fun theCalendarAddsToAnotherDay() {
        tap(TopLevel.CALENDAR.testTag)
        waitForTag(CalendarTags.LIST, TIMEOUT)
        // The middle of the month is on screen whatever today is.
        val day = container.time.today().withDayOfMonth(15)
        tap(CalendarTags.day(day))
        tap(TaskListTags.ADD)
        waitForTag(QuickAddTags.TITLE, TIMEOUT)
        compose.onNodeWithTag(QuickAddTags.TITLE).performTextInput("Haircut")
        tap(QuickAddTags.SAVE)
        eventually { find("Haircut")?.task?.dueDate == day }
    }

    /** A real alarm, a real notification and its button. */
    @Test
    fun aReminderRingsAndCompletesTheTask() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        fun notification() = manager.activeNotifications.firstOrNull { it.tag == ReminderScheduler.TAG && it.id == data.laundryTask.toInt() }?.notification
        runBlocking {
            container.tasks.setReminders(data.laundryTask, listOf(container.time.now().plusDays(1)))
            // Reminders are set to the minute; a snooze can end in a few seconds.
            val reminder = container.tasks.getTask(data.laundryTask)!!.reminders.single()
            container.tasks.updateReminder(reminder.copy(snoozedUntil = container.time.nowMillis() + 6_000))
            container.tasksModule.reminders.fireDue()
        }
        compose.waitUntil(60_000) { notification() != null }
        val complete = checkNotNull(notification()).actions.first { it.title == "Complete" }
        assertNotNull(complete)
        complete.actionIntent.send()
        eventually { task(data.laundryTask)!!.task.isCompleted && notification() == null }
    }

    private companion object {
        const val TIMEOUT = 15_000L
    }
}
