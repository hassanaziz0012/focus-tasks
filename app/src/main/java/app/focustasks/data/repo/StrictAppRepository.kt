package app.focustasks.data.repo

import app.focustasks.core.TimeSource
import app.focustasks.data.db.AppDatabase
import app.focustasks.data.db.AppListType
import app.focustasks.data.db.StrictAppEntity
import kotlinx.coroutines.flow.Flow

class StrictAppRepository(db: AppDatabase, private val time: TimeSource) {
    private val dao = db.strictAppDao()

    fun observe(type: AppListType): Flow<List<StrictAppEntity>> = dao.observe(type)

    suspend fun set(packageName: String, label: String, type: AppListType, listed: Boolean) {
        if (listed) {
            dao.upsert(StrictAppEntity(packageName, type, label, time.nowMillis()))
        } else {
            dao.delete(packageName, type)
        }
    }
}
