package app.focustasks.feature.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import app.focustasks.data.db.AppDatabase
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Builds a database as each released schema created it, puts data in, and opens it with today's code. Fails when
 * the schema changes without a version bump and a migration, which would lose data on update.
 */
@RunWith(RobolectricTestRunner::class)
class SchemaUpgradeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val schemas = File("schemas/app.focustasks.data.db.AppDatabase")

    @Test
    fun everyExportedSchemaOpensWithItsData() {
        val versions = schemas.listFiles()!!.map { it.nameWithoutExtension.toInt() }.sorted()
        assertEquals((1..BackupFormat.DB_VERSION).toList(), versions)
        versions.forEach { version ->
            context.deleteDatabase(AppDatabase.FILE_NAME)
            create(version)
            val database = AppDatabase.create(context)
            val dump = runBlocking { database.dumpDao().dump() }
            assertEquals("Kept", dump.projects.single().name)
            assertEquals("Survives", dump.tasks.single().title)
            database.close()
        }
    }

    private fun create(version: Int) {
        val schema = Json.parseToJsonElement(File(schemas, "$version.json").readText()).jsonObject["database"]!!.jsonObject
        fun JsonObject.text(key: String) = this[key]!!.jsonPrimitive.content
        val file = context.getDatabasePath(AppDatabase.FILE_NAME).apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema["entities"]!!.jsonArray.map { it.jsonObject }.forEach { entity ->
                val table = entity.text("tableName")
                db.execSQL(entity.text("createSql").replace("\${TABLE_NAME}", table))
                entity["indices"]?.jsonArray?.forEach {
                    db.execSQL(it.jsonObject.text("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            schema["views"]?.jsonArray?.forEach {
                db.execSQL(it.jsonObject.text("createSql").replace("\${VIEW_NAME}", it.jsonObject.text("viewName")))
            }
            schema["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL("INSERT INTO projects (id, name, color, icon, note, sortOrder, isInbox, status, createdAt) VALUES (1, 'Kept', 0, 'inbox', '', 0, 1, 'ACTIVE', 0)")
            db.execSQL(
                "INSERT INTO tasks (id, projectId, title, note, priority, estimatedPomodoros, sortOrder, pinned, createdAt, updatedAt) " +
                    "VALUES (1, 1, 'Survives', '', 'NONE', 0, 0, 0, 0, 0)",
            )
            db.version = schema["version"]!!.jsonPrimitive.int
        }
    }
}
