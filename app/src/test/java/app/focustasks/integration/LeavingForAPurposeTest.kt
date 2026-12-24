package app.focustasks.integration

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.feature.backup.BackupRoute
import app.focustasks.feature.backup.BackupTags
import app.focustasks.feature.settings.LicensesRoute
import app.focustasks.feature.settings.NotificationSettingsRoute
import app.focustasks.feature.settings.SettingsTags
import app.focustasks.feature.strict.StrictGuard
import app.focustasks.feature.strict.StrictStatus
import app.focustasks.feature.strict.openOutside
import app.focustasks.testing.ScreenTest
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Screens that open other apps say so to strict mode first, so that "Stay in the app" does not fail the pomodoro. */
class LeavingForAPurposeTest : ScreenTest() {
    private val excused get() = container.strictModule.guard.isLeavingExcused

    private fun leaves(tag: String, content: @Composable () -> Unit) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        show(content = content)
        assertFalse(excused)
        compose.onNodeWithTag(tag).performScrollTo().performClick()
        compose.waitForIdle()
        assertNotNull(shadowOf(app).nextStartedActivity)
        assertTrue(excused)
    }

    @Test
    fun backup() = leaves(BackupTags.EXPORT) { BackupRoute(RecordingNavigator()) }

    @Test
    fun restore() = leaves(BackupTags.IMPORT) { BackupRoute(RecordingNavigator()) }

    @Test
    fun `notification settings`() = leaves(SettingsTags.ALL_NOTIFICATION_SETTINGS) { NotificationSettingsRoute(RecordingNavigator()) }

    @Test
    fun licences() {
        show { LicensesRoute(RecordingNavigator()) }
        compose.onNodeWithText("SIL Open Font License 1.1", substring = true).performScrollTo().performClick()
        assertTrue(excused)
    }

    @Test
    fun `a missing app is not a crash`() {
        var asked = 0
        val guard = object : StrictGuard {
            override val status = MutableStateFlow(StrictStatus())
            override val isLeavingExcused = false
            override fun excuseLeaving() {
                asked++
            }
        }
        assertTrue(guard.openOutside { })
        assertFalse(guard.openOutside { throw ActivityNotFoundException() })
        assertFalse(guard.openOutside { throw IllegalArgumentException("No handler for ${Intent.ACTION_VIEW}") })
        assertEquals(3, asked)
    }
}
