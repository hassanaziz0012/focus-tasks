package app.focustasks.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.serialization.Serializable

/** All rows of all tables, in an order that satisfies the foreign keys. A new table must be added here. */
@Serializable
data class DatabaseDump(
    val folders: List<FolderEntity> = emptyList(),
    val projects: List<ProjectEntity> = emptyList(),
    val tasks: List<TaskEntity> = emptyList(),
    val subtasks: List<SubtaskEntity> = emptyList(),
    val taskReminders: List<TaskReminderEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val taskTags: List<TaskTagCrossRef> = emptyList(),
    val viewPrefs: List<ViewPrefsEntity> = emptyList(),
    val focusSessions: List<FocusSessionEntity> = emptyList(),
    val goals: List<GoalEntity> = emptyList(),
    val strictApps: List<StrictAppEntity> = emptyList(),
    val habits: List<HabitEntity> = emptyList(),
    val habitReminders: List<HabitReminderEntity> = emptyList(),
    val habitCheckIns: List<HabitCheckInEntity> = emptyList(),
    val plants: List<PlantEntity> = emptyList(),
    val rewardEntries: List<RewardEntryEntity> = emptyList(),
    val achievements: List<AchievementEntity> = emptyList(),
    val handledRuns: List<HandledRunEntity> = emptyList(),
)

/** Whole-database read and replace, for backup and restore. */
@Dao
abstract class DumpDao {
    @Transaction
    open suspend fun dump(): DatabaseDump = DatabaseDump(
        folders = getFolders(),
        projects = getProjects(),
        tasks = getTasks(),
        subtasks = getSubtasks(),
        taskReminders = getTaskReminders(),
        tags = getTags(),
        taskTags = getTaskTags(),
        viewPrefs = getViewPrefs(),
        focusSessions = getFocusSessions(),
        goals = getGoals(),
        strictApps = getStrictApps(),
        habits = getHabits(),
        habitReminders = getHabitReminders(),
        habitCheckIns = getHabitCheckIns(),
        plants = getPlants(),
        rewardEntries = getRewardEntries(),
        achievements = getAchievements(),
        handledRuns = getHandledRuns(),
    )

    /** Replaces everything, ids included. Rolls back when a row is invalid. */
    @Transaction
    open suspend fun replaceAll(dump: DatabaseDump) {
        clearHandledRuns()
        clearAchievements()
        clearRewardEntries()
        clearPlants()
        clearHabitCheckIns()
        clearHabitReminders()
        clearHabits()
        clearStrictApps()
        clearGoals()
        clearFocusSessions()
        clearViewPrefs()
        clearTaskTags()
        clearTags()
        clearTaskReminders()
        clearSubtasks()
        clearTasks()
        clearProjects()
        clearFolders()
        insertFolders(dump.folders)
        insertProjects(dump.projects)
        insertTasks(dump.tasks)
        insertSubtasks(dump.subtasks)
        insertTaskReminders(dump.taskReminders)
        insertTags(dump.tags)
        insertTaskTags(dump.taskTags)
        insertViewPrefs(dump.viewPrefs)
        insertFocusSessions(dump.focusSessions)
        insertGoals(dump.goals)
        insertStrictApps(dump.strictApps)
        insertHabits(dump.habits)
        insertHabitReminders(dump.habitReminders)
        insertHabitCheckIns(dump.habitCheckIns)
        insertPlants(dump.plants)
        insertRewardEntries(dump.rewardEntries)
        insertAchievements(dump.achievements)
        insertHandledRuns(dump.handledRuns)
    }

    @Query("SELECT * FROM folders")
    protected abstract suspend fun getFolders(): List<FolderEntity>

    @Query("DELETE FROM folders")
    protected abstract suspend fun clearFolders()

    @Insert
    protected abstract suspend fun insertFolders(rows: List<FolderEntity>)

    @Query("SELECT * FROM projects")
    protected abstract suspend fun getProjects(): List<ProjectEntity>

    @Query("DELETE FROM projects")
    protected abstract suspend fun clearProjects()

    @Insert
    protected abstract suspend fun insertProjects(rows: List<ProjectEntity>)

    @Query("SELECT * FROM tasks")
    protected abstract suspend fun getTasks(): List<TaskEntity>

    @Query("DELETE FROM tasks")
    protected abstract suspend fun clearTasks()

    @Insert
    protected abstract suspend fun insertTasks(rows: List<TaskEntity>)

    @Query("SELECT * FROM subtasks")
    protected abstract suspend fun getSubtasks(): List<SubtaskEntity>

    @Query("DELETE FROM subtasks")
    protected abstract suspend fun clearSubtasks()

