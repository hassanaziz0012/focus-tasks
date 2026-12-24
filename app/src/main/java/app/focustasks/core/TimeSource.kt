package app.focustasks.core

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** One instant on both clocks. [elapsed] only compares with other stamps of the same [bootCount]. */
data class TimeStamp(val wall: Long, val elapsed: Long, val bootCount: Int)

/** The only way to read the time. Tests replace it with FakeTimeSource. */
interface TimeSource {
    fun nowMillis(): Long
    fun elapsedRealtime(): Long
    fun bootCount(): Int
    fun zone(): ZoneId

    /** Minutes after midnight at which the user's day starts. 0 = midnight. */
    fun dayStartMinutes(): Int

    fun stamp(): TimeStamp = TimeStamp(nowMillis(), elapsedRealtime(), bootCount())
    fun now(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis()), zone())

    /** The user's current day, which can still be "yesterday" shortly after midnight. */
    fun today(): LocalDate = dayOf(nowMillis())

    /** The user's day that contains [millis]. */
    fun dayOf(millis: Long): LocalDate =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone()).minusMinutes(dayStartMinutes().toLong()).toLocalDate()

    /** First millisecond of the user's [day]. A day is `startOfDay(d) until startOfDay(d + 1)`. */
    fun startOfDay(day: LocalDate): Long =
        day.atStartOfDay().plusMinutes(dayStartMinutes().toLong()).atZone(zone()).toInstant().toEpochMilli()
}

class SystemTimeSource(
    context: Context,
    private val dayStart: () -> Int,
) : TimeSource {
    private val resolver = context.applicationContext.contentResolver

    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
    override fun bootCount(): Int = Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, 0)
    override fun zone(): ZoneId = ZoneId.systemDefault()
    override fun dayStartMinutes(): Int = dayStart()
}
