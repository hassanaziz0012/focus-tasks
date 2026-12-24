package app.focustasks.e2e

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import app.focustasks.core.nav.TopLevel
import app.focustasks.feature.reports.EditorTags
import app.focustasks.feature.reports.GoalsTags
import app.focustasks.feature.reports.RecordsTags
import app.focustasks.feature.reports.ReportsTags
import app.focustasks.testing.TestData
import app.focustasks.testing.seedTestData
import kotlinx.coroutines.runBlocking
import org.junit.Test

class ReportsE2eTest : E2eTest() {
    private lateinit var data: TestData

    override suspend fun prepare() {
        data = container.seedTestData()
    }

    private fun openReports() {
        compose.onNodeWithTag(TopLevel.REPORTS.testTag).performClick()
        waitForTag(ReportsTags.LIST)
    }

    private fun records() = runBlocking { container.sessions.getAll() }

    @Test
    fun reportsShowTheSeededWork() {
        openReports()
        compose.onNodeWithText("Year").performClick()
        compose.onNodeWithTag(ReportsTags.LIST).performScrollToNode(hasTestTag(ReportsTags.PROJECTS))
        waitForTag(ReportsTags.PROJECTS)
        compose.onNodeWithTag(ReportsTags.LIST).performScrollToNode(hasTestTag(ReportsTags.TASKS))
        waitForTag(ReportsTags.TASKS)
    }

    @Test
    fun addARecordByHand() {
        val before = records().size
        openReports()
        compose.onNodeWithTag(ReportsTags.RECORDS).performClick()
        waitForTag(RecordsTags.ADD)
        compose.onNodeWithTag(RecordsTags.ADD).performClick()
        waitForTag(EditorTags.TASK)
        compose.onNodeWithTag(EditorTags.TASK).performClick()
        waitForTag(EditorTags.option(data.laundryTask))
        compose.onNodeWithTag(EditorTags.option(data.laundryTask)).performClick()
        compose.onNodeWithTag(EditorTags.SAVE).performScrollTo().performClick()
        compose.waitUntil(15_000) { records().size == before + 1 }
        waitForTag(RecordsTags.row(records().single { it.manual }.id))
    }

    @Test
    fun setADailyGoal() {
        openReports()
        compose.onNodeWithTag(ReportsTags.GOALS).performClick()
        waitForTag(GoalsTags.CALENDAR)
        compose.onNodeWithTag(GoalsTags.CALENDAR).performScrollTo()
    }
}
