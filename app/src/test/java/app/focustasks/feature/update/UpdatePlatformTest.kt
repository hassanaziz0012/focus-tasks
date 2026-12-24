package app.focustasks.feature.update

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.focustasks.core.AppContainer
import app.focustasks.core.ContainerOverrides
import app.focustasks.core.InMemoryJsonStoreFactory
import app.focustasks.core.notifications.Channels
import app.focustasks.testing.FakeHttpServer
import app.focustasks.testing.FakeResponse
import app.focustasks.testing.releaseJson
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class UpdatePlatformTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun inspectorReadsTheInstalledApp() {
        val info = AndroidApkInspector(context).installed()
        assertEquals(context.packageName, info.packageName)
        assertNull(AndroidApkInspector(context).read(File(context.cacheDir, "missing.apk")))
    }

    @Test
    fun installerOpensTheSystemInstaller() {
        val file = File(context.cacheDir, "updates/focus-tasks-1.0.0.apk").apply {
            parentFile!!.mkdirs()
            writeText("apk")
        }
        assertTrue(AndroidApkInstaller(context).install(file))
        val intent = shadowOf(context as Application).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertEquals("content", intent.data!!.scheme)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test
    fun dailyWorkIsScheduledAndCancelled() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val work = WorkManager.getInstance(context)
        fun states() = work.getWorkInfosForUniqueWork(UpdateWorker.WORK_NAME).get().map { it.state }
        UpdateWorker.schedule(context, enabled = true)
        assertEquals(listOf(androidx.work.WorkInfo.State.ENQUEUED), states())
        UpdateWorker.schedule(context, enabled = false)
        assertEquals(listOf(androidx.work.WorkInfo.State.CANCELLED), states())
    }

    @Test
    fun dailyCheckNotifiesAboutANewVersionOnce() = runBlocking {
        Channels.createAll(context)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))
        FakeHttpServer { FakeResponse(releaseJson("99.0.0", "https://example.invalid", 1)) }.use { server ->
            val container = AppContainer(
                context,
                ContainerOverrides(stores = InMemoryJsonStoreFactory(), updateApiBaseUrl = server.url),
            )
            dailyUpdateCheck(context, container)
            assertEquals(1, notifications.allNotifications.size)
            context.getSystemService(NotificationManager::class.java).cancelAll()
            dailyUpdateCheck(context, container)
            assertEquals(0, notifications.allNotifications.size)
        }
    }

    @Test
    fun workerSucceedsEvenWhenOffline() = runBlocking {
        val worker = TestListenableWorkerBuilder<UpdateWorker>(context).build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
    }
}
