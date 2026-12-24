package app.focustasks.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

data class FocusTotals(val focusedMillis: Long, val pomodoros: Int)

@Dao
interface SessionDao {
    /** -1 when it was handled before. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markHandled(run: HandledRunEntity): Long

    /** Every session, breaks and abandoned ones included, that overlaps [from, to). Oldest first. */
    @Query("SELECT * FROM focus_sessions WHERE startAt < :to AND endAt > :from ORDER BY startAt, id")
    fun observeOverlapping(from: Long, to: Long): Flow<List<FocusSessionEntity>>

    /** Focus phases only, newest first. */
    @Query("SELECT * FROM focus_sessions WHERE kind = 'FOCUS' ORDER BY startAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<FocusSessionEntity>>

    @Query("SELECT * FROM focus_sessions WHERE taskId = :taskId AND kind = 'FOCUS' ORDER BY startAt DESC")
    fun observeByTask(taskId: Long): Flow<List<FocusSessionEntity>>

    /** Kept focus time of sessions that started in [from, to). */
    @Query(
        """
        SELECT COALESCE(SUM(focusedMillis), 0) AS focusedMillis,
               COALESCE(SUM(status = 'COMPLETED' AND mode = 'POMODORO'), 0) AS pomodoros
        FROM focus_sessions
        WHERE kind = 'FOCUS' AND status != 'ABANDONED' AND startAt >= :from AND startAt < :to
        """,
    )
    fun observeTotals(from: Long, to: Long): Flow<FocusTotals>

    @Query("SELECT * FROM focus_sessions WHERE id = :id")
    fun observe(id: Long): Flow<FocusSessionEntity?>

    @Query("SELECT * FROM focus_sessions WHERE id = :id")
    suspend fun get(id: Long): FocusSessionEntity?

    @Query("SELECT * FROM focus_sessions WHERE runId = :runId")
    suspend fun getByRunId(runId: String): FocusSessionEntity?

    @Query("SELECT * FROM focus_sessions ORDER BY startAt")
    suspend fun getAll(): List<FocusSessionEntity>

    @Query("SELECT MIN(startAt) FROM focus_sessions")
    suspend fun firstStart(): Long?

    /** Returns -1 when its runId is already recorded. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(session: FocusSessionEntity): Long

    @Update
    suspend fun update(session: FocusSessionEntity)

    @Query("DELETE FROM focus_sessions WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals ORDER BY effectiveFrom, id")
    fun observeAll(): Flow<List<GoalEntity>>

    @Query(
        """
        DELETE FROM goals WHERE metric = :metric AND period = :period
        AND projectId IS :projectId AND effectiveFrom = :effectiveFrom
        """,
    )
    suspend fun deleteFrom(metric: GoalMetric, period: GoalPeriod, projectId: Long?, effectiveFrom: LocalDate)

    @Insert
    suspend fun insert(goal: GoalEntity): Long

    /** Replaces a change made on the same day. */
    @Transaction
    suspend fun set(goal: GoalEntity): Long {
        deleteFrom(goal.metric, goal.period, goal.projectId, goal.effectiveFrom)
        return insert(goal)
    }
}

@Dao
interface StrictAppDao {
    @Query("SELECT * FROM strict_apps WHERE listType = :type ORDER BY label COLLATE NOCASE")
    fun observe(type: AppListType): Flow<List<StrictAppEntity>>

    @Upsert
    suspend fun upsert(app: StrictAppEntity)

    @Query("DELETE FROM strict_apps WHERE packageName = :packageName AND listType = :type")
    suspend fun delete(packageName: String, type: AppListType)
}

@Dao
interface HabitDao {
    @Transaction
    @Query("SELECT * FROM habits WHERE archivedAt IS NULL ORDER BY sortOrder, id")
    fun observeActive(): Flow<List<HabitWithReminders>>

    @Transaction
    @Query("SELECT * FROM habits WHERE archivedAt IS NOT NULL ORDER BY archivedAt DESC")
    fun observeArchived(): Flow<List<HabitWithReminders>>

