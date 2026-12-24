package app.focustasks.core

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService

/**
 * Every special access the app may ask for. Explain it with `PermissionExplainerSheet` first, then launch the
 * runtime prompt ([runtimePermission]) or the [settingsIntent], and check [isGranted] again on resume.
 */
enum class AppPermission {
    NOTIFICATIONS,
    EXACT_ALARMS,
    USAGE_ACCESS,
    OVERLAY,
    INSTALL_UPDATES,
    BATTERY_UNRESTRICTED,
    ;

    /** Set when Android shows a dialog for it; otherwise only [settingsIntent] works. */
    val runtimePermission: String?
        get() = if (this == NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.POST_NOTIFICATIONS
        } else {
            null
        }

    fun isGranted(context: Context): Boolean = when (this) {
        NOTIFICATIONS -> NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (runtimePermission == null || ContextCompat.checkSelfPermission(context, runtimePermission!!) == PackageManager.PERMISSION_GRANTED)

        EXACT_ALARMS -> Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService<AlarmManager>()!!.canScheduleExactAlarms()

        USAGE_ACCESS -> hasUsageAccess(context)
        OVERLAY -> Settings.canDrawOverlays(context)
        INSTALL_UPDATES -> context.packageManager.canRequestPackageInstalls()
        BATTERY_UNRESTRICTED -> context.getSystemService<PowerManager>()!!.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** The settings page where the user can allow it. Launch it safely: some devices lack the page. */
    @SuppressLint("BatteryLife", "InlinedApi")
    fun settingsIntent(context: Context): Intent {
        val app = Uri.fromParts("package", context.packageName, null)
        return when (this) {
            NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            EXACT_ALARMS -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app)
            // The per-app page only exists on newer versions; the list works everywhere.
            USAGE_ACCESS -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app)
            INSTALL_UPDATES -> Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, app)
            BATTERY_UNRESTRICTED -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app)
        }
    }

    private fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService<AppOpsManager>()!!
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }
}
