package app.focustasks.feature.reports

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.focustasks.core.nav.FocusRecordsDest
import app.focustasks.core.nav.GoalsDest
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.data.db.FocusSessionEntity
import app.focustasks.data.db.GoalMetric
import app.focustasks.data.db.GoalPeriod
import app.focustasks.data.settings.ReportPeriod
import app.focustasks.domain.timer.FocusLink
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import app.focustasks.testing.TestData
import app.focustasks.testing.seedTestData
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

private const val MINUTE = 60_000L

class ReportsScreenTest : ScreenTest() {
    private val navigator = RecordingNavigator()

    /** Other tests must not inherit this test's folders. */
    @After
    fun cleanUp() = forgetFileProviderPaths()

    /** The seed plus a few weeks of history. */
    private fun seed(): TestData = runBlocking {
        val data = container.seedTestData()
        val today = container.time.today()
        (1..40).forEach { ago ->
            if (ago % 6 == 0) return@forEach
            val day = container.time.startOfDay(today.minusDays(ago.toLong()))
            repeat(1 + ago * 7 % 5) { i ->
                val start = day + (8 + i * 2 + ago % 3) * 60 * MINUTE
                val length = (25 + i * 10) * MINUTE
                container.sessions.record(
                    FocusSessionEntity(startAt = start, endAt = start + length, focusedMillis = length, createdAt = start),
                    FocusLink(taskId = if ((ago + i) % 3 == 0) data.laundryTask else data.reportTask),
                )
            }
        }
        container.tasks.setCompleted(setOf(data.laundryTask), true)
        container.goals.setGoal(GoalMetric.FOCUS_MINUTES, GoalPeriod.DAY, 120)
        data
    }

    private fun showRoute(period: ReportPeriod = ReportPeriod.WEEK, variant: ScreenVariant = ScreenVariant.PhoneLight) {
        runBlocking { container.settings.update { it.copy(reports = it.reports.copy(lastPeriod = period)) } }
        show(variant) { ReportsRoute(navigator) }
        awaitList()
    }

    private fun awaitList() = compose.awaitTag(ReportsTags.LIST)

    private fun scrollTo(tag: String) = compose.onNodeWithTag(ReportsTags.LIST).performScrollToNode(hasTestTag(tag))

    @Test
    fun movesThroughPeriods() {
        seed()
        showRoute()
        compose.onNodeWithTag(ReportsTags.RANGE).assertTextEquals("Jan 11 – Jan 17")
        compose.onNodeWithTag(ReportsTags.NEXT).assertIsNotEnabled()
        compose.onNodeWithTag(ReportsTags.PREVIOUS).performClick()
        compose.onNodeWithTag(ReportsTags.RANGE).assertTextEquals("Jan 4 – Jan 10")
        compose.onNodeWithTag(ReportsTags.NEXT).performClick()
        compose.onNodeWithTag(ReportsTags.RANGE).assertTextEquals("Jan 11 – Jan 17")

        compose.onNodeWithText("Day").performClick()
        compose.onNodeWithTag(ReportsTags.RANGE).assertTextEquals("Today")
        compose.onNodeWithText("Month").performClick()
        compose.onNodeWithTag(ReportsTags.RANGE).assertTextEquals("January 2026")
        scrollTo(ReportsTags.CALENDAR)
        compose.onNodeWithTag(ReportsTags.day(container.time.today().minusDays(1))).performClick()
        assertEquals(ReportPeriod.DAY, container.settings.settings.value.reports.lastPeriod)
        compose.onNodeWithText("Year").performClick()
        compose.onNodeWithTag(ReportsTags.RANGE).assertTextEquals("2026")
        compose.onNodeWithText("Range").performClick()
        compose.onNodeWithTag(ReportsTags.CUSTOM_FROM).assertIsDisplayed()
    }

    @Test
    fun filtersByProject() {
        val data = seed()
        showRoute()
        compose.onNodeWithTag(ReportsTags.FILTER).performClick()
        compose.onNodeWithTag(ReportsTags.filterProject(data.homeProject)).performClick()
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()
        compose.onNodeWithText("Showing only Home").assertIsDisplayed()
        scrollTo(ReportsTags.TASKS)
        compose.onNodeWithText("Do the laundry", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Write the quarterly report").assertDoesNotExist()
    }

    @Test
    fun actionsOpenRecordsGoalsAndShare() {
        seed()
        var activity: android.app.Activity? = null
        show {
            activity = androidx.activity.compose.LocalActivity.current
            ReportsRoute(navigator)
        }
        compose.awaitTag(ReportsTags.LIST)
        compose.onNodeWithTag(ReportsTags.RECORDS).performClick()
        compose.onNodeWithTag(ReportsTags.GOALS).performClick()
        assertEquals(listOf(FocusRecordsDest, GoalsDest), navigator.visited)

        forgetFileProviderPaths()
        compose.onNodeWithTag(ReportsTags.SHARE).performClick()
        compose.waitUntil(10_000) { org.robolectric.Shadows.shadowOf(activity).peekNextStartedActivity() != null }
        val chooser = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("image/png", send.type)
        assertEquals("content", send.clipData!!.getItemAt(0).uri.scheme)
    }

    @Test
    fun emptyReport() {
        showRoute()
        scrollTo(ReportsTags.PROJECTS)
        compose.onAllNodesWithText("No focus time in this period yet.")[0].assertIsDisplayed()
    }

    @Test
    fun screenshots() {
        seed()
        screenshot("reports_week", prepare = ::awaitList) { ReportsRoute(navigator) }
        // The lower cards, and the other periods.
        listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark).forEach { variant ->
            listOf(
                "reports_trend" to (ReportPeriod.WEEK to ReportsTags.TREND),
                "reports_donut" to (ReportPeriod.WEEK to ReportsTags.PROJECTS),
                "reports_gantt" to (ReportPeriod.WEEK to ReportsTags.TIMELINE),
                "reports_day_gantt" to (ReportPeriod.DAY to ReportsTags.TIMELINE),
                "reports_calendar" to (ReportPeriod.MONTH to ReportsTags.CALENDAR),
            ).forEach { (name, target) ->
                runBlocking { container.settings.update { it.copy(reports = it.reports.copy(lastPeriod = target.first)) } }
                screenshot(name, listOf(variant), prepare = { awaitList(); scrollTo(target.second) }) { ReportsRoute(navigator) }
            }
        }
        runBlocking { container.settings.update { it.copy(reports = it.reports.copy(lastPeriod = ReportPeriod.YEAR)) } }
        screenshot("reports_year_font200", listOf(ScreenVariant.PhoneLargeText), prepare = { awaitList(); scrollTo(ReportsTags.TREND) }) {
            ReportsRoute(navigator)
        }
    }
}
