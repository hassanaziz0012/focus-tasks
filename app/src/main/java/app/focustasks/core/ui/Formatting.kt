package app.focustasks.core.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.focustasks.R
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** "1 h 25 min", "25 min", "0 min". Rounds down to whole minutes. */
fun formatDuration(context: Context, millis: Long): String {
    val minutes = millis / 60_000
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0L -> context.getString(R.string.duration_minutes, rest)
        rest == 0L -> context.getString(R.string.duration_hours, hours)
        else -> context.getString(R.string.duration_hours_minutes, hours, rest)
    }
}

/** "24:59", or "1:05:00" from one hour. Rounds up, so a countdown shows 25:00 at its start and 0:01 until its end. */
fun formatCountdown(remainingMillis: Long): String = formatClock((remainingMillis + 999) / 1000)

/** Like [formatCountdown] but rounds down, for time that counts up. */
fun formatElapsed(elapsedMillis: Long): String = formatClock(elapsedMillis / 1000)

private fun formatClock(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = totalSeconds / 60 % 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }
}

/** "Today", "Tomorrow", "Yesterday", else "Fri, 3 Jan" with the year when it is another one. */
fun formatDay(context: Context, date: LocalDate, today: LocalDate): String =
    when (ChronoUnit.DAYS.between(today, date)) {
        0L -> context.getString(R.string.day_today)
        1L -> context.getString(R.string.day_tomorrow)
        -1L -> context.getString(R.string.day_yesterday)
        else -> {
            val locale = context.resources.configuration.locales[0]
            val skeleton = if (date.year == today.year) "EEEdMMM" else "dMMMyyyy"
            date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
        }
    }

/** Time of day in the device's 12 or 24 hour format. */
fun formatTime(context: Context, minuteOfDay: Int): String {
    val locale = context.resources.configuration.locales[0]
    val pattern = DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(context)) "Hm" else "hm")
    return LocalTime.of(minuteOfDay / 60 % 24, minuteOfDay % 60).format(DateTimeFormatter.ofPattern(pattern, locale))
}

@Composable
@ReadOnlyComposable
fun durationText(millis: Long): String = formatDuration(LocalContext.current, millis)

@Composable
@ReadOnlyComposable
fun dayText(date: LocalDate, today: LocalDate): String = formatDay(LocalContext.current, date, today)

@Composable
@ReadOnlyComposable
fun timeText(minuteOfDay: Int): String = formatTime(LocalContext.current, minuteOfDay)

@Composable
@ReadOnlyComposable
fun fullDateText(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(LocalConfiguration.current.locales[0]))
