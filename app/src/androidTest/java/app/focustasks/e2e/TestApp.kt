package app.focustasks.e2e

import android.app.Application
import android.app.Instrumentation
import android.content.Context
import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner
import app.focustasks.core.ContainerOverrides
import app.focustasks.core.FocusTasksApp
import app.focustasks.core.SystemTimeSource
import app.focustasks.core.TimeSource
import java.time.ZoneId

/**
 * The real app with test overrides. The container is created with the process, before any test code, so these come
 * from instrumentation arguments:
 *
 *     -e millisPerMinute 200        every timer "minute" takes 200 ms
 *     -e updateApiBaseUrl http://127.0.0.1:8099
 *
 * The defaults suit the whole suite: fast timers, and an updater that never leaves the device. The database and
 * settings are the app's real files, because restart tests need them; `E2eTest` clears them before each test.
 */
class TestApp : FocusTasksApp() {
    override fun createOverrides(): ContainerOverrides {
        clock = SwitchableTimeSource(SystemTimeSource(this) { container.settings.settings.value.general.dayStartMinutes })
        return ContainerOverrides(
            time = clock,
            millisPerMinute = arguments.getString("millisPerMinute")?.toLong() ?: 200,
            updateApiBaseUrl = arguments.getString("updateApiBaseUrl") ?: "http://127.0.0.1:$FAKE_GITHUB_PORT",
        )
    }

    companion object {
        /** Port of the fake GitHub that updater tests start on the device. */
        const val FAKE_GITHUB_PORT = 8099

        /** Instrumentation arguments, set by the runner. */
        internal var arguments: Bundle = Bundle.EMPTY

        /** The app's clock. `TestApp.clock.use(FakeTimeSource())` takes it over; `E2eTest` gives it back. */
        lateinit var clock: SwitchableTimeSource
            private set
    }
}

/** Real alarms keep following the real clock, so only fake the time for screens that show dates. */
class SwitchableTimeSource(private val real: TimeSource) : TimeSource {
    @Volatile
    private var current = real

    fun use(time: TimeSource) {
        current = time
    }

    fun useReal() = use(real)

    override fun nowMillis(): Long = current.nowMillis()
    override fun elapsedRealtime(): Long = current.elapsedRealtime()
    override fun bootCount(): Int = current.bootCount()
    override fun zone(): ZoneId = current.zone()
    override fun dayStartMinutes(): Int = current.dayStartMinutes()
}

/** The instrumentation runner named in `app/build.gradle.kts`: starts [TestApp] instead of the real application. */
class FocusTasksTestRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: Bundle) {
        TestApp.arguments = arguments
        super.onCreate(arguments)
    }

    override fun newApplication(loader: ClassLoader, className: String, context: Context): Application =
        Instrumentation.newApplication(TestApp::class.java, context)
}
