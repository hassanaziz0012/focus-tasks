package app.focustasks.data.settings

import kotlinx.serialization.Serializable

/**
 * All preferences. Every field has a default, because old files and backups lack the newer ones. Never rename a
 * field or an enum entry. Each feature owns the file of its section. State that is not a preference (the running
 * timer, updater bookkeeping) goes in its own `JsonStore`, not here.
 */
@Serializable
data class AppSettings(
    val general: GeneralSettings = GeneralSettings(),
    val appearance: AppearanceSettings = AppearanceSettings(),
    val tasks: TaskSettings = TaskSettings(),
    val timer: TimerSettings = TimerSettings(),
    val sound: SoundSettings = SoundSettings(),
    val strict: StrictSettings = StrictSettings(),
    val notifications: NotificationSettings = NotificationSettings(),
    val rewards: RewardSettings = RewardSettings(),
    val reports: ReportSettings = ReportSettings(),
    val update: UpdateSettings = UpdateSettings(),
)
