package app.focustasks.integration

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import app.focustasks.core.nav.AboutDest
import app.focustasks.core.nav.AchievementsDest
import app.focustasks.core.nav.AmbientSoundDest
import app.focustasks.core.nav.AppShell
import app.focustasks.core.nav.AppearanceDest
import app.focustasks.core.nav.ArchivedProjectsDest
import app.focustasks.core.nav.BackupDest
import app.focustasks.core.nav.CalendarDest
import app.focustasks.core.nav.Dest
import app.focustasks.core.nav.FocusRecordsDest
import app.focustasks.core.nav.FolderEditorDest
import app.focustasks.core.nav.ForestDest
import app.focustasks.core.nav.FullScreenTimerDest
import app.focustasks.core.nav.GeneralSettingsDest
import app.focustasks.core.nav.GoalsDest
import app.focustasks.core.nav.HabitDetailDest
import app.focustasks.core.nav.HabitEditorDest
import app.focustasks.core.nav.HabitsDest
import app.focustasks.core.nav.LicensesDest
import app.focustasks.core.nav.MoreDest
import app.focustasks.core.nav.NavControllerNavigator
import app.focustasks.core.nav.NotificationSettingsDest
import app.focustasks.core.nav.PermissionsDest
import app.focustasks.core.nav.ProjectEditorDest
import app.focustasks.core.nav.QuickAddDest
import app.focustasks.core.nav.RecordEditorDest
import app.focustasks.core.nav.ReportsDest
import app.focustasks.core.nav.RewardLogDest
import app.focustasks.core.nav.SoundSettingsDest
import app.focustasks.core.nav.SpeciesDest
import app.focustasks.core.nav.StrictAppsDest
import app.focustasks.core.nav.StrictSettingsDest
import app.focustasks.core.nav.TagsDest
import app.focustasks.core.nav.TaskDetailDest
import app.focustasks.core.nav.TaskListDest
import app.focustasks.core.nav.TaskSearchDest
import app.focustasks.core.nav.TaskSettingsDest
import app.focustasks.core.nav.TasksDest
import app.focustasks.core.nav.TimerDest
import app.focustasks.core.nav.TimerSettingsDest
import app.focustasks.core.nav.UpdatesDest
import app.focustasks.data.db.HabitEntity
import app.focustasks.domain.timer.FocusLink
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import app.focustasks.testing.TestContainer
import app.focustasks.testing.TestData
import app.focustasks.testing.seedTestData
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.robolectric.shadows.ShadowLooper

/**
 * Walks through the app's screens and looks at what TalkBack and large text make of them: everything that can be tapped has a
 * name and is big enough, and no text is cut off at 200%.
 */
class AccessibilityTest : ScreenTest() {
    private lateinit var controller: NavHostController
    private lateinit var data: TestData
    private val problems = sortedSetOf<String>()

    override fun createContainer() = TestContainer(fakeTimer = false)

    @Before
    fun seed() {
        runBlocking {
            data = container.seedTestData()
            container.habits.save(HabitEntity(name = "Meditate", color = 0xFF336699.toInt(), startDate = container.time.today().minusDays(9), createdAt = 0), listOf(480))
            container.rewardsModule.engine.onFocusKept("a", 25 * 60_000, true, "Write", container.time.nowMillis())
        }
    }

    private fun screens(): List<Dest> = listOf(
        TasksDest, CalendarDest, TimerDest, ReportsDest, MoreDest, TaskListDest("smart:TODAY"), TaskListDest("project:${data.workProject}"),
        TaskDetailDest(data.reportTask), TaskSearchDest, QuickAddDest(), ProjectEditorDest(data.workProject), FolderEditorDest(data.folder),
        TagsDest, ArchivedProjectsDest, TaskSettingsDest, FullScreenTimerDest, TimerSettingsDest, SoundSettingsDest, AmbientSoundDest,
        StrictSettingsDest, StrictAppsDest, ForestDest, SpeciesDest, RewardLogDest, AchievementsDest, HabitsDest, HabitDetailDest(1),
        HabitEditorDest(1), FocusRecordsDest, RecordEditorDest(), GoalsDest, GeneralSettingsDest, AppearanceDest,
        NotificationSettingsDest, PermissionsDest, AboutDest, LicensesDest, BackupDest, UpdatesDest,
    )

