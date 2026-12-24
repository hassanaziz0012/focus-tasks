package app.focustasks.domain.tasks

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

fun weekOf(date: LocalDate, weekStart: DayOfWeek): List<LocalDate> {
    val first = date.with(TemporalAdjusters.previousOrSame(weekStart))
    return List(7) { first.plusDays(it.toLong()) }
}

/** Six whole weeks that contain the month, so that every month is equally tall. */
fun monthGrid(month: YearMonth, weekStart: DayOfWeek): List<LocalDate> {
    val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(weekStart))
    return List(42) { first.plusDays(it.toLong()) }
}

/** Numbers months and weeks for a pager, starting in 2000. */
object CalendarPages {
    private val FirstMonth: YearMonth = YearMonth.of(2000, 1)
    const val MONTHS = 1200
    const val WEEKS = 5200

    fun monthPage(date: LocalDate): Int = ChronoUnit.MONTHS.between(FirstMonth, YearMonth.from(date)).toInt().coerceIn(0, MONTHS - 1)
    fun month(page: Int): YearMonth = FirstMonth.plusMonths(page.toLong())

    private fun firstWeek(weekStart: DayOfWeek) = FirstMonth.atDay(1).with(TemporalAdjusters.previousOrSame(weekStart))
    fun weekPage(date: LocalDate, weekStart: DayOfWeek): Int =
        Math.floorDiv(ChronoUnit.DAYS.between(firstWeek(weekStart), date), 7L).toInt().coerceIn(0, WEEKS - 1)
    fun week(page: Int, weekStart: DayOfWeek): List<LocalDate> = weekOf(firstWeek(weekStart).plusWeeks(page.toLong()), weekStart)
}

/** The day to select after moving to another month: today when it is there, else the same day of the month. */
fun dayInMonth(month: YearMonth, selected: LocalDate, today: LocalDate): LocalDate =
    if (YearMonth.from(today) == month) today else month.atDay(minOf(selected.dayOfMonth, month.lengthOfMonth()))

/** Something on the day timeline, in minutes after the start of the user's day. */
data class TimeBlock<T>(val item: T, val start: Int, val end: Int)

data class PlacedBlock<T>(val block: TimeBlock<T>, val lane: Int, val lanes: Int)

/** Puts overlapping blocks side by side. Blocks that touch nothing get the whole width. */
fun <T> placeBlocks(blocks: List<TimeBlock<T>>): List<PlacedBlock<T>> {
    val result = mutableListOf<PlacedBlock<T>>()
    val cluster = mutableListOf<Pair<TimeBlock<T>, Int>>()
    val laneEnds = mutableListOf<Int>()
    fun flush() {
        cluster.mapTo(result) { (block, lane) -> PlacedBlock(block, lane, laneEnds.size) }
        cluster.clear()
        laneEnds.clear()
    }
    blocks.sortedWith(compareBy({ it.start }, { -it.end })).forEach { block ->
        if (laneEnds.isNotEmpty() && laneEnds.all { it <= block.start }) flush()
        val free = laneEnds.indexOfFirst { it <= block.start }
        val lane = if (free >= 0) free else laneEnds.size.also { laneEnds += 0 }
        laneEnds[lane] = block.end
        cluster += block to lane
    }
    flush()
    return result
}
