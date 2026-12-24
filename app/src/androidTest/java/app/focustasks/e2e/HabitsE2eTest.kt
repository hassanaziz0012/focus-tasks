package app.focustasks.e2e

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso.closeSoftKeyboard
import app.focustasks.core.nav.HabitsDest
import app.focustasks.core.nav.MoreDest
import app.focustasks.core.nav.TopLevel
import app.focustasks.feature.habits.HabitTags
import app.focustasks.feature.settings.MoreTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class HabitsE2eTest : E2eTest() {
    private fun await(condition: suspend () -> Boolean) = compose.waitUntil(10_000) { runBlocking { condition() } }

    private fun awaitText(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private suspend fun doneToday(): Int = container.habits
        .observeCheckIns(container.time.today(), container.time.today()).first().sumOf { it.count }

    @Test
    fun createCheckInAndUndoAHabit() {
        compose.onNodeWithTag(TopLevel.entries.first { it.dest == MoreDest }.testTag).performClick()
        waitForTag(MoreTags.entry(HabitsDest))
        compose.onNodeWithTag(MoreTags.entry(HabitsDest)).performClick()

        // With no habits yet, the empty screen offers to make one.
        awaitText("New habit")
        compose.onNodeWithText("New habit").performClick()
        waitForTag(HabitTags.NAME)
        compose.onNodeWithTag(HabitTags.NAME).performTextInput("Meditate")
        closeSoftKeyboard()
        compose.onNodeWithTag(HabitTags.SAVE).performClick()

        waitForTag(HabitTags.check("Meditate"))
        compose.onNodeWithTag(HabitTags.check("Meditate")).performClick()
        await { doneToday() == 1 }
        awaitText("All done today")

        compose.onNodeWithTag(HabitTags.card("Meditate")).performClick()
        waitForTag(HabitTags.TOGGLE_TODAY)
        compose.onNodeWithTag(HabitTags.DETAIL).performScrollToNode(hasTestTag(HabitTags.STREAK))
        awaitText("1 days")
        compose.onNodeWithTag(HabitTags.DETAIL).performScrollToNode(hasTestTag(HabitTags.TOGGLE_TODAY))
        compose.onNodeWithTag(HabitTags.TOGGLE_TODAY).performClick()
        await { doneToday() == 0 }
        runBlocking { assertEquals(1, container.habits.observeActive().first().size) }
    }
}
