package app.focustasks.feature.reports

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.repo.goalOn
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.seedTestData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test

class GoalsScreenTest : ScreenTest() {
    private fun target(metric: GoalMetric) = runBlocking {
        container.goals.observeGoals().first().goalOn(container.time.today(), metric, GoalPeriod.DAY)
    }

    private fun open() {
        show { GoalsRoute(RecordingNavigator()) }
        compose.awaitTag(GoalsTags.CALENDAR)
    }

    @Test
    fun setsGoalsAndMarksMetDays() {
        runBlocking { container.seedTestData() }
        open()
        compose.onNodeWithTag(GoalsTags.goal(GoalMetric.FOCUS_MINUTES, GoalPeriod.DAY)).performScrollTo().performClick()
        compose.onNodeWithText("1 h", substring = false).assertDoesNotExist()
        compose.onNodeWithText("60 min").performClick()
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()
        waitFor { target(GoalMetric.FOCUS_MINUTES) == 60 }

        compose.onNodeWithContentDescription("Increase Daily pomodoros").performScrollTo().performClick()
        waitFor { target(GoalMetric.POMODOROS) == 1 }

        compose.onNodeWithTag(GoalsTags.day(container.time.today())).performScrollTo().performClick()
        compose.awaitTag(GoalsTags.SELECTED)
        compose.onNodeWithTag(GoalsTags.SELECTED).assertIsDisplayed()
        compose.onNodeWithContentDescription("Goal met", substring = true).assertExists()
    }

    @Test
    fun screenshots() {
        runBlocking {
            container.seedTestData()
            val today = container.time.today()
            container.database.openHelper.writableDatabase.execSQL(
                "INSERT INTO goals (metric, period, target, effectiveFrom, createdAt) VALUES ('FOCUS_MINUTES', 'DAY', 60, '${today.minusDays(20)}', 0)",
            )
            listOf(1L, 2L, 3L, 6L, 8L, 9L).forEach { ago ->
                val start = container.time.startOfDay(today.minusDays(ago)) + 9 * 3_600_000
                val length = (if (ago == 6L) 30 else 75) * 60_000L
                container.sessions.record(
                    app.focustasks.data.db.FocusSessionEntity(startAt = start, endAt = start + length, focusedMillis = length, createdAt = start),
                    app.focustasks.domain.timer.FocusLink.None,
                )
            }
        }
        screenshot("reports_goals", prepare = { compose.awaitTag(GoalsTags.CALENDAR) }) { GoalsRoute(RecordingNavigator()) }
    }
}
