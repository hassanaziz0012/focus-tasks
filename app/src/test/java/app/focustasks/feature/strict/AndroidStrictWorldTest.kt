package app.focustasks.feature.strict

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.Settings
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.appContainer
import app.focustasks.core.notifications.NotificationIds
import app.focustasks.data.settings.StrictPenalty
import app.focustasks.domain.strict.StrictRules
import app.focustasks.domain.strict.Violation
import app.focustasks.domain.strict.ViolationKind
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.testing.FakeTimeSource
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPowerManager

@RunWith(AndroidJUnit4::class)
class AndroidStrictWorldTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val phone = StrictPhone(context)
    private val clock = FakeTimeSource()
    private val world by lazy { AndroidStrictWorld(context, clock, Dispatchers.Unconfined) }
    private val blocking = StrictRules(blockApps = true)

    @Before
    fun screenOn() {
        shadowOf(context.getSystemService<PowerManager>()!!).turnScreenOn(true)
        shadowOf(context.getSystemService<KeyguardManager>()!!).setKeyguardLocked(false)
    }

    @Test
    fun `reads the app that was opened last`() = runBlocking {
        phone.allowUsage()
        phone.open("com.example.maps", clock.nowMillis() - 60_000)
        phone.open("com.example.chat", clock.nowMillis() - 30_000)
        world.start(blocking) {}
        assertEquals("com.example.chat", world.foregroundApp())
        clock.advance(Duration.ofSeconds(20))
        assertEquals("still in front without a new event", "com.example.chat", world.foregroundApp())
        phone.open("com.example.maps", clock.nowMillis() - 1_000)
        assertEquals("com.example.maps", world.foregroundApp())
        world.stop()
    }

    @Test
    fun `reads nothing without permission, after it was revoked, or when apps are not blocked`() = runBlocking {
        phone.open("com.example.chat", clock.nowMillis() - 1_000)
        phone.allowUsage(false)
        world.start(blocking) {}
        assertNull(world.foregroundApp())
        phone.allowUsage()
        assertEquals("com.example.chat", world.foregroundApp())
        phone.allowUsage(false)
        assertNull(world.foregroundApp())
        phone.allowUsage()
        world.stop()
        world.start(StrictRules(preventLeaving = true)) {}
        assertNull(world.foregroundApp())
        world.stop()
    }

    @Test
    fun `reads nothing on the lock screen`() = runBlocking {
        phone.allowUsage()
        phone.open("com.example.chat", clock.nowMillis() - 1_000)
        world.start(blocking) {}
        shadowOf(context.getSystemService<KeyguardManager>()!!).setKeyguardLocked(true)
        assertFalse(world.screenUsable())
        assertNull(world.foregroundApp())
        world.stop()
    }

    @Test
    fun `calls and ringing interrupt`() {
        val audio = context.getSystemService<AudioManager>()!!
        assertFalse(world.interrupted())
        listOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION).forEach {
            audio.mode = it
            assertTrue("mode $it", world.interrupted())
        }
    }

    @Test
    fun `the motion sensor runs only during a focus with flip mode`() = runBlocking {
        val sensor = phone.addMotionSensor()
        val sensors = shadowOf(context.getSystemService<SensorManager>()!!)
        var changes = 0
        world.start(StrictRules(preventLeaving = true)) {}
        assertFalse(sensors.hasListener(null))
        world.stop()
        world.start(StrictRules(flipPhone = true)) { changes++ }
        phone.tilt(sensor, -9.8f, 0)
        assertEquals(true, world.faceDown())
        phone.tilt(sensor, 9.8f, 1_000)
        phone.tilt(sensor, 9.8f, 2_000)
        assertEquals(false, world.faceDown())
        assertEquals(2, changes)
        world.stop()
        assertNull(world.faceDown())
        phone.tilt(sensor, -9.8f, 3_000)
        assertNull("not listening any more", world.faceDown())
    }

    @Test
    fun `the wake lock ends with the focus`() = runBlocking {
        world.start(StrictRules(flipPhone = true)) {}
        world.stayAwake()
        val lock = ShadowPowerManager.getLatestWakeLock()
        assertTrue(lock.isHeld)
        world.stop()
        assertFalse(lock.isHeld)
    }

    @Test
    fun `phone, home, settings, clock and this app are essential`() {
        phone.install("com.example.dialer", "Dialer", Intent.ACTION_DIAL, Intent.CATEGORY_DEFAULT)
        phone.install("com.example.home", "Home", category = Intent.CATEGORY_HOME)
        phone.install("com.example.settings", "Settings", Settings.ACTION_SETTINGS, Intent.CATEGORY_DEFAULT)
        phone.install("com.example.clock", "Clock", AlarmClock.ACTION_SHOW_ALARMS, Intent.CATEGORY_DEFAULT)
        phone.install("com.example.chat", "Chat")
        val essentials = world.essentials
        listOf("com.example.dialer", "com.example.home", "com.example.settings", "com.example.clock", context.packageName, "com.android.systemui")
            .forEach { assertTrue(it, it in essentials) }
        assertFalse("com.example.chat" in essentials)
        assertTrue("com.example.dialer" in world.phoneApps)
        assertFalse("com.example.home" in world.phoneApps)
    }

    @Test
    fun `the file picker and share sheet this app opens are essential`() {
        phone.install("com.example.files", "Files", Intent.ACTION_OPEN_DOCUMENT, Intent.CATEGORY_OPENABLE, mimeType = "*/*")
        phone.install("com.example.savefiles", "Save", Intent.ACTION_CREATE_DOCUMENT, Intent.CATEGORY_OPENABLE, mimeType = "*/*")
        phone.install("com.example.share", "Share", Intent.ACTION_CHOOSER, Intent.CATEGORY_DEFAULT)
        val essentials = world.essentials
        listOf(
            "com.example.files", "com.example.savefiles", "com.example.share",
            "com.android.documentsui", "com.google.android.documentsui", "com.android.intentresolver",
        ).forEach { assertTrue(it, it in essentials) }
    }

    @Test
    fun `essentials are not offered in the app list`() = runBlocking {
        phone.install("com.example.zoo", "zoo")
        phone.install("com.example.chat", "Chat", color = 0xFF00AA00.toInt())
        phone.install("com.example.dialer", "Dialer", Intent.ACTION_DIAL, Intent.CATEGORY_DEFAULT)
        phone.install("com.example.dialer", "Dialer")
        val apps = InstalledApps(context, Dispatchers.Unconfined)
        assertEquals(listOf("Chat", "zoo"), apps.load().map { it.label })
        assertNotNull(apps.icon("com.example.chat"))
        assertNotNull(apps.cachedIcon("com.example.chat"))
        assertNull(apps.icon("com.example.gone"))
    }

    // Notifications

    private fun violation(deadline: Long?) = Violation(ViolationKind.LEFT_APP, since = 0, deadline = deadline)

    @Test
    fun `the warning counts down and can end the focus`() = runBlocking {
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notifications = shadowOf(context.getSystemService<NotificationManager>()!!)
        val notifier = StrictNotifier(context, clock)
        notifier.warn(violation(10_000), 10_000, StrictPenalty.FAIL)
        val warning = notifications.getNotification(StrictNotifier.WARNING_TAG, NotificationIds.STRICT)
        assertEquals("Come back to your focus", warning.extras.getString("android.title"))
        assertTrue(warning.extras.getBoolean("android.chronometerCountDown"))
        assertEquals(clock.nowMillis() + 10_000, warning.`when`)
        assertEquals("End focus", warning.actions.single().title)

        val container = context.appContainer
        container.focusController.start(TimerPhase.FOCUS)
        StrictActionReceiver().onReceive(context, shadowOf(warning.actions.single().actionIntent).savedIntent)
        withTimeout(5_000) { container.focusController.state.first { !it.isActive } }

        notifier.tellOutcome(ViolationKind.LEFT_APP, StrictPenalty.FAIL)
        assertNull(notifications.getNotification(StrictNotifier.WARNING_TAG, NotificationIds.STRICT))
        assertNotNull(notifications.getNotification(StrictNotifier.OUTCOME_TAG, NotificationIds.STRICT))
    }

    @Test
    fun `without the notification permission it stays quiet`() {
        val notifications = shadowOf(context.getSystemService<NotificationManager>()!!)
        StrictNotifier(context, clock).warn(violation(null), null, StrictPenalty.WARN)
        assertEquals(0, notifications.size())
    }
}
