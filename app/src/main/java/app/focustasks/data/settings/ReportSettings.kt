package app.focustasks.data.settings

import kotlinx.serialization.Serializable

enum class ReportPeriod { DAY, WEEK, MONTH, YEAR, CUSTOM }

@Serializable
data class ReportSettings(
    val lastPeriod: ReportPeriod = ReportPeriod.WEEK,
    val showAbandoned: Boolean = false,
)
