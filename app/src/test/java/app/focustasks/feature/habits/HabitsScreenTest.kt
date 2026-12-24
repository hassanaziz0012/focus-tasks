package app.focustasks.feature.habits

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import android.os.Looper
import app.focustasks.core.nav.HabitDetailDest
import app.focustasks.core.nav.HabitEditorDest
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.core.ui.theme.ProjectColor
import app.focustasks.data.Weekdays
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitFocusLink
import app.focustasks.data.db.HabitSchedule
import app.focustasks.data.repo.NewTask
import app.focustasks.domain.tasks.RecurrenceRule
import app.focustasks.domain.tasks.RecurrenceUnit
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import org.robolectric.Shadows.shadowOf
import java.time.DayOfWeek
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class HabitsScreenTest : ScreenTest() {
    private val today get() = container.time.today()

    private fun add(
        name: String,
        icon: String,
        color: ProjectColor,
        target: Int = 1,
        unit: String = "",
        schedule: HabitSchedule = HabitSchedule.DAILY,
        weekdays: Weekdays = Weekdays.All,
        link: HabitFocusLink = HabitFocusLink.NONE,
        done: List<Long> = emptyList(),
        partial: Int = 0,
    ): Long = runBlocking {
        val id = container.habits.save(
            HabitEntity(
                name = name, icon = icon, color = color.argb, targetCount = target, unit = unit, schedule = schedule,
                weekdays = weekdays, focusLink = link, startDate = today.minusDays(90), createdAt = container.time.nowMillis(),
            ),
            emptyList(),
        )
        done.forEach { back -> container.habits.updateCheckIn(id, today.minusDays(back)) { it.copy(count = target) } }
        if (partial > 0) container.habits.updateCheckIn(id, today) { it.copy(count = partial) }
        id
    }

    private fun seed(): Long {
        val read = add("Read 20 pages", "menu_book", ProjectColor.IRIS, done = (0L..80L).filter { it % 9 != 7L })
        add("Drink water", "water_drop", ProjectColor.SKY, target = 8, unit = "glasses", done = listOf(1, 2, 3, 5), partial = 3)
        add("Deep work", "psychology", ProjectColor.CORAL, target = 60, unit = "min", link = HabitFocusLink.ANY, done = listOf(1, 2), partial = 25)
        add("Run", "directions_run", ProjectColor.FERN, schedule = HabitSchedule.TIMES_PER_WEEK, done = listOf(1, 5, 7, 9, 12))
        add("Plan next week", "target", ProjectColor.AMBER, schedule = HabitSchedule.WEEKDAYS, weekdays = Weekdays.of(DayOfWeek.SUNDAY), done = listOf(3, 10))
        runBlocking {
            container.tasks.create(NewTask("Stretch", dueDate = today, recurrence = RecurrenceRule(RecurrenceUnit.DAY)))
        }
        return read
    }

    private fun count(id: Long, back: Long = 0) = runBlocking {
        container.habitsModule.service.count(container.habits.getHabit(id)!!.habit, today.minusDays(back))
    }

    /** The database answers on its own threads, which the compose clock does not wait for. */
    private fun await(condition: () -> Boolean): Unit = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun awaitTag(tag: String) = await { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun awaitText(text: String) = await { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun scrollList(tag: String) = compose.onNodeWithTag(HabitTags.LIST).performScrollToNode(hasTestTag(tag))

    @Test
    fun checkInUndoAndOpenFromTheList() {
        val id = add("Meditate", "self_improvement", ProjectColor.TEAL)
        val navigator = RecordingNavigator()
        show { HabitsRoute(navigator) }
        awaitText("0 of 1 done today")
        compose.onNodeWithTag(HabitTags.check("Meditate")).performClick()
        awaitText("All done today")
        compose.onNodeWithTag(HabitTags.check("Meditate")).performClick()
        awaitText("0 of 1 done today")
        compose.onNodeWithTag(HabitTags.card("Meditate")).performClick()
        compose.onNodeWithTag(HabitTags.ADD).performClick()
        assertEquals(listOf(HabitDetailDest(id), HabitEditorDest()), navigator.visited)
    }

    @Test
    fun theTapOnTheButtonCounts() {
        val id = add("Water", "water_drop", ProjectColor.SKY, target = 3, unit = "glasses")
        show { HabitsRoute(RecordingNavigator()) }
        awaitTag(HabitTags.check("Water"))
        compose.onNodeWithContentDescription("Check in Water").performClick()
        await { count(id) == 1 }
        assertEquals(1, count(id))
    }

    @Test
    fun reorderingRestoringAndRepeatingTasks() {
        val first = add("First", "star", ProjectColor.FERN)
        val second = add("Second", "star", ProjectColor.FERN)
        val old = add("Old", "star", ProjectColor.FERN)
        runBlocking {
            container.habits.setArchived(old, true)
            container.tasks.create(NewTask("Stretch", dueDate = today, recurrence = RecurrenceRule(RecurrenceUnit.DAY)))
        }
        show { HabitsRoute(RecordingNavigator()) }
        awaitTag(HabitTags.REORDER)
        compose.onNodeWithTag(HabitTags.REORDER).performClick()
        compose.onNodeWithTag(HabitTags.up("Second")).performClick()
        await { runBlocking { container.habits.observeActive().first().first().habit.id == second } }
        assertEquals(listOf(second, first), runBlocking { container.habits.observeActive().first().map { it.habit.id } })
        compose.onNodeWithTag(HabitTags.REORDER).performClick()

        scrollList(HabitTags.task("Stretch"))
        compose.onNodeWithTag(HabitTags.task("Stretch")).performClick()
        scrollList(HabitTags.restore("Old"))
        compose.onNodeWithTag(HabitTags.restore("Old")).performClick()
        await { runBlocking { container.habits.observeActive().first().size == 3 } }
        runBlocking {
            assertEquals(3, container.habits.observeActive().first().size)
            assertEquals(1, container.tasks.observeCompletedCount(0, Long.MAX_VALUE).first())
        }
    }

    @Test
    fun detailEditsTodayAndAPastDayThenArchivesAndDeletes() {
        val id = add("Water", "water_drop", ProjectColor.SKY, target = 2, unit = "glasses")
        show { HabitDetailRoute(id, RecordingNavigator()) }
        awaitTag(HabitTags.MINUS)
        compose.onNodeWithTag(HabitTags.MINUS).assertIsNotEnabled()
        compose.onNodeWithTag(HabitTags.PLUS).performClick()
        await { count(id) == 1 }
        compose.onNodeWithTag(HabitTags.PLUS).performClick()
        awaitText("2 of 2 glasses")
        compose.onNodeWithTag(HabitTags.PLUS).assertIsNotEnabled()
        compose.onNodeWithTag(HabitTags.MINUS).assertIsEnabled()

        val yesterday = today.minusDays(1)
        compose.onNodeWithTag(HabitTags.DETAIL).performScrollToNode(hasTestTag(HabitTags.day(yesterday)))
        compose.onNodeWithTag(HabitTags.day(yesterday)).performClick()
        compose.onNodeWithContentDescription("Increase Water").performClick()
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()
        await { count(id, 1) == 1 }

        compose.onNodeWithTag(HabitTags.DETAIL).performScrollToNode(hasTestTag(HabitTags.ARCHIVE))
        compose.onNodeWithTag(HabitTags.ARCHIVE).performClick()
        await { runBlocking { container.habits.observeArchived().first().size == 1 } }
        compose.onNodeWithTag(HabitTags.DELETE).performClick()
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()
        await { runBlocking { container.habits.observeArchived().first().isEmpty() } }
    }

    @Test
    fun detailShowsStreaksAndStartsFocus() {
        val id = add("Deep work", "psychology", ProjectColor.CORAL, link = HabitFocusLink.ANY, done = listOf(0, 1, 2, 4))
        val navigator = RecordingNavigator()
        show { HabitDetailRoute(id, navigator) }
        awaitTag(HabitTags.START_FOCUS)
        compose.onNodeWithTag(HabitTags.START_FOCUS).performClick()
        await { navigator.visited.isNotEmpty() }
        assertEquals(true, container.focusController.state.value.isFocusing)
        assertEquals(listOf(TimerDest), navigator.visited)
        compose.onNodeWithTag(HabitTags.DETAIL).performScrollToNode(hasTestTag(HabitTags.STREAK))
        compose.onNodeWithTag(HabitTags.STREAK).assertTextContains("3 days")
    }

    @Test
    fun theEditorSavesANewHabit() {
        val navigator = RecordingNavigator()
        show { HabitEditorRoute(null, navigator) }
        compose.onNodeWithTag(HabitTags.SAVE).assertIsNotEnabled()
        compose.onNodeWithTag(HabitTags.NAME).performTextInput("Stretch")
        compose.onNodeWithText("Weekly").performScrollTo().performClick()
        compose.onNodeWithText("Count").performScrollTo().performClick()
        compose.onNodeWithText("Any focus").performScrollTo().performClick()
        compose.onNodeWithTag(HabitTags.SAVE).performClick()
        await { navigator.backCount == 1 }
        val saved = runBlocking { container.habits.observeActive().first().single().habit }
        assertEquals("Stretch", saved.name)
        assertEquals(HabitSchedule.TIMES_PER_WEEK, saved.schedule)
        assertEquals(8, saved.targetCount)
        assertEquals(HabitFocusLink.ANY, saved.focusLink)
    }

    @Test
    fun theEditorChangesAHabitInPlace() {
        val id = add("Read", "menu_book", ProjectColor.IRIS)
        val navigator = RecordingNavigator()
        show { HabitEditorRoute(id, navigator) }
        awaitText("Read")
        compose.onNodeWithTag(HabitTags.NAME).performTextInput("Daily ")
        compose.onNodeWithTag(HabitTags.SAVE).performClick()
        await { navigator.backCount == 1 }
        assertEquals(listOf("Daily Read"), runBlocking { container.habits.observeActive().first().map { it.habit.name } })
    }

    @Test
    fun screenshots() {
        seed()
        screenshot("habits_list", prepare = { awaitTag(HabitTags.PROGRESS) }) { HabitsRoute(RecordingNavigator()) }
    }

    @Test
    fun screenshotDetailAndEditor() {
        val read = seed()
        screenshot("habits_detail", prepare = { awaitTag(HabitTags.TOGGLE_TODAY) }) { HabitDetailRoute(read, RecordingNavigator()) }
        screenshot("habits_editor", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark, ScreenVariant.PhoneLargeText), prepare = { awaitText("Read 20 pages") }) {
            HabitEditorRoute(read, RecordingNavigator())
        }
    }

    @Test
    fun screenshotEmpty() = screenshot("habits_empty", listOf(ScreenVariant.PhoneLight), prepare = { awaitText("Start a small habit") }) {
        HabitsRoute(RecordingNavigator())
    }
}
