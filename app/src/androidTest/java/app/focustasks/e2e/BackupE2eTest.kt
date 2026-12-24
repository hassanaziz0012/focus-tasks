package app.focustasks.e2e

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import app.focustasks.core.nav.BackupDest
import app.focustasks.core.nav.TopLevel
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.feature.backup.BackupTags
import app.focustasks.feature.settings.MoreTags
import app.focustasks.testing.seedTestData
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** Export and restore through the screen. The system file picker's answer is stubbed with a file of our own. */
class BackupE2eTest : E2eTest() {
    private val file: File by lazy { File(context.cacheDir, "e2e.ftbackup").apply { delete() } }

    override suspend fun prepare() {
        container.seedTestData()
    }

    @After
    fun releaseIntents() = Intents.release()

    private fun dump() = runBlocking { container.database.dumpDao().dump() }

    @Test
    fun backupAndRestore() {
        Intents.init()
        val answer = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(answer)
        intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(answer)
        val before = dump()

        compose.onNodeWithTag(TopLevel.MORE.testTag).performClick()
        waitForTag(MoreTags.entry(BackupDest))
        compose.onNodeWithTag(MoreTags.entry(BackupDest)).performScrollTo().performClick()
        waitForTag(BackupTags.EXPORT)
        compose.onNodeWithTag(BackupTags.EXPORT).performClick()
        waitForTag(BackupTags.MESSAGE)

        runBlocking {
            container.tasks.delete(before.tasks.map { it.id }.toSet())
            container.sessions.delete(before.focusSessions.first().id)
        }
        compose.onNodeWithTag(BackupTags.IMPORT).performScrollTo().performClick()
        waitForTag(CommonTags.CONFIRM)
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()

        compose.waitUntil(10_000) { dump() == before }
        assertEquals(before, dump())
    }
}
