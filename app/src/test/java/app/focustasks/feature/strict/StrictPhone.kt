package app.focustasks.feature.strict

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.drawable.ColorDrawable
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Process
import androidx.core.content.getSystemService
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSettings

/** Sets up what strict mode looks at on Robolectric's phone. */
class StrictPhone(private val context: Context) {
    private val packages = shadowOf(context.packageManager)
    private val installed = mutableSetOf<String>()

    fun install(packageName: String, label: String, action: String = Intent.ACTION_MAIN, category: String = Intent.CATEGORY_LAUNCHER, color: Int? = null, mimeType: String? = null) {
        // Installing again would drop the first activity.
        if (packageName != context.packageName && installed.add(packageName)) {
            packages.installPackage(
                PackageInfo().apply {
                    this.packageName = packageName
                    applicationInfo = ApplicationInfo().apply {
                        this.packageName = packageName
                        nonLocalizedLabel = label
                        flags = ApplicationInfo.FLAG_INSTALLED
                    }
                },
            )
        }
        val component = ComponentName(packageName, "$packageName.Main")
        packages.addActivityIfNotPresent(component)
        packages.addIntentFilterForActivity(
            component,
            IntentFilter(action).apply {
                addCategory(category)
                addCategory(Intent.CATEGORY_DEFAULT)
                mimeType?.let(::addDataType)
            },
        )
        if (color != null) packages.setApplicationIcon(packageName, ColorDrawable(color))
    }

    fun allowUsage(allowed: Boolean = true) = shadowOf(context.getSystemService<AppOpsManager>()!!).setMode(
        AppOpsManager.OPSTR_GET_USAGE_STATS,
        Process.myUid(),
        context.packageName,
        if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED,
    )

    fun allowOverlay(allowed: Boolean = true) = ShadowSettings.setCanDrawOverlays(allowed)

    fun open(packageName: String, at: Long) = shadowOf(context.getSystemService<UsageStatsManager>()!!)
        .addEvent(packageName, at, UsageEvents.Event.ACTIVITY_RESUMED)

    fun addMotionSensor(): Sensor {
        val sensor = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
        shadowOf(context.getSystemService<SensorManager>()!!).addSensor(sensor)
        return sensor
    }

    fun tilt(sensor: Sensor, z: Float, atMillis: Long) = shadowOf(context.getSystemService<SensorManager>()!!).sendSensorEventToListeners(
        SensorEventBuilder.newBuilder().setSensor(sensor).setTimestamp(atMillis * 1_000_000).setValues(floatArrayOf(0f, 0f, z)).build(),
    )
}
