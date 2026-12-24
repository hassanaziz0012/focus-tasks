package app.focustasks.e2e

import android.app.NotificationManager
import android.content.Intent
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.getSystemService
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.focustasks.core.nav.StrictSettingsDest
import app.focustasks.core.nav.TopLevel
import app.focustasks.data.db.AppListType
import app.focustasks.data.settings.StrictPenalty
import app.focustasks.data.settings.StrictRule
import app.focustasks.data.settings.StrictSettings
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.feature.settings.MoreTags
import app.focustasks.feature.strict.InstalledApp
import app.focustasks.feature.strict.StrictNotifier
import app.focustasks.feature.strict.StrictTags
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StrictModeE2eTest : E2eTest() {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val controller get() = container.focusController

    /** Reads the output to the end, so the command is done when this returns. */
    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes().decodeToString() }

    private fun allow(allowed: Boolean) {
        val mode = if (allowed) "allow" else "default"
        shell("appops set ${context.packageName} GET_USAGE_STATS $mode")
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW $mode")
    }

    @Before
    fun allowAll() = allow(true)

    @After
    fun backToNormal() {
        runBlocking { controller.stop() }
        device.pressHome()
        allow(false)
    }

    private fun focus(strict: StrictSettings) = runBlocking {
        // 180 "minutes" take 36 seconds.
        container.settings.update { it.copy(strict = strict, timer = it.timer.copy(pomodoroMinutes = 180)) }
        controller.start(TimerPhase.FOCUS)
        waitFor("strict mode to start") { container.strictModule.guard.status.value.active }
    }

    private fun waitFor(what: String, timeoutMillis: Long = 15_000, condition: () -> Boolean) {
        val end = android.os.SystemClock.uptimeMillis() + timeoutMillis
        while (!condition()) {
            assertTrue("Timed out waiting for $what", android.os.SystemClock.uptimeMillis() < end)
            android.os.SystemClock.sleep(100)
        }
    }

    private fun hasNotification(tag: String) =
        context.getSystemService<NotificationManager>()!!.activeNotifications.any { it.tag == tag }

    private fun someApp(): InstalledApp = runBlocking { container.strictModule.installedApps.load() }.first()

    private fun open(packageName: String) {
        context.startActivity(
            context.packageManager.getLaunchIntentForPackage(packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    @Test
    fun rulesAreChosenInTheSettings() {
        compose.onNodeWithTag(TopLevel.MORE.testTag).performClick()
        compose.onNodeWithTag(MoreTags.entry(StrictSettingsDest)).performScrollTo().performClick()
        waitForTag(StrictTags.MASTER)
        compose.onNodeWithTag(StrictTags.rule(StrictRule.STAY_IN_APP)).performScrollTo().performClick()
        waitFor("the setting") { container.settings.settings.value.strict.rules == setOf(StrictRule.STAY_IN_APP) }
        compose.onNodeWithTag(StrictTags.MASTER).assertIsOn()
    }

    @Test
    fun leavingWarnsAndThenFailsThePomodoro() {
        focus(StrictSettings(enabled = true, preventLeaving = true, gracePeriodSeconds = 5))
        device.pressHome()
        waitFor("the warning") { hasNotification(StrictNotifier.WARNING_TAG) }
        waitFor("the penalty") { !controller.state.value.isActive }
        waitFor("the outcome") { hasNotification(StrictNotifier.OUTCOME_TAG) }
    }

    @Test
    fun comingBackInTimeSavesThePomodoro() {
        focus(StrictSettings(enabled = true, preventLeaving = true, gracePeriodSeconds = 15))
        device.pressHome()
        waitFor("the warning") { container.strictModule.guard.status.value.violation != null }
        open(context.packageName)
        waitFor("the warning to go") { container.strictModule.guard.status.value.violation == null }
        assertTrue(controller.state.value.isFocusing)
    }

    @Test
    fun aBlockedAppIsCoveredUntilTheFocusEnds() {
        val app = someApp()
        // An empty allow list: some apps go straight on to another one, such as a sign-in screen, which is blocked as well.
        focus(StrictSettings(enabled = true, blockApps = true, listType = AppListType.ALLOW, penalty = StrictPenalty.WARN))
        device.pressHome()
        open(app.packageName)
        val title = By.textEndsWith("can wait")
        assertTrue("Blocking screen for ${app.packageName}", device.wait(Until.hasObject(title), 15_000))
        assertTrue(controller.state.value.isFocusing)
        runBlocking { controller.stop() }
        assertTrue("Blocking screen goes away", device.wait(Until.gone(title), 10_000))
        assertEquals(false, container.strictModule.guard.status.value.active)
    }
}
