package app.focustasks.domain.habits

import app.focustasks.data.db.HabitEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object ReminderTimes {
    /**
     * The next time after [now] to remind about [habit] at [minuteOfDay]: on a scheduled day whose habit day is
     * not in [skip] (done already). Before the hour the day starts, a time belongs to the previous habit day.
     */
    fun next(
        habit: HabitEntity,
        minuteOfDay: Int,
        now: Long,
        zone: ZoneId,
        dayStartMinutes: Int,
        skip: Set<LocalDate>,
    ): Long? {
        val today = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone).toLocalDate()
        return (-1L..15L).firstNotNullOfOrNull { offset ->
            val local = today.plusDays(offset).atStartOfDay().plusMinutes(minuteOfDay.toLong())
            val at = local.atZone(zone).toInstant().toEpochMilli()
            val day = local.minusMinutes(dayStartMinutes.toLong()).toLocalDate()
            at.takeIf { it > now && !day.isBefore(habit.startDate) && day !in skip && HabitRules.isScheduled(habit, day) }
        }
    }
}
