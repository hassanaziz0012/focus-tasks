package app.focustasks.data.settings

import app.focustasks.data.db.AppListType
import kotlinx.serialization.Serializable

enum class StrictPenalty { WARN, PAUSE, FAIL }

@Serializable
data class StrictSettings(
    /** Master switch. The three modes below keep their value while it is off. */
    val enabled: Boolean = false,
    val blockApps: Boolean = false,
    /** Block the listed apps, or everything except them. */
    val listType: AppListType = AppListType.BLOCK,
    val flipPhone: Boolean = false,
    val preventLeaving: Boolean = false,
    val gracePeriodSeconds: Int = 10,
    val penalty: StrictPenalty = StrictPenalty.FAIL,
)
