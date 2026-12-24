package app.focustasks.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    version = 1,
    exportSchema = true,
    entities = [
        FolderEntity::class,
        ProjectEntity::class,
        TaskEntity::class,
        SubtaskEntity::class,
        TaskReminderEntity::class,
        TagEntity::class,
        TaskTagCrossRef::class,
        ViewPrefsEntity::class,
        FocusSessionEntity::class,
        HandledRunEntity::class,
        GoalEntity::class,
        StrictAppEntity::class,
        HabitEntity::class,
        HabitReminderEntity::class,
        HabitCheckInEntity::class,
        PlantEntity::class,
        RewardEntryEntity::class,
        AchievementEntity::class,
    ],
    views = [TaskFocusView::class],
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun taskDao(): TaskDao
    abstract fun tagDao(): TagDao
    abstract fun sessionDao(): SessionDao
    abstract fun goalDao(): GoalDao
    abstract fun strictAppDao(): StrictAppDao
    abstract fun habitDao(): HabitDao
    abstract fun rewardDao(): RewardDao
    abstract fun dumpDao(): DumpDao

    companion object {
        const val FILE_NAME = "focus-tasks.db"

        /** Never use destructive migrations: updates must keep the user's data. */
        val MIGRATIONS: Array<Migration> = emptyArray()

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, FILE_NAME).configure().build()

        fun createInMemory(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().configure().build()

        private fun Builder<AppDatabase>.configure() = addMigrations(*MIGRATIONS).addCallback(SeedInbox)
    }
}

/** Every database has the inbox, so a task always has a project. */
private object SeedInbox : RoomDatabase.Callback() {
    private const val INBOX_COLOR = 0xFFB67600.toInt()

    override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            INSERT INTO projects (id, name, color, icon, note, sortOrder, isInbox, status, createdAt)
            VALUES (${ProjectEntity.INBOX_ID}, 'Tasks', $INBOX_COLOR, 'inbox', '', 0, 1, 'ACTIVE',
                CAST(strftime('%s', 'now') AS INTEGER) * 1000)
            """.trimIndent(),
        )
    }
}