    @Transaction
    @Query("SELECT * FROM habits WHERE id = :id")
    fun observe(id: Long): Flow<HabitWithReminders?>

    @Transaction
    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun get(id: Long): HabitWithReminders?

    @Query("SELECT COALESCE(MAX(sortOrder), 0) + 1 FROM habits")
    suspend fun nextSortOrder(): Long

    @Insert
    suspend fun insert(habit: HabitEntity): Long

    @Update
    suspend fun update(habit: HabitEntity)

    @Query("UPDATE habits SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun setSortOrder(id: Long, sortOrder: Long)

    @Query("UPDATE habits SET archivedAt = :at WHERE id = :id")
    suspend fun setArchived(id: Long, at: Long?)

    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert
    suspend fun insertReminders(reminders: List<HabitReminderEntity>)

    @Query("DELETE FROM habit_reminders WHERE habitId = :habitId")
    suspend fun deleteReminders(habitId: Long)

    @Query("SELECT * FROM habit_checkins WHERE habitId = :habitId ORDER BY date")
    fun observeCheckIns(habitId: Long): Flow<List<HabitCheckInEntity>>

    @Query("SELECT * FROM habit_checkins WHERE date BETWEEN :from AND :to ORDER BY date")
    fun observeCheckIns(from: LocalDate, to: LocalDate): Flow<List<HabitCheckInEntity>>

    @Query("SELECT * FROM habit_checkins WHERE habitId = :habitId AND date = :date")
    suspend fun getCheckIn(habitId: Long, date: LocalDate): HabitCheckInEntity?

    @Upsert
    suspend fun upsertCheckIn(checkIn: HabitCheckInEntity)

    @Query("DELETE FROM habit_checkins WHERE habitId = :habitId AND date = :date")
    suspend fun deleteCheckIn(habitId: Long, date: LocalDate)
}

@Dao
interface RewardDao {
    @Query("SELECT * FROM plants WHERE grownAt IS NULL ORDER BY id DESC LIMIT 1")
    fun observeGrowing(): Flow<PlantEntity?>

    @Query("SELECT * FROM plants WHERE grownAt IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun getGrowing(): PlantEntity?

    @Query("SELECT * FROM plants WHERE grownAt IS NOT NULL ORDER BY position, id")
    fun observeForest(): Flow<List<PlantEntity>>

    @Insert
    suspend fun insertPlant(plant: PlantEntity): Long

    @Update
    suspend fun updatePlant(plant: PlantEntity)

    @Query("DELETE FROM plants WHERE id = :id")
    suspend fun deletePlant(id: Long)

    @Query("SELECT * FROM reward_entries ORDER BY earnedAt DESC, id DESC LIMIT :limit")
    fun observeLog(limit: Int): Flow<List<RewardEntryEntity>>

    @Query("SELECT * FROM reward_entries WHERE collectedAt IS NULL ORDER BY earnedAt, id")
    fun observeUncollected(): Flow<List<RewardEntryEntity>>

    @Query("SELECT COALESCE(SUM(points), 0) FROM reward_entries WHERE collectedAt IS NOT NULL")
    fun observeCollectedPoints(): Flow<Int>

    /** Returns -1 when the same cause was already rewarded. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEntry(entry: RewardEntryEntity): Long

    @Query("SELECT * FROM reward_entries WHERE id = :id")
    suspend fun getEntry(id: Long): RewardEntryEntity?

    @Query("UPDATE reward_entries SET collectedAt = :at, plantId = :plantId WHERE id = :id AND collectedAt IS NULL")
    suspend fun markCollected(id: Long, at: Long, plantId: Long?): Int

    @Query("SELECT DISTINCT day FROM reward_entries WHERE kind = :kind ORDER BY day DESC")
    suspend fun getDays(kind: RewardKind): List<LocalDate>

    @Query("SELECT * FROM achievements ORDER BY unlockedAt DESC")
    fun observeAchievements(): Flow<List<AchievementEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAchievement(achievement: AchievementEntity): Long

    @Query("UPDATE achievements SET seen = 1 WHERE id = :id")
    suspend fun markAchievementSeen(id: String)
}
