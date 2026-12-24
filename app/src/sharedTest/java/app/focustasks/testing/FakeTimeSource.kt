package app.focustasks.testing

import app.focustasks.core.TimeSource
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

/** A clock that only moves when told to. Starts on Wednesday 14 January 2026 at 10:00 UTC. */
class FakeTimeSource(
    start: LocalDateTime = LocalDateTime.of(2026, 1, 14, 10, 0),
    @Volatile var zoneId: ZoneId = ZoneId.of("UTC"),
) : TimeSource {
    @Volatile private var wall = start.atZone(zoneId).toInstant().toEpochMilli()
    @Volatile private var elapsed = 1_000_000L
    @Volatile private var boots = 1

    @Volatile var dayStart: Int = 0

    override fun nowMillis(): Long = wall
    override fun elapsedRealtime(): Long = elapsed
    override fun bootCount(): Int = boots
    override fun zone(): ZoneId = zoneId
    override fun dayStartMinutes(): Int = dayStart

    /** Time passes. */
    fun advance(duration: Duration) {
        wall += duration.toMillis()
        elapsed += duration.toMillis()
    }

    fun advanceMinutes(minutes: Long) = advance(Duration.ofMinutes(minutes))

    /** The user (or the network) changes the wall clock; no time passes. */
    fun setWallClock(to: LocalDateTime) {
        wall = to.atZone(zoneId).toInstant().toEpochMilli()
    }

    /** The device was off for [off] and started again. */
    fun reboot(off: Duration = Duration.ofMinutes(1)) {
        wall += off.toMillis()
        elapsed = 5_000
        boots++
    }
}
