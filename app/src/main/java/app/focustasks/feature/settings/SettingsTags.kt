package app.focustasks.feature.settings

/** Test tags of the settings screens. */
object SettingsTags {
    const val DYNAMIC_COLOR = "settings_dynamic_color"
    const val AMOLED = "settings_amoled"
    const val PREVIEW = "settings_preview"
    const val DAY_START = "settings_day_start"
    const val ALLOW_NOTIFICATIONS = "settings_allow_notifications"
    const val ALLOW_EXACT_ALARMS = "settings_allow_exact_alarms"
    const val DAILY_PLAN = "settings_daily_plan"
    const val DAILY_PLAN_TIME = "settings_daily_plan_time"
    const val DAILY_REVIEW = "settings_daily_review"
    const val DAILY_REVIEW_TIME = "settings_daily_review_time"
    const val ALL_NOTIFICATION_SETTINGS = "settings_all_notification_settings"
    const val SOURCE_CODE = "about_source"
    const val UPDATES = "about_updates"
    const val LICENSES = "about_licenses"

    fun themeMode(name: String) = "settings_mode_$name"
    fun scheme(name: String) = "settings_scheme_$name"
    fun feature(name: String) = "settings_feature_$name"
    fun smartList(name: String) = "settings_list_$name"
    fun channel(id: String) = "settings_channel_$id"
    fun weekStart(name: String) = "settings_week_$name"
}
