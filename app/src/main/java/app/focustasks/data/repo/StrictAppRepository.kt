package app.focustasks.data.repo

import androidx.room.withTransaction
import app.focustasks.core.TimeSource
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.AppListType
import app.focustasks.data.db.StrictAppEntity
import kotlinx.coroutines.flow.Flow

class StrictAppRepository(private val db: AppDatabase, private val time: TimeSource) {
    private val dao = db.strictAppDao()

    fun observe(type: AppListType): Flow<List<StrictAppEntity>> = dao.observe(type)

    suspend fun set(packageName: String, label: String, type: AppListType, listed: Boolean) {
        if (listed) {
            dao.upsert(StrictAppEntity(packageName, type, label, time.nowMillis()))
        } else {
            dao.delete(packageName, type)
        }
    }

    /** Adds or removes many apps (package name to label) at once. */
    suspend fun setAll(apps: Map<String, String>, type: AppListType, listed: Boolean) = db.withTransaction {
        apps.forEach { (packageName, label) -> set(packageName, label, type, listed) }
    }
}
