package app.focustasks.core

import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.notifications.Channels
import app.focustasks.testing.TestContainer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppContainerTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `all modules start and take every system event`() = runTest {
        TestContainer(fakeTimer = false).use { test ->
            test.app.onAppStart()
            SystemEvent.entries.forEach { test.app.onSystemEvent(it) }
        }
    }

    @Test
    fun `no two More rows share a place`() {
        TestContainer().use { test ->
            val entries = test.app.modules.flatMap { it.moreEntries }
            assertEquals(entries.size, entries.distinctBy { it.group to it.order }.size)
        }
    }

    @Test
    fun `the activity starts from the launcher and from a link`() {
        ActivityScenario.launch(MainActivity::class.java).use { assertEquals(Lifecycle.State.RESUMED, it.state) }
        ActivityScenario.launch<MainActivity>(DeepLink.Update.intent(context)).use {
            assertEquals(Lifecycle.State.RESUMED, it.state)
        }
    }

    @Test
    fun `boot reaches the receiver`() {
        SystemEventReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        assertNotNull(manager.getNotificationChannel(Channels.TIMER))
    }
}
