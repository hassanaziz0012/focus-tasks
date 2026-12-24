package app.focustasks.core.nav

import kotlinx.serialization.Serializable

/** Every screen of the app. Arguments are ids or `TaskScope.key` / ISO date strings; null means "new" or "none". */
sealed interface Dest

/** A destination on the navigation bar. */
sealed interface TopLevelDest : Dest

// feature/tasks
@Serializable data object TasksDest : TopLevelDest
@Serializable data object CalendarDest : TopLevelDest
@Serializable data class TaskListDest(val scope: String) : Dest
@Serializable data class TaskDetailDest(val taskId: Long) : Dest
@Serializable data object TaskSearchDest : Dest
@Serializable data class QuickAddDest(val scope: String? = null, val date: String? = null, val startMinute: Int? = null) : Dest
@Serializable data class ProjectEditorDest(val projectId: Long? = null, val folderId: Long? = null) : Dest
@Serializable data class FolderEditorDest(val folderId: Long? = null) : Dest
@Serializable data object TagsDest : Dest
@Serializable data object ArchivedProjectsDest : Dest
@Serializable data object TaskSettingsDest : Dest

// feature/timer
@Serializable data object TimerDest : TopLevelDest
@Serializable data object FullScreenTimerDest : Dest
@Serializable data object TimerSettingsDest : Dest

// feature/sound
@Serializable data object SoundSettingsDest : Dest
@Serializable data object AmbientSoundDest : Dest

// feature/strict
@Serializable data object StrictSettingsDest : Dest
@Serializable data object StrictAppsDest : Dest

// feature/rewards
@Serializable data object ForestDest : Dest
@Serializable data object SpeciesDest : Dest
@Serializable data object RewardLogDest : Dest
@Serializable data object AchievementsDest : Dest

// feature/habits
@Serializable data object HabitsDest : Dest
@Serializable data class HabitDetailDest(val habitId: Long) : Dest
@Serializable data class HabitEditorDest(val habitId: Long? = null) : Dest

// feature/reports
@Serializable data object ReportsDest : TopLevelDest
@Serializable data object FocusRecordsDest : Dest
@Serializable data class RecordEditorDest(val sessionId: Long? = null, val date: String? = null) : Dest
@Serializable data object GoalsDest : Dest

// feature/settings
@Serializable data object MoreDest : TopLevelDest
@Serializable data object GeneralSettingsDest : Dest
@Serializable data object AppearanceDest : Dest
@Serializable data object NotificationSettingsDest : Dest
@Serializable data object PermissionsDest : Dest
@Serializable data object AboutDest : Dest
@Serializable data object LicensesDest : Dest

// feature/backup and feature/update
@Serializable data object BackupDest : Dest
@Serializable data object UpdatesDest : Dest
