package app.focustasks.feature.tasks

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import app.focustasks.core.nav.AppShell
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.nav.TopLevel
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.data.db.ProjectEntity
import app.focustasks.data.db.ProjectStatus
import app.focustasks.data.db.TaskWithDetails
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.tasks.Priority
import app.focustasks.domain.tasks.RecurrenceUnit
import app.focustasks.domain.tasks.ReminderPreset
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskGrouping
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.domain.tasks.TaskSort
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import app.focustasks.testing.TestData
import app.focustasks.testing.seedTestData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uses the task screens inside the real app frame, like a user does. */
class TasksFlowTest : ScreenTest() {
    private lateinit var data: TestData
    private lateinit var controller: NavHostController
    private val today get() = container.time.today()

    private fun open(link: () -> DeepLink? = { null }, variant: ScreenVariant = ScreenVariant.PhoneLight, seed: suspend () -> Unit = {}) {
        runBlocking {
            data = container.seedTestData()
            seed()
        }
        show(variant) {
            controller = rememberNavController()
            AppShell(link()?.let { flowOf(it) } ?: flowOf(), controller)
        }
    }

    private fun openList(scope: TaskScope, seed: suspend () -> Unit = {}) {
        open({ DeepLink.TaskList(scope.key) }, seed = seed)
        await(TaskListTags.ADD)
    }

    private fun smart(list: SmartList) = TaskScope.Smart(list)
    private fun task(id: Long): TaskWithDetails? = runBlocking { container.tasks.getTask(id) }
    private fun find(title: String): TaskWithDetails? =
        runBlocking { container.tasks.search(title).first() }.firstOrNull { it.task.title == title }

    private fun eventually(what: String, condition: () -> Boolean) = eventually({ what }, condition)

    private fun eventually(what: () -> String = { "condition" }, condition: () -> Boolean) {
        try {
            compose.waitUntil(10_000) {
                // Saving hops over the main looper, which only runs when something asks for it.
                compose.waitForIdle()
                condition()
            }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("never happened: ${what()}", e)
        }
    }