    private fun visitAll(variant: ScreenVariant, check: (String) -> Unit) {
        show(variant) {
            controller = rememberNavController()
            AppShell(navController = controller)
        }
        val navigator = NavControllerNavigator(controller)
        screens().forEach { dest ->
            compose.runOnUiThread { navigator.navigate(dest) }
            // Room answers on its own threads.
            repeat(8) {
                Thread.sleep(15)
                ShadowLooper.idleMainLooper()
                compose.waitForIdle()
            }
            check(dest.toString().substringBefore("Dest"))
            compose.runOnUiThread { if (controller.previousBackStackEntry != null) navigator.back() }
            compose.waitForIdle()
        }
    }

    private fun SemanticsNode.words(): List<String> =
        config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            listOfNotNull(config.getOrNull(SemanticsProperties.EditableText)?.let { "field ${it.text}" })

    private fun SemanticsNode.name() = config.getOrNull(SemanticsProperties.TestTag) ?: words().joinToString(" ").ifEmpty { "node at $boundsInRoot" }

    private fun checkTargets(screen: String) {
        val density = org.robolectric.RuntimeEnvironment.getApplication().resources.displayMetrics.density
        compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { node ->
            if (node.words().none { it.isNotBlank() } && node.config.getOrNull(SemanticsProperties.StateDescription) == null) {
                problems += "$screen: nothing to read out for ${node.name()}"
            }
            // Half scrolled away does not count.
            val whole = node.boundsInRoot.width >= node.size.width - 1 && node.boundsInRoot.height >= node.size.height - 1
            val touch = node.touchBoundsInRoot
            if (whole && (touch.width < 47.5f * density || touch.height < 47.5f * density)) {
                problems += "$screen: ${node.name()} is only ${(touch.width / density).toInt()} x ${(touch.height / density).toInt()} dp"
            }
        }
    }

    /** `hasVisualOverflow` also reports letters that lean out by a pixel. */
    private fun TextLayoutResult.cutsText() = multiParagraph.didExceedMaxLines || (0 until lineCount).any(::isLineEllipsized) ||
        multiParagraph.height > size.height + 3 || (0 until lineCount).any { getLineRight(it) - getLineLeft(it) > size.width + 3 }

    private fun checkTexts(screen: String) {
        compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes().forEach { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                compose.runOnUiThread { node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts) }
                val layout = layouts.firstOrNull() ?: return@forEach
                if (layout.cutsText()) {
                    problems += "$screen: \"${layout.layoutInput.text}\" does not fit (${layout.lineCount} lines, ${layout.size})"
                }
                fun SemanticsNode.scrolls(): Boolean = config.contains(SemanticsActions.ScrollBy) || parent?.scrolls() == true
                if (!node.scrolls() && node.boundsInRoot.width > 0 &&
                    (node.boundsInRoot.width < node.size.width - 2 || node.boundsInRoot.height < node.size.height - 2)
                ) {
                    problems += "$screen: \"${layout.layoutInput.text}\" is cut off"
                }
            }
    }

    private fun report() {
        println(problems.joinToString("\n"))
        assertEquals("", problems.joinToString("\n"))
    }

    private val tall = "w411dp-h2400dp-port-420dpi"

    @Test
    fun `everything that can be tapped has a name and room`() {
        visitAll(ScreenVariant("tall", tall), ::checkTargets)
        runBlocking { container.focusController.startFocus(FocusLink(taskId = data.reportTask)) }
        visitAll(ScreenVariant("tall", tall), ::checkTargets)
        report()
    }

    @Test
    fun `no text is cut off at 200 percent`() {
        visitAll(ScreenVariant("tall", tall, fontScale = 2f), ::checkTexts)
        runBlocking { container.focusController.startFocus(FocusLink(taskId = data.reportTask)) }
        visitAll(ScreenVariant.PhoneLargeText, ::checkTexts)
        report()
    }
}