    @Insert
    protected abstract suspend fun insertSubtasks(rows: List<SubtaskEntity>)

    @Query("SELECT * FROM task_reminders")
    protected abstract suspend fun getTaskReminders(): List<TaskReminderEntity>

    @Query("DELETE FROM task_reminders")
    protected abstract suspend fun clearTaskReminders()

    @Insert
    protected abstract suspend fun insertTaskReminders(rows: List<TaskReminderEntity>)

    @Query("SELECT * FROM tags")
    protected abstract suspend fun getTags(): List<TagEntity>

    @Query("DELETE FROM tags")
    protected abstract suspend fun clearTags()

    @Insert
    protected abstract suspend fun insertTags(rows: List<TagEntity>)

    @Query("SELECT * FROM task_tags")
    protected abstract suspend fun getTaskTags(): List<TaskTagCrossRef>

    @Query("DELETE FROM task_tags")
    protected abstract suspend fun clearTaskTags()

    @Insert
    protected abstract suspend fun insertTaskTags(rows: List<TaskTagCrossRef>)

    @Query("SELECT * FROM view_prefs")
    protected abstract suspend fun getViewPrefs(): List<ViewPrefsEntity>

    @Query("DELETE FROM view_prefs")
    protected abstract suspend fun clearViewPrefs()

    @Insert
    protected abstract suspend fun insertViewPrefs(rows: List<ViewPrefsEntity>)

    @Query("SELECT * FROM focus_sessions")
    protected abstract suspend fun getFocusSessions(): List<FocusSessionEntity>

    @Query("DELETE FROM focus_sessions")
    protected abstract suspend fun clearFocusSessions()

    @Insert
    protected abstract suspend fun insertFocusSessions(rows: List<FocusSessionEntity>)

    @Query("SELECT * FROM goals")
    protected abstract suspend fun getGoals(): List<GoalEntity>

    @Query("DELETE FROM goals")
    protected abstract suspend fun clearGoals()

    @Insert
    protected abstract suspend fun insertGoals(rows: List<GoalEntity>)

    @Query("SELECT * FROM strict_apps")
    protected abstract suspend fun getStrictApps(): List<StrictAppEntity>

    @Query("DELETE FROM strict_apps")
    protected abstract suspend fun clearStrictApps()

    @Insert
    protected abstract suspend fun insertStrictApps(rows: List<StrictAppEntity>)

    @Query("SELECT * FROM habits")
    protected abstract suspend fun getHabits(): List<HabitEntity>

    @Query("DELETE FROM habits")
    protected abstract suspend fun clearHabits()

    @Insert
    protected abstract suspend fun insertHabits(rows: List<HabitEntity>)

    @Query("SELECT * FROM habit_reminders")
    protected abstract suspend fun getHabitReminders(): List<HabitReminderEntity>

    @Query("DELETE FROM habit_reminders")
    protected abstract suspend fun clearHabitReminders()

    @Insert
    protected abstract suspend fun insertHabitReminders(rows: List<HabitReminderEntity>)

    @Query("SELECT * FROM habit_checkins")
    protected abstract suspend fun getHabitCheckIns(): List<HabitCheckInEntity>

    @Query("DELETE FROM habit_checkins")
    protected abstract suspend fun clearHabitCheckIns()

    @Insert
    protected abstract suspend fun insertHabitCheckIns(rows: List<HabitCheckInEntity>)

    @Query("SELECT * FROM plants")
    protected abstract suspend fun getPlants(): List<PlantEntity>

    @Query("DELETE FROM plants")
    protected abstract suspend fun clearPlants()

    @Insert
    protected abstract suspend fun insertPlants(rows: List<PlantEntity>)

    @Query("SELECT * FROM reward_entries")
    protected abstract suspend fun getRewardEntries(): List<RewardEntryEntity>

    @Query("DELETE FROM reward_entries")
    protected abstract suspend fun clearRewardEntries()

    @Insert
    protected abstract suspend fun insertRewardEntries(rows: List<RewardEntryEntity>)

    @Query("SELECT * FROM achievements")
    protected abstract suspend fun getAchievements(): List<AchievementEntity>

    @Query("DELETE FROM achievements")
    protected abstract suspend fun clearAchievements()

    @Insert
    protected abstract suspend fun insertAchievements(rows: List<AchievementEntity>)

    @Query("SELECT * FROM handled_runs")
    protected abstract suspend fun getHandledRuns(): List<HandledRunEntity>

    @Query("DELETE FROM handled_runs")
    protected abstract suspend fun clearHandledRuns()

    @Insert
    protected abstract suspend fun insertHandledRuns(rows: List<HandledRunEntity>)
}