    private fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun await(tag: String) = eventually(tag) { exists(tag) }
    private fun awaitGone(tag: String) = eventually("no $tag") { !exists(tag) }
    private fun awaitText(text: String) = eventually(text) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(tag: String) {
        await(tag)
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    private fun scrollIn(list: String, tag: String) {
        await(list)
        compose.onNodeWithTag(list).performScrollToNode(hasTestTag(tag))
    }

    private fun select(vararg ids: Long) {
        await(TaskRowTags.row(ids.first()))
        compose.onNodeWithTag(TaskRowTags.row(ids.first())).performTouchInput { longClick() }
        compose.waitForIdle()
        ids.drop(1).forEach { tap(TaskRowTags.row(it)) }
    }

    @Test
    fun `quick add takes the list's date and stays open for more`() {
        openList(smart(SmartList.TOMORROW))
        tap(TaskListTags.ADD)
        await(QuickAddTags.TITLE)
        compose.onNodeWithTag(QuickAddTags.TITLE).performTextInput("Pack the bag")
        tap(QuickAddTags.PRIORITY)
        tap(PickerTags.priority(Priority.HIGH))
        tap(QuickAddTags.SAVE)
        compose.onNodeWithTag(QuickAddTags.TITLE).performTextInput("Charge the camera")
        compose.onNodeWithTag(QuickAddTags.TITLE).performImeAction()
        eventually { find("Pack the bag") != null && find("Charge the camera") != null }
        assertEquals(today.plusDays(1), find("Pack the bag")!!.task.dueDate)
        assertEquals(Priority.HIGH, find("Pack the bag")!!.task.priority)
        tap(QuickAddTags.SCRIM)
        awaitGone(QuickAddTags.TITLE)
        awaitText("Charge the camera")
    }

    @Test
    fun `quick add from a project uses that project, and details opens the editor`() {
        openList(TaskScope.Project(runBlocking { container.projects.createProject("First", 0) }))
        tap(TaskListTags.ADD)
        await(QuickAddTags.TITLE)
        compose.onNodeWithTag(QuickAddTags.TITLE).performTextInput("Oil the hinges")
        tap(QuickAddTags.DUE)
        tap(PickerTags.TODAY)
        tap(QuickAddTags.DETAILS)
        await(TaskDetailTags.TITLE)
        val created = find("Oil the hinges")!!
        assertEquals("First", created.project.name)
        assertEquals(today, created.task.dueDate)
    }

    @Test
    fun `completing moves the task down and undo brings it back`() {
        openList(smart(SmartList.TODAY))
        tap(TaskRowTags.check(data.reportTask))
        eventually { task(data.reportTask)!!.task.isCompleted }
        awaitText("Task completed")
        await(TaskListTags.COMPLETED_HEADER)
        compose.onNodeWithText("Undo").performClick()
        eventually { !task(data.reportTask)!!.task.isCompleted }
    }

    @Test
    fun `overdue tasks have a heading and move to today at once`() {
        openList(smart(SmartList.TODAY))
        await(TaskListTags.group("overdue"))
        tap(TaskListTags.MOVE_TO_TODAY)
        eventually { task(data.laundryTask)!!.task.dueDate == today }
        awaitGone(TaskListTags.group("overdue"))
        compose.onNodeWithText("Undo").performClick()
        eventually { task(data.laundryTask)!!.task.dueDate == today.minusDays(1) }
    }

    @Test
    fun `the header adds up estimates, focus and completed tasks`() {
        openList(TaskScope.Project(2))
        listOf("25 min", "1 h 15 min", "1", "0").forEach { value ->
            assertTrue(value, compose.onAllNodes(hasText(value, substring = false)).fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test
    fun `play starts focus on the task and shows the timer`() {
        openList(smart(SmartList.TODAY))
        tap(TaskRowTags.play(data.laundryTask))
        eventually { testContainer.timer.state.value.isFocusing }
        assertEquals(data.laundryTask, testContainer.timer.state.value.link.taskId)
        await(TopLevel.TIMER.testTag)
        compose.onNodeWithTag(TopLevel.TIMER.testTag).assertIsSelected()
    }

    @Test
    fun `subtasks unfold, tick off and start focus for their task`() {
        openList(smart(SmartList.TODAY))
        val (first, second) = task(data.reportTask)!!.subtasks.sortedWith(subtaskOrder)
        assertFalse(exists(TaskRowTags.subtaskCheck(first.id)))
        tap(TaskRowTags.expand(data.reportTask))
        tap(TaskRowTags.subtaskCheck(first.id))
        eventually { task(data.reportTask)!!.completedSubtasks == 1 }
        awaitText("1/3")
        tap(TaskRowTags.subtaskPlay(second.id))
        eventually { testContainer.timer.state.value.link.subtaskId == second.id }
        assertEquals(data.reportTask, testContainer.timer.state.value.link.taskId)
    }

    @Test
    fun `bulk edit changes priority, date and project, and can be undone`() {
        openList(smart(SmartList.TODAY))
        select(data.laundryTask, data.reportTask)
        awaitText("2 selected")
        tap(TaskListTags.BULK_PRIORITY)
        tap(PickerTags.priority(Priority.MEDIUM))
        eventually { task(data.laundryTask)!!.task.priority == Priority.MEDIUM && task(data.reportTask)!!.task.priority == Priority.MEDIUM }
        eventually { compose.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Undo").performClick()
        eventually { task(data.laundryTask)!!.task.priority == Priority.NONE && task(data.reportTask)!!.task.priority == Priority.HIGH }

        select(data.laundryTask, data.reportTask)
        tap(TaskListTags.BULK_MOVE)
        tap(PickerTags.project(ProjectEntity.INBOX_ID))
        eventually { task(data.laundryTask)!!.project.isInbox && task(data.reportTask)!!.project.isInbox }

        select(data.laundryTask, data.reportTask)
        tap(TaskListTags.BULK_DATE)
        tap(PickerTags.TOMORROW)
        eventually { task(data.laundryTask)!!.task.dueDate == today.plusDays(1) && task(data.reportTask)!!.task.dueDate == today.plusDays(1) }
    }

    @Test
    fun `bulk edit adds and removes tags`() {
        openList(smart(SmartList.TODAY))
        select(data.laundryTask, data.reportTask)
        tap(TaskListTags.BULK_TAGS)
        // Only one of the two has "urgent": the first tap gives it to both.
        tap(PickerTags.tag(data.urgentTag))
        compose.onNodeWithTag(PickerTags.NEW_TAG).performScrollTo().performTextInput("home")
        tap(PickerTags.ADD_TAG)
        eventually { runBlocking { container.tags.observeTags().first() }.any { it.name == "home" } }
        compose.waitForIdle()
        compose.onNodeWithTag(PickerTags.APPLY).performScrollTo()
        tap(PickerTags.APPLY)
        fun tags(id: Long) = task(id)!!.tags.map { it.name }.toSet()
        eventually { tags(data.laundryTask) == setOf("urgent", "home") && tags(data.reportTask) == setOf("urgent", "home") }

        select(data.laundryTask, data.reportTask)
        tap(TaskListTags.BULK_TAGS)
        tap(PickerTags.tag(data.urgentTag))
        compose.onNodeWithTag(PickerTags.APPLY).performScrollTo()
        tap(PickerTags.APPLY)
        eventually { tags(data.laundryTask) == setOf("home") && tags(data.reportTask) == setOf("home") }
    }

    @Test
    fun `select all completes and deletes everything, with undo`() {
        openList(TaskScope.Project(3))
        val ids = runBlocking { container.tasks.observe(TaskScope.Project(3)).first() }.map { it.task.id }.toSet()
        assertEquals(2, ids.size)
        select(ids.first())
        tap(TaskListTags.SELECT_ALL)
        awaitText("2 selected")
        tap(TaskListTags.BULK_COMPLETE)
        eventually { ids.all { task(it)!!.task.isCompleted } }
        eventually { exists(TaskRowTags.row(ids.first())) }
        select(ids.first())
        tap(TaskListTags.SELECT_ALL)
        tap(TaskListTags.BULK_DELETE)
        eventually { ids.all { task(it) == null } }
        awaitText("2 tasks deleted")
        compose.onNodeWithText("Undo").performClick()
        eventually { ids.all { task(it) != null } }
    }

    @Test
    fun `a second long press selects the range between`() {
        lateinit var ids: List<Long>
        openList(TaskScope.Project(ProjectEntity.INBOX_ID)) { ids = (1..4).map { container.tasks.create(NewTask("Step $it")) } }
        select(ids[0])
        compose.onNodeWithTag(TaskRowTags.row(ids[2])).performTouchInput { longClick() }
        awaitText("3 selected")
        compose.onNodeWithTag(TaskRowTags.row(ids[1])).assertIsSelected()
    }

    @Test
    fun `sorting and grouping persist for the view`() {
        openList(smart(SmartList.ALL))
        tap(TaskListTags.SORT)
        tap(TaskListTags.sort(TaskSort.TITLE))
        listOf("Reversed", "None").forEach { choice ->
            compose.onNodeWithText(choice).performScrollTo()
            compose.waitForIdle()
            compose.onNodeWithText(choice).performClick()
            compose.waitForIdle()
        }
        fun stored() = runBlocking { container.tasks.observeViewPrefs(smart(SmartList.ALL)).first() }
        eventually({ "title, reversed and ungrouped, is ${stored()}" }) {
            stored().let {
                it.sort == TaskSort.TITLE && it.descending && it.grouping == TaskGrouping.NONE
            }
        }
        assertEquals(TaskGrouping.DATE, runBlocking { container.tasks.observeViewPrefs(smart(SmartList.PLANNED)).first() }.grouping)
        show { AppShell(flowOf(DeepLink.TaskList(smart(SmartList.ALL).key)), rememberNavController()) }
        await(TaskListTags.LIST)
        assertFalse("no headings left", exists(TaskListTags.group("project:1")))
        val top = { title: String -> compose.onNodeWithText(title).getUnclippedBoundsInRoot().top }
        assertTrue(top("Write the quarterly report") < top("Do the laundry"))
    }

    @Test
    fun `tasks are dragged into a new order`() {
        lateinit var ids: List<Long>
        openList(TaskScope.Project(ProjectEntity.INBOX_ID)) { ids = (1..3).map { container.tasks.create(NewTask("Step $it")) } }
        fun order() = runBlocking { container.tasks.observe(TaskScope.Project(ProjectEntity.INBOX_ID)).first() }.map { it.task.title }
        assertEquals(listOf("Read chapter 4", "Step 1", "Step 2", "Step 3"), order())
        tap(TaskListTags.MENU)
        tap(TaskListTags.SELECT)
        await(TaskRowTags.handle(ids[2]))
        val rowHeight = compose.onNodeWithTag(TaskRowTags.row(ids[1])).getUnclippedBoundsInRoot().let { it.bottom - it.top }
        compose.onNodeWithTag(TaskRowTags.handle(ids[2])).performTouchInput {
            down(center)
            repeat(20) {
                moveBy(androidx.compose.ui.geometry.Offset(0f, -(rowHeight * 2).toPx() / 20))
                advanceEventTime(16)
            }
            up()
        }
        eventually("dragged up two places, is ${order()}") { order() == listOf("Read chapter 4", "Step 3", "Step 1", "Step 2") }
        // The same for screen readers.
        val actions = compose.onNodeWithTag(TaskRowTags.handle(ids[0])).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnUiThread { actions.first { it.label == "Move down" }.action() }
        eventually { order() == listOf("Read chapter 4", "Step 3", "Step 2", "Step 1") }
    }

    @Test
    fun `search finds titles, notes, subtasks and tags`() {
        open()
        tap(TasksTags.SEARCH)
        await(SearchTags.FIELD)
        listOf("quarterly", "shared sheet", "Collect num", "#urgent").forEach { text ->
            compose.onNodeWithTag(SearchTags.FIELD).performTextReplacement(text)
            await(TaskRowTags.row(data.reportTask))
            compose.onNodeWithTag(SearchTags.FIELD).performTextReplacement("zzz")
            await(CommonTags.EMPTY_STATE)
        }
        compose.onNodeWithTag(SearchTags.FIELD).performTextReplacement("quarterly")
        tap(TaskRowTags.row(data.reportTask))
        await(TaskDetailTags.TITLE)
    }

    @Test
    fun `the editor saves every field`() {
        open({ DeepLink.Task(data.laundryTask) })
        await(TaskDetailTags.TITLE)
        compose.onNodeWithTag(TaskDetailTags.TITLE).performTextReplacement("Do all the laundry")
        eventually { task(data.laundryTask)!!.task.title == "Do all the laundry" }
        fun pick(row: String, option: String) {
            scrollIn(TaskDetailTags.LIST, row)
            tap(row)
            tap(option)
        }
        scrollIn(TaskDetailTags.LIST, TaskDetailTags.DUE)
        pick(TaskDetailTags.DUE, PickerTags.TOMORROW)
        eventually { task(data.laundryTask)!!.task.dueDate == today.plusDays(1) }
        pick(TaskDetailTags.TIME, CommonTags.CONFIRM)
        eventually { task(data.laundryTask)!!.task.startMinute == 11 * 60 }
        pick(TaskDetailTags.DURATION, CommonTags.CONFIRM)
        eventually { task(data.laundryTask)!!.task.durationMinutes == 30 }
        pick(TaskDetailTags.PROJECT, PickerTags.project(data.workProject))
        eventually { task(data.laundryTask)!!.project.id == data.workProject }
        pick(TaskDetailTags.LENGTH, CommonTags.CONFIRM)
        eventually { task(data.laundryTask)!!.task.pomodoroMinutes == 25 }
        scrollIn(TaskDetailTags.LIST, TaskDetailTags.PRIORITY)
        compose.onNodeWithText("High").performClick()
        eventually { task(data.laundryTask)!!.task.priority == Priority.HIGH }
        scrollIn(TaskDetailTags.LIST, TaskDetailTags.NOTE)
        compose.onNodeWithTag(TaskDetailTags.NOTE).performTextInput("Whites first\nthen colours")
        eventually { task(data.laundryTask)!!.task.note == "Whites first\nthen colours" }
    }

    @Test
    fun `repeats can be set to chosen weekdays and an interval`() {
        open({ DeepLink.Task(data.reportTask) })
        scrollIn(TaskDetailTags.LIST, TaskDetailTags.REPEAT)
        tap(TaskDetailTags.REPEAT)
        compose.onNodeWithText("Every week").performClick()
        tap(PickerTags.weekday(java.time.DayOfWeek.MONDAY))
        tap(PickerTags.weekday(java.time.DayOfWeek.THURSDAY))
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Increase Every")).performClick()
        compose.onNodeWithTag(PickerTags.APPLY).performScrollTo().performClick()
        eventually { task(data.reportTask)!!.task.recurrence != null }
        val rule = task(data.reportTask)!!.task.recurrence!!
        assertEquals(RecurrenceUnit.WEEK, rule.unit)
        assertEquals(2, rule.interval)
        assertEquals(listOf(java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.THURSDAY), rule.weekdays.days)
        awaitText("Every 2 weeks on Mon, Thu")
    }

    @Test
    fun `a new reminder explains the permission before Android asks`() {
        open({ DeepLink.Task(data.reportTask) }) { container.tasks.reschedule(setOf(data.reportTask), container.time.today().plusDays(2)) }
        scrollIn(TaskDetailTags.LIST, TaskDetailTags.REMINDER)
        tap(TaskDetailTags.REMINDER)
        tap(TaskDetailTags.reminderPreset(ReminderPreset.MORNING))
        eventually { task(data.reportTask)!!.reminders.size == 1 }
        assertEquals(today.plusDays(2).atTime(9, 0), task(data.reportTask)!!.reminders.single().remindAt)
        awaitText(container.context.getString(app.focustasks.R.string.permission_notifications_why))
        tap(CommonTags.DISMISS)
        await(REMINDER_WARNING_TAG)
    }

    @Test
    fun `subtasks are added, renamed and deleted in the editor`() {
        open({ DeepLink.Task(data.laundryTask) })
        scrollIn(TaskDetailTags.LIST, TaskDetailTags.NEW_SUBTASK)
        compose.onNodeWithTag(TaskDetailTags.NEW_SUBTASK).performTextInput("Sort")
        compose.onNodeWithTag(TaskDetailTags.NEW_SUBTASK).performImeAction()
        eventually { task(data.laundryTask)!!.subtasks.size == 1 }
        val id = task(data.laundryTask)!!.subtasks.single().id
        await(TaskDetailTags.subtaskTitle(id))
        compose.onNodeWithTag(TaskDetailTags.subtaskTitle(id)).performTextReplacement("Sort by colour")
        eventually { task(data.laundryTask)!!.subtasks.single().title == "Sort by colour" }
        tap(TaskRowTags.subtaskCheck(id))
        eventually { task(data.laundryTask)!!.completedSubtasks == 1 }
        tap(TaskDetailTags.subtaskDelete(id))
        eventually { task(data.laundryTask)!!.subtasks.isEmpty() }
    }

    @Test
    fun `deleting from the editor goes back and offers undo`() {
        open({ DeepLink.Task(data.laundryTask) })
        tap(TaskDetailTags.MENU)
        tap(TaskDetailTags.DELETE)
        eventually { task(data.laundryTask) == null }
        await(TasksTags.HOME)
        compose.onNodeWithText("Undo").performClick()
        eventually { task(data.laundryTask) != null }
    }

    @Test
    fun `a project is created in a folder, edited, archived and restored`() {
        open()
        tap(TasksTags.MENU)
        tap(TasksTags.NEW_PROJECT)
        await(EditorTags.NAME)
        compose.onNodeWithTag(EditorTags.NAME).performTextInput("Garden")
        compose.onNodeWithTag(EditorTags.FOLDER).performScrollTo()
        tap(EditorTags.FOLDER)
        tap(EditorTags.folder(data.folder))
        tap(EditorTags.SAVE)
        fun garden() = runBlocking { container.projects.observeAllProjects().first() }.firstOrNull { it.name.startsWith("Garden") }
        eventually { garden()?.folderId == data.folder }
        val scope = TaskScope.Project(garden()!!.id)
        scrollIn(TasksTags.HOME, TasksTags.list(scope))
        compose.onNodeWithTag(TasksTags.list(scope)).performTouchInput { longClick() }
        await(EditorTags.NAME)
        compose.onNodeWithTag(EditorTags.NAME).performTextReplacement("Garden and balcony")
        tap(EditorTags.SAVE)
        eventually { garden()!!.name == "Garden and balcony" }

        scrollIn(TasksTags.HOME, TasksTags.list(scope))
        compose.onNodeWithTag(TasksTags.list(scope)).performTouchInput { longClick() }
        await(EditorTags.ARCHIVE)
        compose.onNodeWithTag(EditorTags.ARCHIVE).performScrollTo()
        tap(EditorTags.ARCHIVE)
        eventually { garden()!!.status == ProjectStatus.ARCHIVED }
        tap(TasksTags.MENU)
        tap(TasksTags.ARCHIVED)
        tap(restoreTag(garden()!!.id))
        eventually { garden()!!.status == ProjectStatus.ACTIVE }
    }

    @Test
    fun `deleting a project keeps or deletes its tasks`() {
        open()
        fun delete(project: Long, contents: String) {
            compose.runOnUiThread { controller.navigate(app.focustasks.core.nav.ProjectEditorDest(project)) }
            await(EditorTags.DELETE)
            compose.onNodeWithTag(EditorTags.DELETE).performScrollTo()
            tap(EditorTags.DELETE)
            tap(contents)
            tap(CommonTags.CONFIRM)
            eventually { runBlocking { container.projects.getProject(project) } == null }
        }
        delete(data.homeProject, EditorTags.KEEP_CONTENTS)
        assertTrue(task(data.laundryTask)!!.project.isInbox)
        delete(data.workProject, EditorTags.DELETE_CONTENTS)
        assertNull(task(data.reportTask))
    }

    @Test
    fun `folders are created, folded, recoloured and deleted with a choice`() {
        open()
        tap(TasksTags.MENU)
        tap(TasksTags.NEW_FOLDER)
        await(EditorTags.NAME)
        compose.onNodeWithTag(EditorTags.NAME).performTextInput("Family")
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Rose")).performClick()
        tap(EditorTags.SAVE)
        fun folder(name: String) = runBlocking { container.projects.observeFolders().first() }.firstOrNull { it.name == name }
        eventually { folder("Family") != null }
        assertEquals(app.focustasks.core.ui.theme.ProjectColor.ROSE.argb, folder("Family")!!.color)

        val work = TasksTags.list(TaskScope.Project(data.workProject))
        scrollIn(TasksTags.HOME, work)
        scrollIn(TasksTags.HOME, TasksTags.collapse(data.folder))
        tap(TasksTags.collapse(data.folder))
        eventually { folder("Studio")!!.collapsed }
        awaitGone(work)

        compose.runOnUiThread { controller.navigate(app.focustasks.core.nav.FolderEditorDest(data.folder)) }
        await(EditorTags.DELETE)
        compose.onNodeWithTag(EditorTags.DELETE).performScrollTo()
        tap(EditorTags.DELETE)
        tap(EditorTags.KEEP_CONTENTS)
        tap(CommonTags.CONFIRM)
        eventually { folder("Studio") == null }
        assertNotNull(runBlocking { container.projects.getProject(data.workProject) })
    }

    @Test
    fun `projects and folders are reordered`() {
        open {
            container.projects.createProject("Zoo", 0)
            container.projects.createFolder("Attic", 0)
        }
        tap(TasksTags.MENU)
        tap(TasksTags.REORDER)
        val handle = TasksTags.handle("project:${data.homeProject}")
        await(handle)
        val actions = compose.onNodeWithTag(handle).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnUiThread { actions.first { it.label == "Move down" }.action() }
        eventually {
            runBlocking { container.projects.observeProjects().first() }.map { it.name }.filter { it == "Home" || it == "Zoo" } == listOf("Zoo", "Home")
        }
        val folder = TasksTags.handle("folder:${data.folder}")
        val folderActions = compose.onNodeWithTag(folder).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnUiThread { folderActions.first { it.label == "Move down" }.action() }
        eventually { runBlocking { container.projects.observeFolders().first() }.map { it.name } == listOf("Attic", "Studio") }
        tap(TasksTags.REORDER_DONE)
        await(TasksTags.HOME)
    }

    @Test
    fun `tags are created, renamed, opened and deleted`() {
        open()
        tap(TasksTags.MENU)
        tap(TasksTags.MANAGE_TAGS)
        tap(TagsTags.ADD)
        compose.onNodeWithTag(TagsTags.NAME).performTextInput("#calls")
        tap(CommonTags.CONFIRM)
        fun names() = runBlocking { container.tags.observeTags().first() }.map { it.name }.toSet()
        eventually { names() == setOf("urgent", "calls") }
        tap(TagsTags.edit(data.urgentTag))
        compose.onNodeWithTag(TagsTags.NAME).performTextReplacement("calls")
        compose.onNodeWithText("You already have this tag").assertExists()
        compose.onNodeWithTag(TagsTags.NAME).performTextReplacement("now")
        tap(CommonTags.CONFIRM)
        eventually { names() == setOf("now", "calls") }
        tap(TagsTags.row(data.urgentTag))
        await(TaskRowTags.row(data.reportTask))
        tap(CommonTags.BACK)
        tap(TagsTags.delete(data.urgentTag))
        tap(CommonTags.CONFIRM)
        eventually { names() == setOf("calls") }
        assertNotNull(task(data.reportTask))
    }

    @Test
    fun `every list opens from the overview, except hidden ones`() {
        open { container.settings.update { it.copy(tasks = it.tasks.copy(hiddenSmartLists = setOf(SmartList.SOMEDAY))) } }
        await(TasksTags.HOME)
        (SmartList.entries - SmartList.SOMEDAY).forEach { list ->
            scrollIn(TasksTags.HOME, TasksTags.list(smart(list)))
            tap(TasksTags.list(smart(list)))
            await(CommonTags.BACK)
            tap(CommonTags.BACK)
            await(TasksTags.HOME)
        }
        assertFalse(exists(TasksTags.list(smart(SmartList.SOMEDAY))))
    }

    @Test
    fun `completed tasks are grouped by day and older ones load on request`() {
        lateinit var ids: List<Long>
        open {
            ids = listOf("New", "Old").map { container.tasks.create(NewTask(it)) }
            container.tasks.setCompleted(setOf(ids[1]), true)
            testContainer.clock.advance(java.time.Duration.ofDays(60))
            container.tasks.setCompleted(setOf(ids[0]), true)
        }
        scrollIn(TasksTags.HOME, TasksTags.list(smart(SmartList.COMPLETED)))
        tap(TasksTags.list(smart(SmartList.COMPLETED)))
        await(TaskListTags.group("day:${today}"))
        assertFalse(exists(TaskRowTags.row(ids[1])))
        tap(TaskListTags.OLDER)
        await(TaskRowTags.row(ids[1]))
        await(TaskListTags.group("day:${today.minusDays(60)}"))
        tap(TaskRowTags.check(ids[1]))
        eventually { !task(ids[1])!!.task.isCompleted }
        awaitGone(TaskRowTags.row(ids[1]))
    }

    @Test
    fun `wide windows show the list beside the overview`() {
        open(variant = ScreenVariant.TabletLight)
        await(TasksTags.HOME)
        await(TaskListTags.LIST)
        tap(TasksTags.list(TaskScope.Project(data.homeProject)))
        await(TaskRowTags.row(data.laundryTask))
        assertTrue(exists(TasksTags.HOME))
        val left = compose.onNodeWithTag(TaskListTags.LIST).getUnclippedBoundsInRoot().left
        assertTrue(left > 300.dp)
    }

    @Test
    fun `the calendar selects days, adds to them and changes its mode`() {
        open { container.tasks.update(data.reportTask) { it.copy(startMinute = 9 * 60 + 30) } }
        tap(TopLevel.CALENDAR.testTag)
        await(TaskRowTags.row(data.reportTask))
        val day = today.plusDays(6)
        tap(CalendarTags.day(day))
        awaitGone(TaskRowTags.row(data.reportTask))
        tap(TaskListTags.ADD)
        await(QuickAddTags.TITLE)
        compose.onNodeWithTag(QuickAddTags.TITLE).performTextInput("Haircut")
        tap(QuickAddTags.SAVE)
        tap(QuickAddTags.SCRIM)
        eventually { find("Haircut")?.task?.dueDate == day }
        await(TaskRowTags.row(find("Haircut")!!.task.id))
        tap(CalendarTags.NEXT)
        awaitText("February")
        tap(CalendarTags.TODAY)
        awaitText("January")
        compose.onNodeWithText("Day").performClick()
        scrollIn(CalendarTags.LIST, CalendarTags.TIMELINE)
        await(CalendarTags.block(data.reportTask))
        assertTrue("three sessions beside it", (1L..3L).all { exists(CalendarTags.session(it)) })
        tap(CalendarTags.block(data.reportTask))
        await(TaskDetailTags.TITLE)
    }

    @Test
    fun `task settings shape new tasks`() {
        open()
        tap(TasksTags.MENU)
        tap(TasksTags.SETTINGS)
        compose.onNodeWithText("Medium").performClick()
        tap(TaskSettingsTags.SUBTASKS)
        eventually { container.settings.settings.value.tasks.let { it.defaultPriority == Priority.MEDIUM && it.showSubtasksInLists } }
        tap(CommonTags.BACK)
        tap(TaskListTags.ADD)
        await(QuickAddTags.TITLE)
        compose.onNodeWithTag(QuickAddTags.TITLE).performTextInput("Buy stamps")
        tap(QuickAddTags.SAVE)
        eventually { find("Buy stamps")?.task?.priority == Priority.MEDIUM }
    }
}
