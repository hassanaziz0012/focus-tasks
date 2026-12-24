@file:UseSerializers(LocalDateSerializer::class)

package app.focustasks.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import app.focustasks.data.LocalDateSerializer
import app.focustasks.data.Weekdays
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

enum class HabitSchedule { DAILY, WEEKDAYS, TIMES_PER_WEEK }

/** Which focus sessions check a habit in. The matching `linked...Id` says which one. */
enum class HabitFocusLink { NONE, ANY, PROJECT, TASK, TAG }

@Serializable
@Entity(
    tableName = "habits",
    foreignKeys = [
        ForeignKey(ProjectEntity::class, ["id"], ["linkedProjectId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(TaskEntity::class, ["id"], ["linkedTaskId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(TagEntity::class, ["id"], ["linkedTagId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("linkedProjectId"), Index("linkedTaskId"), Index("linkedTagId")],
)
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val note: String = "",
    val icon: String = "star",
    val color: Int,
    val schedule: HabitSchedule = HabitSchedule.DAILY,
    /** For [HabitSchedule.WEEKDAYS]. */
    val weekdays: Weekdays = Weekdays.All,
    /** For [HabitSchedule.TIMES_PER_WEEK]: days per week. */
    val timesPerWeek: Int = 3,
    /** Amount that makes a day done: 1 for yes/no habits, 8 for "8 glasses". */
    val targetCount: Int = 1,
    val unit: String = "",
    val startDate: LocalDate,
    val focusLink: HabitFocusLink = HabitFocusLink.NONE,
    val linkedProjectId: Long? = null,
    val linkedTaskId: Long? = null,
    val linkedTagId: Long? = null,
    /** Focused minutes that add 1 to the day's count, for linked habits. */
    val focusMinutesPerCount: Int = 25,
    val sortOrder: Long = 0,
    val archivedAt: Long? = null,
    val createdAt: Long,
)

@Serializable
@Entity(
    tableName = "habit_reminders",
    foreignKeys = [ForeignKey(HabitEntity::class, ["id"], ["habitId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("habitId")],
)
data class HabitReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val minuteOfDay: Int,
    val enabled: Boolean = true,
)

/** One row per habit and day. No row, or count 0 = not done. */
@Serializable
@Entity(
    tableName = "habit_checkins",
    primaryKeys = ["habitId", "date"],
    foreignKeys = [ForeignKey(HabitEntity::class, ["id"], ["habitId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("date")],
)
data class HabitCheckInEntity(
    val habitId: Long,
    val date: LocalDate,
    /** Added by hand. */
    val count: Int = 0,
    /** Focused time credited by a focus link; the day's total adds focusMillis / focusMinutesPerCount. */
    val focusMillis: Long = 0,
    val note: String = "",
    val updatedAt: Long,
)

data class HabitWithReminders(
    @Embedded val habit: HabitEntity,
    @Relation(parentColumn = "id", entityColumn = "habitId") val reminders: List<HabitReminderEntity> = emptyList(),
)
