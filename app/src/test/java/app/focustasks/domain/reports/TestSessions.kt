package app.focustasks.domain.reports

import app.focustasks.data.db.FocusSessionEntity
import java.time.LocalDateTime
import java.time.ZoneId

private var nextId = 1L

fun at(text: String, zone: ZoneId = ZoneId.of("UTC")): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

const val MINUTE = 60_000L

fun session(
    start: String,
    minutes: Long,
    zone: ZoneId = ZoneId.of("UTC"),
    focused: Long = minutes * MINUTE,
) = FocusSessionEntity(
    id = nextId++,
    startAt = at(start, zone),
    endAt = at(start, zone) + minutes * MINUTE,
    focusedMillis = focused,
    createdAt = at(start, zone),
)
