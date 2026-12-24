@file:UseSerializers(LocalDateSerializer::class)

package app.focustasks.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.focustasks.data.LocalDateSerializer
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

enum class RewardKind { FOCUS, TASK_COMPLETED, DAILY_USE, STREAK, GOAL, HABIT, ACHIEVEMENT }

/** A plant that is growing ([grownAt] null, at most one) or stands in the forest. */
@Serializable
@Entity(tableName = "plants")
data class PlantEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Key of the species in the rewards catalogue. */
    val species: String,
    val points: Int = 0,
    /** Points it needs to be fully grown, fixed when planted. */
    val pointsToGrow: Int,
    val plantedAt: Long,
    val grownAt: Long? = null,
    /** Place in the forest, chosen when grown. */
    val position: Int = 0,
)

/**
 * The points ledger. [key] names the cause ("session:42", "task:7:2026-12-24", "daily:2026-12-24") and is
 * unique, so nothing is awarded twice, even after editing or restoring.
 */
@Serializable
@Entity(
    tableName = "reward_entries",
    foreignKeys = [ForeignKey(PlantEntity::class, ["id"], ["plantId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("key", unique = true), Index("plantId"), Index("collectedAt"), Index("day")],
)
data class RewardEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val kind: RewardKind,
    val points: Int,
    /** What earned it, as shown in the log (task title, streak length...). */
    val label: String = "",
    val day: LocalDate,
    val earnedAt: Long,
    /** Null while it waits to be tapped in the garden. */
    val collectedAt: Long? = null,
    /** The plant that received the points. */
    val plantId: Long? = null,
)

@Serializable
@Entity(tableName = "achievements")
data class AchievementEntity(
    /** Key in the achievement catalogue. */
    @PrimaryKey val id: String,
    val unlockedAt: Long,
    val seen: Boolean = false,
)
