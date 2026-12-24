package app.focustasks.data.settings

import java.time.DayOfWeek
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.serialization.Serializable

/** Parts of the app that can be hidden (V11). */
enum class OptionalFeature { CALENDAR, REPORTS, HABITS, FOREST }

@Serializable
data class GeneralSettings(
    /** Null follows the locale. */
    val weekStart: DayOfWeek? = null,
    /** Minutes after midnight. Read it through `TimeSource`, which applies it to `today()`. */
    val dayStartMinutes: Int = 0,
    val hiddenFeatures: Set<OptionalFeature> = emptySet(),
    val onboardingDone: Boolean = false,
) {
    fun firstDayOfWeek(locale: Locale = Locale.getDefault()): DayOfWeek =
        weekStart ?: WeekFields.of(locale).firstDayOfWeek
}
