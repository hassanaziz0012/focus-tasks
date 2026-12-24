package app.focustasks.data.settings

import kotlinx.serialization.Serializable

@Serializable
data class NotificationSettings(
    val dailyPlan: Boolean = false,
    val dailyPlanMinute: Int = 8 * 60,
    val dailyReview: Boolean = false,
    val dailyReviewMinute: Int = 20 * 60,
    val snoozeMinutes: Int = 10,
)
