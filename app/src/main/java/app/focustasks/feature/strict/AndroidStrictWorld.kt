package app.focustasks.feature.strict

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.focustasks.core.AppPermission
import app.focustasks.core.TimeSource
import app.focustasks.domain.strict.FlipDetector
import app.focustasks.domain.strict.StrictRules
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** [StrictWorld] on the real phone. Everything is off unless a focus phase runs. */
class AndroidStrictWorld(
    private val context: Context,
    time: TimeSource,
    private val main: CoroutineDispatcher,
) : StrictWorld {
    private val power = context.getSystemService<PowerManager>()!!
    private val keyguard = context.getSystemService<KeyguardManager>()!!
    private val audio = context.getSystemService<AudioManager>()!!
    private val foreground = ForegroundAppReader(context, time)
    private val flip = FlipSensor(context)
    private val visibility = AppVisibility()
    private val apps = EssentialApps(context)
    private val wakeLock by lazy {
        power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "focustasks:flip").apply { setReferenceCounted(false) }
    }

    @Volatile
    private var onChange: () -> Unit = {}
    private var blocking = false
    private var screen: BroadcastReceiver? = null

    override val essentials: Set<String> get() = apps.all()
    override val phoneApps: Set<String> get() = apps.phone()

    /** Android lets an app open a screen over another one only with this permission; before 10 it did not matter. */
    override val canCover: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || AppPermission.OVERLAY.isGranted(context)

    /** Once per process: has to know whether the app is visible before the first focus starts. */
    suspend fun attach() = withContext(main) {
        visibility.attach(context.applicationContext as Application) { onChange() }
    }

    override suspend fun start(rules: StrictRules, onChange: () -> Unit) {
        this.onChange = onChange
        blocking = rules.blockApps
        foreground.reset()
        if (rules.flipPhone) flip.start(onChange)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onChange()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        screen = receiver
    }

    override fun stop() {
        onChange = {}
        flip.stop()
        screen?.let(context::unregisterReceiver)
        screen = null
        if (wakeLock.isHeld) wakeLock.release()
    }

    override fun stayAwake() = wakeLock.acquire(60_000)

    override fun appVisible(): Boolean = visibility.isVisible
    override fun screenUsable(): Boolean = power.isInteractive && !keyguard.isKeyguardLocked

    /** Asked only while apps are being blocked and the screen is in use. */
    override fun foregroundApp(): String? =
        if (blocking && screenUsable() && AppPermission.USAGE_ACCESS.isGranted(context)) foreground.read() else null

    override fun faceDown(): Boolean? = flip.faceDown

    /** Needs no permission: the audio mode shows calls, including internet calls, and the alarm stream shows alarms. */
    override fun interrupted(): Boolean = audio.mode in CALL_MODES ||
        audio.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }

    private companion object {
        val CALL_MODES = setOf(
            AudioManager.MODE_RINGTONE,
            AudioManager.MODE_IN_CALL,
            AudioManager.MODE_IN_COMMUNICATION,
            4, // MODE_CALL_SCREENING, since Android 11
            5, // MODE_CALL_REDIRECT, since Android 13
            6, // MODE_COMMUNICATION_REDIRECT, since Android 13
        )
    }
}

/** Reads which app came to the front last from Android's usage events. Keeps only that one name, in memory. */
class ForegroundAppReader(context: Context, private val time: TimeSource) {
    private val usage = context.getSystemService<UsageStatsManager>()!!
    private var current: String? = null
    private var currentAt = 0L
    private var readUntil = 0L

    fun reset() {
        current = null
        currentAt = 0
        readUntil = 0
    }

    fun read(): String? {
        val now = time.nowMillis()
        if (now < readUntil) reset()
        // Events can arrive a little late, so look at the last seconds again.
        val from = if (readUntil == 0L) now - FIRST_LOOK_MILLIS else readUntil - OVERLAP_MILLIS
        readUntil = now
        // Null while the user is locked.
        val events = usage.queryEvents(from, now + 1) ?: return current
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            @Suppress("DEPRECATION") // The same value as ACTIVITY_RESUMED, which Android 10 introduced.
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && event.timeStamp >= currentAt) {
                current = event.packageName
                currentAt = event.timeStamp
            }
        }
        return current
    }

    private companion object {
        const val FIRST_LOOK_MILLIS = 60 * 60_000L
        const val OVERLAP_MILLIS = 5_000L
    }
}

/** Whether the phone lies on its face, from the gravity sensor or else the accelerometer. */
class FlipSensor(context: Context) : SensorEventListener {
    private val manager = context.getSystemService<SensorManager>()!!
    private val sensor: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var detector = FlipDetector()
    private var onChange: () -> Unit = {}

    val isAvailable: Boolean get() = sensor != null

    @Volatile
    var faceDown: Boolean? = null
        private set

    fun start(onChange: () -> Unit) {
        stop()
        this.onChange = onChange
        sensor?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    fun stop() {
        manager.unregisterListener(this)
        detector = FlipDetector()
        faceDown = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = detector.add(event.values[2], event.timestamp / 1_000_000)
        if (now != faceDown) {
            faceDown = now
            onChange()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}

/** Whether one of our screens can be seen. A picture-in-picture timer does not count: the user is elsewhere then. */
private class AppVisibility : DefaultLifecycleObserver, Application.ActivityLifecycleCallbacks {
    private var onChange: () -> Unit = {}

    @Volatile
    private var started = false

    @Volatile
    private var paused = WeakReference<Activity>(null)

    val isVisible: Boolean get() = started && paused.get()?.isInPictureInPictureMode != true

    fun attach(application: Application, onChange: () -> Unit) {
        this.onChange = onChange
        application.registerActivityLifecycleCallbacks(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        started = true
        onChange()
    }

    override fun onStop(owner: LifecycleOwner) {
        started = false
        onChange()
    }

    override fun onActivityPaused(activity: Activity) {
        paused = WeakReference(activity)
    }

    override fun onActivityResumed(activity: Activity) {
        paused = WeakReference(null)
        onChange()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/** Apps that strict mode never touches, so that nobody is locked out of their phone. */
class EssentialApps(private val context: Context) {
    private val packages = context.packageManager

    /** Making and taking calls, including emergency calls. */
    fun phone(): Set<String> = PHONE + handlers(Intent(Intent.ACTION_DIAL)) +
        listOfNotNull(context.getSystemService<TelecomManager>()?.defaultDialerPackage)

    fun all(): Set<String> = SYSTEM + phone() + context.packageName +
        handlers(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) +
        // Where permissions are taken back and apps are uninstalled.
        handlers(Intent(Settings.ACTION_SETTINGS)) +
        handlers(Intent(AlarmClock.ACTION_SHOW_ALARMS)) +
        // Our own backup files and shared reports go through these.
        handlers(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")) +
        handlers(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")) +
        handlers(Intent(Intent.ACTION_CHOOSER))

    @Suppress("DEPRECATION")
    private fun handlers(intent: Intent): List<String> =
        packages.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }

    private companion object {
        val PHONE = setOf(
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.incallui",
            "com.samsung.android.incallui",
            "com.android.emergency",
            "com.google.android.apps.safetyhub",
        )
        val SYSTEM = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.documentsui",
            "com.google.android.documentsui",
            "com.android.intentresolver",
        )
    }
}
