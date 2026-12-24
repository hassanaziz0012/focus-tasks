package app.focustasks.core.nav

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.data.settings.OptionalFeature
import app.focustasks.feature.settings.MoreTags
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AppShellTest : ScreenTest() {
    private lateinit var controller: NavHostController

    private fun showShell(variant: ScreenVariant = ScreenVariant.PhoneLight, link: DeepLink? = null) = show(variant) {
        controller = rememberNavController()
        AppShell(deepLinks = if (link == null) flowOf() else flowOf(link), navController = controller)
    }

    @Test
    fun `every tab opens`() {
        showShell()
        TopLevel.entries.forEach { tab ->
            compose.onNodeWithTag(tab.testTag).performClick()
            compose.onNodeWithTag(tab.testTag).assertIsSelected()
        }
    }

    @Test
    fun `the rail replaces the bar on tablets and stays on sub-screens`() {
        showShell(ScreenVariant.TabletLight)
        compose.onNodeWithTag(TopLevel.MORE.testTag).performClick()
        compose.onNodeWithTag(MoreTags.entry(HabitsDest)).performClick()
        compose.onNodeWithTag(TopLevel.MORE.testTag).assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun `sub-screens hide the bar and go back`() {
        showShell()
        compose.onNodeWithTag(TopLevel.MORE.testTag).performClick()
        compose.onNodeWithTag(MoreTags.entry(HabitsDest)).performScrollTo().performClick()
        compose.onNodeWithTag(TopLevel.MORE.testTag).assertDoesNotExist()
        compose.onNodeWithTag(CommonTags.BACK).performClick()
        compose.onNodeWithTag(TopLevel.MORE.testTag).assertIsDisplayed()
    }

    @Test
    fun `hidden features lose their tab`() {
        runBlocking { container.settings.update { it.copy(general = it.general.copy(hiddenFeatures = setOf(OptionalFeature.REPORTS))) } }
        showShell()
        compose.onNodeWithTag(TopLevel.REPORTS.testTag).assertDoesNotExist()
        compose.onNodeWithTag(TopLevel.TIMER.testTag).assertIsDisplayed()
    }

    @Test
    fun `deep links open their screen on top of the start screen`() {
        showShell(link = DeepLink.Task(7))
        compose.onNodeWithText("Task").assertExists()
        compose.onNodeWithTag(CommonTags.BACK).performClick()
        compose.onNodeWithTag(TopLevel.TASKS.testTag).assertIsSelected()
    }

    /** Catches a destination without a screen, and one whose arguments cannot be read back. */
    @Test
    fun `every destination has a screen`() {
        showShell()
        val all = listOf(
            TaskListDest("smart:TODAY"), TaskDetailDest(1), TaskSearchDest, QuickAddDest(), QuickAddDest("project:1", "2026-01-14"),
            ProjectEditorDest(), ProjectEditorDest(1), FolderEditorDest(), TagsDest, ArchivedProjectsDest,
            FullScreenTimerDest, TimerSettingsDest, SoundSettingsDest, AmbientSoundDest, StrictSettingsDest, StrictAppsDest,
            ForestDest, SpeciesDest, RewardLogDest, AchievementsDest, HabitsDest, HabitDetailDest(1), HabitEditorDest(),
            FocusRecordsDest, RecordEditorDest(), GoalsDest, GeneralSettingsDest, AppearanceDest, NotificationSettingsDest,
            PermissionsDest, AboutDest, LicensesDest, BackupDest, UpdatesDest,
        )
        val navigator = NavControllerNavigator(controller)
        all.forEach { dest ->
            compose.runOnUiThread { navigator.navigate(dest) }
            compose.waitForIdle()
            compose.runOnUiThread { navigator.back() }
            compose.waitForIdle()
            assertEquals(null, controller.previousBackStackEntry)
        }
    }
}
