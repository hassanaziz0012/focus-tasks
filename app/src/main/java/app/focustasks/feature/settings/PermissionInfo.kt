package app.focustasks.feature.settings

import android.content.Context
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.focustasks.R
import app.focustasks.core.AppPermission

/** Our words for each special access: [why] says what for and what we read, [ifDenied] what happens without it. */
data class PermissionInfo(
    @param:DrawableRes val icon: Int,
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    @param:StringRes val why: Int,
    @param:StringRes val ifDenied: Int,
)

val AppPermission.info: PermissionInfo
    get() = when (this) {
        AppPermission.NOTIFICATIONS -> PermissionInfo(
            R.drawable.ic_notifications,
            R.string.permission_notifications,
            R.string.permission_notifications_summary,
            R.string.permission_notifications_why,
            R.string.permission_notifications_denied,
        )
        AppPermission.EXACT_ALARMS -> PermissionInfo(
            R.drawable.ic_alarm,
            R.string.permission_alarms,
            R.string.permission_alarms_summary,
            R.string.permission_alarms_why,
            R.string.permission_alarms_denied,
        )
        AppPermission.USAGE_ACCESS -> PermissionInfo(
            R.drawable.ic_visibility,
            R.string.permission_usage,
            R.string.permission_usage_summary,
            R.string.permission_usage_why,
            R.string.permission_usage_denied,
        )
        AppPermission.OVERLAY -> PermissionInfo(
            R.drawable.ic_picture_in_picture_alt,
            R.string.permission_overlay,
            R.string.permission_overlay_summary,
            R.string.permission_overlay_why,
            R.string.permission_overlay_denied,
        )
        AppPermission.INSTALL_UPDATES -> PermissionInfo(
            R.drawable.ic_install_mobile,
            R.string.permission_install,
            R.string.permission_install_summary,
            R.string.permission_install_why,
            R.string.permission_install_denied,
        )
        AppPermission.BATTERY_UNRESTRICTED -> PermissionInfo(
            R.drawable.ic_battery_saver,
            R.string.permission_battery,
            R.string.permission_battery_summary,
            R.string.permission_battery_why,
            R.string.permission_battery_denied,
        )
    }

/** Android 13 and up may grey these two out for apps that did not come from a store. */
val AppPermission.mayBeRestricted: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        (this == AppPermission.USAGE_ACCESS || this == AppPermission.OVERLAY)

/** Exact alarms can only be switched off by the user on Android 12. */
fun relevantPermissions(): List<AppPermission> = AppPermission.entries.filter {
    it != AppPermission.EXACT_ALARMS || Build.VERSION.SDK_INT in Build.VERSION_CODES.S..Build.VERSION_CODES.S_V2
}

fun Context.isGranted(permission: AppPermission): Boolean = permission.isGranted(this)
