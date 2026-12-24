package app.focustasks.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.AppDispatchers
import app.focustasks.core.AppJson
import app.focustasks.core.FileJsonStoreFactory
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.StoredSettingsRepository
import app.focustasks.data.settings.ThemeScheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun open(name: String) = StoredSettingsRepository(
        FileJsonStoreFactory(context, AppDispatchers()).create(name, AppSettings.serializer(), AppSettings()),
    )

    @Test
    fun `changes are visible at once and written to disk`() = runBlocking {
        val repository = open("written")
        repository.update { it.copy(timer = it.timer.copy(pomodoroMinutes = 50)) }
        assertEquals(50, repository.settings.value.timer.pomodoroMinutes)
        val file = File(context.filesDir, "datastore/written.json")
        assertEquals(50, AppJson.decodeFromString(AppSettings.serializer(), file.readText()).timer.pomodoroMinutes)
    }

    @Test
    fun `old and unknown values fall back to defaults`() {
        File(context.filesDir, "datastore").mkdirs()
        File(context.filesDir, "datastore/old.json")
            .writeText("""{"appearance":{"scheme":"GONE","amoledBlack":true},"removedSection":{"a":1}}""")
        val settings = open("old").settings.value
        assertEquals(ThemeScheme.MARIGOLD, settings.appearance.scheme)
        assertEquals(true, settings.appearance.amoledBlack)
        assertEquals(25, settings.timer.pomodoroMinutes)
    }

    @Test
    fun `a corrupt file becomes the defaults`() {
        File(context.filesDir, "datastore").mkdirs()
        File(context.filesDir, "datastore/corrupt.json").writeText("not json")
        assertEquals(AppSettings(), open("corrupt").settings.value)
    }
}
