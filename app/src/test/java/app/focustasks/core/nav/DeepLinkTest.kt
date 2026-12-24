package app.focustasks.core.nav

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeepLinkTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `links survive the trip through an intent`() {
        listOf(
            DeepLink.Task(42),
            DeepLink.TaskList("smart:TODAY"),
            DeepLink.QuickAdd("project:3"),
            DeepLink.QuickAdd(null),
            DeepLink.Habit(5),
            DeepLink.Timer,
            DeepLink.FullScreenTimer,
            DeepLink.Reports,
            DeepLink.Update,
        ).forEach { assertEquals(it, DeepLink.from(it.intent(context))) }
    }

    @Test
    fun `other intents are ignored`() {
        assertNull(DeepLink.from(null))
        assertNull(DeepLink.from(Intent(Intent.ACTION_MAIN)))
        assertNull(DeepLink.from(Intent().setData(Uri.parse("focustasks://task/abc"))))
        assertNull(DeepLink.from(Intent().setData(Uri.parse("https://task/1"))))
    }
}
