package app.focustasks.testing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.focustasks.core.AppContainer
import app.focustasks.core.AppDispatchers
import app.focustasks.core.ContainerOverrides
import app.focustasks.core.FocusTasksApp
import app.focustasks.core.InMemoryJsonStoreFactory
import app.focustasks.core.JsonStoreFactory
import app.focustasks.data.db.AppDatabase
import app.focustasks.domain.timer.FakeFocusController
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * A real [AppContainer] on fakes: in-memory database and settings, a clock that stands still and, unless
 * [fakeTimer] is false, a [FakeFocusController]. [close] it after the test.
 */
class TestContainer(
    val clock: FakeTimeSource = FakeTimeSource(),
    fakeTimer: Boolean = true,
    dispatcher: CoroutineDispatcher = UnconfinedTestDispatcher(),
    stores: JsonStoreFactory = InMemoryJsonStoreFactory(),
    updateApiBaseUrl: String = "http://127.0.0.1:1",
    /** Pass one, together with [clock] and [stores], to start a second "process" on the same data. */
    database: (Context) -> AppDatabase = AppDatabase::createInMemory,
) : AutoCloseable {
    val app: AppContainer
    val timer: FakeFocusController = FakeFocusController(clock, observers = { app.focusObservers })

    init {
        app = AppContainer(
            context = ApplicationProvider.getApplicationContext<Context>(),
            overrides = ContainerOverrides(
                time = clock,
                dispatchers = AppDispatchers(dispatcher, dispatcher, dispatcher),
                database = database,
                stores = stores,
                focusController = if (fakeTimer) timer else null,
                updateApiBaseUrl = updateApiBaseUrl,
            ),
        )
    }

    override fun close() = app.database.close()
}

/** What Robolectric starts instead of the real app: `context.appContainer` is on fakes and nothing runs at start. */
class RobolectricTestApp : FocusTasksApp() {
    override fun startWork() = Unit

    override fun createOverrides(): ContainerOverrides {
        val clock = FakeTimeSource()
        return ContainerOverrides(
            time = clock,
            database = AppDatabase::createInMemory,
            stores = InMemoryJsonStoreFactory(),
            // The real one would cancel the alarms and notifications of the container under test.
            focusController = FakeFocusController(clock),
            updateApiBaseUrl = "http://127.0.0.1:1",
        )
    }
}
