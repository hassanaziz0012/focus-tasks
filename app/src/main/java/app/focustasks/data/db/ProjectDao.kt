package app.focustasks.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY isInbox DESC, sortOrder, id")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE status = :status ORDER BY isInbox DESC, sortOrder, id")
    fun observeByStatus(status: ProjectStatus): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observe(id: Long): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun get(id: Long): ProjectEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), 0) + 1 FROM projects")
    suspend fun nextSortOrder(): Long

    @Insert
    suspend fun insert(project: ProjectEntity): Long

    @Update
    suspend fun update(project: ProjectEntity)

    @Query("UPDATE projects SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun setSortOrder(id: Long, sortOrder: Long)

    @Query("UPDATE projects SET folderId = :folderId WHERE id = :id")
    suspend fun setFolder(id: Long, folderId: Long?)

    @Query("UPDATE projects SET status = :status, statusChangedAt = :at WHERE id = :id AND isInbox = 0")
    suspend fun setStatus(id: Long, status: ProjectStatus, at: Long)

    /** Cascades to its tasks. Sessions stay, see [FocusSessionEntity]. */
    @Query("DELETE FROM projects WHERE id = :id AND isInbox = 0")
    suspend fun delete(id: Long)

    @Query("DELETE FROM projects WHERE folderId = :folderId AND isInbox = 0")
    suspend fun deleteInFolder(folderId: Long)

    @Query(
        """
        SELECT projectId,
               SUM(completedAt IS NULL) AS openTasks,
               SUM(completedAt IS NOT NULL) AS completedTasks,
               SUM(CASE WHEN completedAt IS NULL THEN estimatedPomodoros ELSE 0 END) AS estimatedPomodoros,
               SUM(CASE WHEN completedAt IS NULL AND pomodoroMinutes IS NOT NULL
                   THEN estimatedPomodoros * pomodoroMinutes ELSE 0 END) AS customLengthMinutes,
               SUM(CASE WHEN completedAt IS NULL AND pomodoroMinutes IS NULL
                   THEN estimatedPomodoros ELSE 0 END) AS defaultLengthPomodoros
        FROM tasks WHERE deletedAt IS NULL GROUP BY projectId
        """,
    )
    fun observeCounts(): Flow<List<ProjectCounts>>

    @Query("SELECT * FROM folders ORDER BY sortOrder, id")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Transaction
    @Query("SELECT * FROM folders ORDER BY sortOrder, id")
    fun observeFoldersWithProjects(): Flow<List<FolderWithProjects>>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun getFolder(id: Long): FolderEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), 0) + 1 FROM folders")
    suspend fun nextFolderSortOrder(): Long

    @Insert
    suspend fun insertFolder(folder: FolderEntity): Long

    @Update
    suspend fun updateFolder(folder: FolderEntity)

    @Query("UPDATE folders SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun setFolderSortOrder(id: Long, sortOrder: Long)

    @Query("UPDATE folders SET collapsed = :collapsed WHERE id = :id")
    suspend fun setCollapsed(id: Long, collapsed: Boolean)

    /** Its projects stay and lose their folder. */
    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteFolder(id: Long)
}
