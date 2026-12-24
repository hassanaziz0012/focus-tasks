package app.focustasks.data.repo

import androidx.room.withTransaction
import app.focustasks.core.TimeSource
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.HabitCheckInEntity
import app.focustasks.data.db.HabitEntity
import app.focustasks.data.db.HabitReminderEntity
import app.focustasks.data.db.HabitWithReminders
import app.focustasks.data.db.HandledRunEntity
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

class HabitRepository(private val db: AppDatabase, private val time: TimeSource) {
    private val dao = db.habitDao()

    fun observeActive(): Flow<List<HabitWithReminders>> = dao.observeActive()
    fun observeArchived(): Flow<List<HabitWithReminders>> = dao.observeArchived()
    fun observeHabit(id: Long): Flow<HabitWithReminders?> = dao.observe(id)
    suspend fun getHabit(id: Long): HabitWithReminders? = dao.get(id)
    fun observeCheckIns(habitId: Long): Flow<List<HabitCheckInEntity>> = dao.observeCheckIns(habitId)

    /** Check-ins of all habits, both days inclusive. */
    fun observeCheckIns(from: LocalDate, to: LocalDate): Flow<List<HabitCheckInEntity>> = dao.observeCheckIns(from, to)

    /** Inserts when `habit.id` is 0, else updates. Replaces its reminder times (minutes of the day). */
    suspend fun save(habit: HabitEntity, reminderMinutes: List<Int>): Long = db.withTransaction {
        val id = if (habit.id == 0L) {
            dao.insert(habit.copy(sortOrder = dao.nextSortOrder()))
        } else {
            dao.update(habit)
            habit.id
        }
        dao.deleteReminders(id)
        dao.insertReminders(reminderMinutes.distinct().map { HabitReminderEntity(habitId = id, minuteOfDay = it) })
        id
    }

    suspend fun setArchived(id: Long, archived: Boolean) = dao.setArchived(id, if (archived) time.nowMillis() else null)
    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun reorder(idsInOrder: List<Long>) = db.withTransaction {
        idsInOrder.forEachIndexed { index, id -> dao.setSortOrder(id, index + 1L) }
    }

    /** Adds the focus time of one run to a day of all [habitIds], or to none. Repeating a run changes nothing. */
    suspend fun creditFocus(runKey: String, habitIds: Collection<Long>, date: LocalDate, focusedMillis: Long) = db.withTransaction {
        if (db.sessionDao().markHandled(HandledRunEntity("habits:$runKey", time.nowMillis())) == -1L) return@withTransaction
        habitIds.forEach { id -> updateCheckIn(id, date) { it.copy(focusMillis = it.focusMillis + focusedMillis) } }
    }

    /** Edits one day, starting from an empty check-in. A day without count, focus and note loses its row. */
    suspend fun updateCheckIn(habitId: Long, date: LocalDate, transform: (HabitCheckInEntity) -> HabitCheckInEntity) =
        db.withTransaction {
            val old = dao.getCheckIn(habitId, date) ?: HabitCheckInEntity(habitId, date, updatedAt = 0)
            val new = transform(old).copy(habitId = habitId, date = date, updatedAt = time.nowMillis())
            if (new.count <= 0 && new.focusMillis <= 0 && new.note.isBlank()) {
                dao.deleteCheckIn(habitId, date)
            } else {
                dao.upsertCheckIn(new)
            }
        }
}
