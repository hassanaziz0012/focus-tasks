package app.focustasks.feature.strict

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.data.settings.StrictRule
import app.focustasks.data.settings.StrictSettings
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.testing.TestContainer
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StrictModuleTest {
    @Test
    fun `starting the app is enough to guard a focus that is already running`() = TestContainer().use { test ->
        runBlocking {
            val container = test.app
            container.settings.update { it.copy(strict = StrictSettings().withRule(StrictRule.STAY_IN_APP, true)) }
            test.timer.start(TimerPhase.FOCUS)
            val guard = container.strictModule.guard
            assertFalse(guard.status.value.active)
            container.strictModule.onAppStart()
            withTimeout(5_000) { guard.status.first { it.active } }
            test.timer.finishPhase()
            withTimeout(5_000) { guard.status.first { !it.active } }
            // Before the database closes.
            container.appScope.coroutineContext.job.cancelAndJoin()
        }
    }
}
