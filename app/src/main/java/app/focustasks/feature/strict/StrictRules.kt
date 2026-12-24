package app.focustasks.feature.strict

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.focustasks.R
import app.focustasks.core.AppPermission
import app.focustasks.data.settings.StrictRule

@get:DrawableRes
val StrictRule.icon: Int
    get() = when (this) {
        StrictRule.BLOCK_APPS -> R.drawable.ic_block
        StrictRule.FLIP_PHONE -> R.drawable.ic_mobile_off
        StrictRule.STAY_IN_APP -> R.drawable.ic_exit_to_app
    }

@get:StringRes
val StrictRule.title: Int
    get() = when (this) {
        StrictRule.BLOCK_APPS -> R.string.strict_rule_block
        StrictRule.FLIP_PHONE -> R.string.strict_rule_flip
        StrictRule.STAY_IN_APP -> R.string.strict_rule_stay
    }

@get:StringRes
val StrictRule.summary: Int
    get() = when (this) {
        StrictRule.BLOCK_APPS -> R.string.strict_rule_block_summary
        StrictRule.FLIP_PHONE -> R.string.strict_rule_flip_summary
        StrictRule.STAY_IN_APP -> R.string.strict_rule_stay_summary
    }

/** In the order they are asked for. The rule works without [AppPermission.OVERLAY] and notifications, only less well. */
val StrictRule.permissions: List<AppPermission>
    get() = when (this) {
        StrictRule.BLOCK_APPS -> listOfNotNull(
            AppPermission.USAGE_ACCESS,
            AppPermission.OVERLAY.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q },
            AppPermission.NOTIFICATIONS,
        )
        StrictRule.FLIP_PHONE, StrictRule.STAY_IN_APP -> listOf(AppPermission.NOTIFICATIONS)
    }

/** What does not work while [permission] is missing. */
@StringRes
fun missingText(permission: AppPermission): Int = when (permission) {
    AppPermission.USAGE_ACCESS -> R.string.strict_missing_usage
    AppPermission.OVERLAY -> R.string.strict_missing_overlay
    else -> R.string.strict_missing_notifications
}
