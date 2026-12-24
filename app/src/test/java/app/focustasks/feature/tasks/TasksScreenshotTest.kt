package app.focustasks.feature.tasks

import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import app.focustasks.core.nav.AppShell
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.core.nav.TopLevel
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.domain.tasks.SmartList
import app.focustasks.domain.tasks.TaskScope
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

class TasksScreenshotTest : ScreenTest() {
    private lateinit var data: TaskSamples
    private val navigator = RecordingNavigator()
    private val few = listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark, ScreenVariant.PhoneLargeText)
    private val light = listOf(ScreenVariant.PhoneLight)

    @Before
    fun seed() = runBlocking { data = container.seedBusyWeek() }

    /** Room answers on its own thread, so the first content comes a moment after the first frame. */
    private fun await(tag: String) = compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun click(tag: String) {
        await(tag)
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    private fun scrollDetail(key: String) {
        await(TaskDetailTags.LIST)
        compose.onNodeWithTag(TaskDetailTags.LIST).performScrollToKey(key)
    }

    @Test
    fun home() = screenshot("tasks_home", prepare = { await(TasksTags.HOME) }) { AppShell(navController = rememberNavController()) }

    @Test
    fun today() = screenshot("tasks_today", prepare = { await(TaskListTags.LIST) }) { TaskListRoute(TaskScope.Smart(SmartList.TODAY).key, navigator) }

    @Test
    fun project() = screenshot("tasks_project", few, prepare = { click(TaskRowTags.expand(data.essay)) }) {
        TaskListRoute(TaskScope.Project(data.study).key, navigator)
    }

    @Test
    fun week() = screenshot("tasks_week", light, prepare = { await(TaskListTags.LIST) }) { TaskListRoute(TaskScope.Smart(SmartList.WEEK).key, navigator) }

    @Test
    fun selecting() = screenshot("tasks_selecting", few, prepare = {
        click(TaskListTags.MENU)
        click(TaskListTags.SELECT)
        click(TaskRowTags.row(data.essay))
    }) { TaskListRoute(TaskScope.Project(data.study).key, navigator) }

    @Test
    fun sort() = screenshot("tasks_sort", light, prepare = { click(TaskListTags.SORT) }) { TaskListRoute(TaskScope.Smart(SmartList.ALL).key, navigator) }

    @Test
    fun detail() = screenshot("tasks_detail", prepare = { await(TaskDetailTags.LIST) }) { TaskDetailRoute(data.essay, navigator) }

    @Test
    fun detailLower() = screenshot("tasks_detail_lower", few, prepare = { scrollDetail("note") }) {
        TaskDetailRoute(data.essay, navigator)
    }

    @Test
    fun repeat() = screenshot("tasks_repeat", light, prepare = {
        scrollDetail("when")
        click(TaskDetailTags.REPEAT)
        compose.onNodeWithText("Every week").performClick()
    }) { TaskDetailRoute(data.essay, navigator) }

    @Test
    fun reminders() = screenshot("tasks_reminders", light, prepare = {
        scrollDetail("when")
        click(TaskDetailTags.REMINDER)
    }) { TaskDetailRoute(data.essay, navigator) }

    @Test
    fun quickAdd() = screenshot("tasks_quick_add", few, prepare = { await(QuickAddTags.TITLE); compose.onNodeWithTag(QuickAddTags.TITLE).performTextInput("Order lab gloves") }) {
        AppShell(flowOf(DeepLink.QuickAdd(TaskScope.Smart(SmartList.TODAY).key)), rememberNavController())
    }

    @Test
    fun projectEditor() = screenshot("tasks_project_editor", few, prepare = { await(EditorTags.NAME) }) { ProjectEditorRoute(data.study, null, navigator) }

    @Test
    fun deleteProject() = screenshot("tasks_delete_project", light, prepare = {
        await(EditorTags.DELETE)
        compose.onNodeWithTag(EditorTags.DELETE).performScrollTo().performClick()
    }) { ProjectEditorRoute(data.study, null, navigator) }

    @Test
    fun tags() = screenshot("tasks_tags", light, prepare = { await(TagsTags.row(1)) }) { TagsRoute(navigator) }

    @Test
    fun search() = screenshot("tasks_search", light, prepare = { compose.onNodeWithTag(SearchTags.FIELD).performTextInput("chapter"); await(TaskRowTags.row(data.essay)) }) { TaskSearchRoute(navigator) }

    @Test
    fun calendarMonth() = screenshot("calendar_month", prepare = { click(TopLevel.CALENDAR.testTag); await(CalendarTags.LIST) }) { AppShell(navController = rememberNavController()) }

    @Test
    fun calendarDay() = screenshot("calendar_day", few, prepare = { await(CalendarTags.LIST); compose.onNodeWithText("Day").performClick() }) { CalendarRoute(navigator) }

    @Test
    fun settings() = screenshot("tasks_settings", light) { TaskSettingsRoute(navigator) }

    @Test
    fun empty() = screenshot("tasks_empty", light, prepare = { await(CommonTags.EMPTY_STATE) }) { TaskListRoute(TaskScope.Project(3).key, navigator) }
}
