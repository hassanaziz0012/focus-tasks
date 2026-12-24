package app.focustasks.feature.reports

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.focustasks.core.nav.RecordEditorDest
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.data.db.SessionStatus
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import app.focustasks.testing.seedTestData
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordsScreenTest : ScreenTest() {
    private val navigator = RecordingNavigator()

    private fun records() = runBlocking { container.sessions.getAll() }

    private fun editor(sessionId: Long?, date: String? = null): RecordEditorViewModel {
        show {}
        val viewModel = RecordEditorViewModel(container, sessionId, date)
        waitFor { !viewModel.state.value.loading }
        return viewModel
    }

    @Test
    fun historyOpensRecordsAndAdds() {
        runBlocking { container.seedTestData() }
        val first = records().first().id
        show { FocusRecordsRoute(navigator) }
        compose.awaitTag(RecordsTags.row(first))
        compose.onNodeWithTag(RecordsTags.row(first)).performClick()
        compose.onNodeWithTag(RecordsTags.ADD).performClick()
        assertEquals(listOf(RecordEditorDest(first), RecordEditorDest()), navigator.visited)
    }

    @Test
    fun addsARecordForATask() {
        val data = runBlocking { container.seedTestData() }
        val before = records().size
        show { RecordEditorRoute(null, null, navigator) }
        compose.awaitTag(EditorTags.TASK)
        compose.onNodeWithTag(EditorTags.TASK).performClick()
        compose.onNodeWithTag(EditorTags.option(data.laundryTask)).performClick()
        compose.onNodeWithTag(EditorTags.NOTE).performScrollTo().performTextInput("by hand")
        compose.onNodeWithTag(EditorTags.SAVE).performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); records().size == before + 1 }

        val added = records().single { it.manual }
        assertEquals(data.laundryTask, added.taskId)
        assertEquals("Do the laundry", added.taskTitle)
        assertEquals(data.homeProject, added.projectId)
        assertEquals("by hand", added.note)
        // It ends now and lasts one pomodoro.
        assertEquals(container.time.nowMillis(), added.endAt)
        assertEquals(25 * 60_000L, added.focusedMillis)
        assertTrue(added.isPomodoro)
        compose.waitForIdle()
        assertEquals(1, navigator.backCount)
    }

    @Test
    fun refusesARecordInTheFuture() {
        val viewModel = editor(null)
        viewModel.setStart(23 * 60)
        viewModel.save()
        assertEquals(RecordError.IN_FUTURE, viewModel.state.value.error)
        assertTrue(records().isEmpty())
    }

    @Test
    fun editingKeepsWhatWasNotChanged() {
        val data = runBlocking { container.seedTestData() }
        runBlocking { container.tasks.delete(setOf(data.reportTask)) }
        runBlocking { container.database.openHelper.writableDatabase.execSQL("DELETE FROM tasks WHERE id = ${data.reportTask}") }
        val old = records().first()
        assertNull(old.taskId)

        val viewModel = editor(old.id)
        viewModel.setPomodoro(false)
        viewModel.save()
        waitFor { records().any { it.id == old.id && it.status == SessionStatus.PARTIAL } }
        val saved = records().first { it.id == old.id }
        assertEquals("Write the quarterly report", saved.taskTitle)
        assertEquals(old.projectId, saved.projectId)
        assertEquals(old.startAt, saved.startAt)
        assertEquals(old.endAt, saved.endAt)
        assertEquals(SessionStatus.PARTIAL, saved.status)

        val again = editor(old.id)
        again.setDuration(50)
        again.setProject(null)
        again.save()
        waitFor { records().any { it.id == old.id && it.projectId == null } }
        val changed = records().first { it.id == old.id }
        assertEquals(50 * 60_000L, changed.focusedMillis)
        assertNull(changed.projectId)
        assertNull(changed.taskTitle)
    }

    @Test
    fun deletesAfterConfirming() {
        runBlocking { container.seedTestData() }
        val id = records().first().id
        show { RecordEditorRoute(id, null, navigator) }
        compose.awaitTag(EditorTags.DELETE)
        compose.onNodeWithTag(EditorTags.DELETE).performClick()
        compose.onNodeWithText("Delete this record?").assertIsDisplayed()
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); records().none { it.id == id } }
    }

    @Test
    fun addingForAnotherDayStartsInTheMorning() {
        val viewModel = editor(null, "2026-01-02")
        assertEquals(LocalDate.of(2026, 1, 2), viewModel.state.value.date)
        assertEquals(9 * 60, viewModel.state.value.startMinute)
    }

    @Test
    fun screenshots() {
        runBlocking { container.seedTestData() }
        val id = records().first().id
        screenshot("reports_records", prepare = { compose.awaitTag(RecordsTags.row(id)) }) { FocusRecordsRoute(navigator) }
        screenshot("reports_editor", prepare = { compose.awaitTag(EditorTags.DATE) }) { RecordEditorRoute(id, null, navigator) }
        screenshot("reports_records_empty", listOf(ScreenVariant.PhoneDark, ScreenVariant.PhoneLargeText)) {
            FocusRecordsScreen(RecordsUiState(container.time.today(), emptyList()))
        }
    }
}
