package app.focustasks.data.repo

import androidx.room.withTransaction
import app.focustasks.core.TimeSource
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.TagEntity
import app.focustasks.data.db.TagWithCount
import app.focustasks.domain.tasks.TaskScope
import kotlinx.coroutines.flow.Flow

/** Tag names are unique, ignoring case, and stored without the leading `#`. */
class TagRepository(private val db: AppDatabase, private val time: TimeSource) {
    private val dao = db.tagDao()

    fun observeTags(): Flow<List<TagEntity>> = dao.observeAll()
    fun observeTagsWithCounts(): Flow<List<TagWithCount>> = dao.observeWithCounts()
    fun observeTag(id: Long): Flow<TagEntity?> = dao.observe(id)

    /** Returns the existing tag's id when the name is taken. */
    suspend fun getOrCreate(name: String, color: Int): Long = db.withTransaction {
        val clean = clean(name)
        dao.findByName(clean)?.id
            ?: dao.insert(TagEntity(name = clean, color = color, sortOrder = dao.nextSortOrder(), createdAt = time.nowMillis()))
    }

    /** False when another tag already has the name. */
    suspend fun update(tag: TagEntity): Boolean = db.withTransaction {
        val clean = clean(tag.name)
        val other = dao.findByName(clean)
        if (other != null && other.id != tag.id) return@withTransaction false
        dao.update(tag.copy(name = clean))
        true
    }

    /** Removes the tag from its tasks; the tasks stay. */
    suspend fun delete(id: Long) = db.withTransaction {
        dao.delete(id)
        db.taskDao().deleteViewPrefs(TaskScope.Tag(id).key)
    }

    private fun clean(name: String) = name.trim().removePrefix("#").trim()
}
