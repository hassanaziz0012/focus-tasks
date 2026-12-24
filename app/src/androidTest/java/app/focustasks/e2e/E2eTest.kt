package app.focustasks.e2e

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import app.focustasks.core.AppContainer
import app.focustasks.core.MainActivity
import app.focustasks.core.appContainer
import app.focustasks.data.db.DatabaseDump
import app.focustasks.data.settings.AppSettings
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith

/** Base class: the real app and activity on an emulator, with a fresh database and settings for each test. */
@RunWith(AndroidJUnit4::class)
abstract class E2eTest {
    val context: Context get() = ApplicationProvider.getApplicationContext()
    val container: AppContainer get() = context.appContainer

    val compose: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity> = createAndroidComposeRule<MainActivity>()

    /** The data is cleared before the activity starts. */
    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                GrantPermissionRule.grant()
            },
        )
        .around(
            object : ExternalResource() {
                override fun before() = runBlocking {
                    TestApp.clock.useReal()
                    container.focusController.stop()
                    container.settings.update { AppSettings() }
                    val inbox = container.database.dumpDao().dump().projects.filter { it.isInbox }
                    container.database.dumpDao().replaceAll(DatabaseDump(projects = inbox))
                    prepare()
                }

                override fun after() = TestApp.clock.useReal()
            },
        )
        .around(compose)
        .around(FailureScreenshot())

    /** Runs on the empty app before the activity starts, for example to seed data. */
    protected open suspend fun prepare() {}

    fun waitForTag(tag: String, timeoutMillis: Long = 5_000) = compose.waitUntil(timeoutMillis) {
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }
}
