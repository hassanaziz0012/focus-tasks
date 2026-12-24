package app.focustasks.integration

import android.app.Application
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.focustasks.core.nav.AppShell
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.feature.reports.awaitTag
import app.focustasks.feature.reports.waitFor
import app.focustasks.feature.tasks.QuickAddTags
import app.focustasks.feature.tasks.TasksTags
import app.focustasks.feature.timer.TimerTags
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.TestContainer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** What somebody sees who has just installed the app. */
class FirstRunTest : ScreenTest() {
    override fun createContainer() = TestContainer(fakeTimer = false)

    private fun shows(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun tap(tag: String) {
        compose.awaitTag(tag)
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `the empty app welcomes and leads to the first task`() {
        show { AppShell() }
        tap(TasksTags.WELCOME_ADD)
        compose.awaitTag(QuickAddTags.TITLE)
        compose.onNodeWithTag(QuickAddTags.TITLE).performTextInput("Call the bank")
        tap(QuickAddTags.SAVE)
        waitFor { !shows(TasksTags.WELCOME) }
    }

    @Test
    fun `notifications are asked for when the first focus starts, not at launch`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions("android.permission.POST_NOTIFICATIONS")
        show { AppShell() }
        compose.awaitTag(TasksTags.WELCOME)
        assertFalse(shows(CommonTags.CONFIRM))
        assertNull(shadowOf(app).nextStartedActivity)
        tap(TasksTags.WELCOME_FOCUS)
        tap(TimerTags.START)
        waitFor { compose.onAllNodes(hasText("remind you of tasks", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(container.focusController.state.value.isFocusing)
    }

    @Test
    fun pictures() = screenshot("first_run", prepare = { compose.awaitTag(TasksTags.WELCOME) }) { AppShell() }
}
