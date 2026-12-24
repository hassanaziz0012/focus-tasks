package app.focustasks.data.repo

import androidx.room.withTransaction
import app.focustasks.core.TimeSource
import app.focustasks.data.db.AchievementEntity
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.HandledRunEntity
import app.focustasks.data.db.PlantEntity
import app.focustasks.data.db.RewardEntryEntity
import app.focustasks.data.db.RewardKind
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Storage of plants, points and achievements. The rules live in the rewards feature. */
class RewardRepository(private val db: AppDatabase, private val time: TimeSource) {
    private val dao = db.rewardDao()

    fun observeGrowingPlant(): Flow<PlantEntity?> = dao.observeGrowing()
    fun observeForest(): Flow<List<PlantEntity>> = dao.observeForest()
    fun observeLog(limit: Int = 500): Flow<List<RewardEntryEntity>> = dao.observeLog(limit)
    fun observeUncollected(): Flow<List<RewardEntryEntity>> = dao.observeUncollected()
    fun observeCollectedPoints(): Flow<Int> = dao.observeCollectedPoints()
    fun observeAchievements(): Flow<List<AchievementEntity>> = dao.observeAchievements()
    suspend fun getGrowingPlant(): PlantEntity? = dao.getGrowing()

    /** Days with an award of this kind, newest first, for streaks. */
    suspend fun daysWith(kind: RewardKind): List<LocalDate> = dao.getDays(kind)

    /** False when [key] was awarded before. */
    suspend fun award(key: String, kind: RewardKind, points: Int, label: String = "", at: Long = time.nowMillis()): Boolean =
        dao.insertEntry(
            RewardEntryEntity(key = key, kind = kind, points = points, label = label, day = time.dayOf(at), earnedAt = at),
        ) != -1L

    /** Collects an entry once. [grow] turns the growing plant and the points into its new state. */
    suspend fun collect(entryId: Long, grow: (PlantEntity, Int) -> PlantEntity): Boolean = db.withTransaction {
        val entry = dao.getEntry(entryId) ?: return@withTransaction false
        val plant = dao.getGrowing()
        if (dao.markCollected(entryId, time.nowMillis(), plant?.id) == 0) return@withTransaction false
        plant?.let { dao.updatePlant(grow(it, entry.points)) }
        true
    }

    suspend fun plant(plant: PlantEntity): Long = dao.insertPlant(plant)

    /** Adds the withered plant of a given-up run. False when that run already has one. */
    suspend fun wither(runKey: String, plant: PlantEntity): Boolean = db.withTransaction {
        val first = db.sessionDao().markHandled(HandledRunEntity("withered:$runKey", time.nowMillis())) != -1L
        if (first) dao.insertPlant(plant)
        first
    }

    suspend fun updatePlant(plant: PlantEntity) = dao.updatePlant(plant)
    suspend fun removePlant(id: Long) = dao.deletePlant(id)

    /** False when it was already unlocked. */
    suspend fun unlock(achievementId: String): Boolean =
        dao.insertAchievement(AchievementEntity(achievementId, time.nowMillis())) != -1L

    suspend fun markSeen(achievementId: String) = dao.markAchievementSeen(achievementId)
}
