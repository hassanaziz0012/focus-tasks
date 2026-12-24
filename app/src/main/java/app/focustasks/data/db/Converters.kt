package app.focustasks.data.db

import androidx.room.TypeConverter
import app.focustasks.core.AppJson
import app.focustasks.data.Weekdays
import app.focustasks.domain.tasks.RecurrenceRule
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Enums are stored by name, which Room does itself. */
class Converters {
    @TypeConverter
    fun dateToText(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun textToDate(value: String?): LocalDate? = value?.let(LocalDate::parse)

    // Fixed width, so that text order is time order.
    @TypeConverter
    fun dateTimeToText(value: LocalDateTime?): String? = value?.format(MINUTES)

    @TypeConverter
    fun textToDateTime(value: String?): LocalDateTime? = value?.let { LocalDateTime.parse(it, MINUTES) }

    @TypeConverter
    fun ruleToText(value: RecurrenceRule?): String? = value?.let { AppJson.encodeToString(RecurrenceRule.serializer(), it) }

    @TypeConverter
    fun textToRule(value: String?): RecurrenceRule? = value?.let { AppJson.decodeFromString(RecurrenceRule.serializer(), it) }

    @TypeConverter
    fun weekdaysToInt(value: Weekdays): Int = value.mask

    @TypeConverter
    fun intToWeekdays(value: Int): Weekdays = Weekdays(value)

    private companion object {
        val MINUTES: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
    }
}
