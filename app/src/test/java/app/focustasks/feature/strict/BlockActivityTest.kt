package app.focustasks.feature.strict

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.MainActivity
import app.focustasks.core.appContainer
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.domain.timer.TimerPhase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class BlockActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val controller get() = context.appContainer.focusController
    private lateinit var scenario: ActivityScenario<BlockActivity>

    @Before
    fun open() {
        StrictPhone(context).install("com.example.chat", "Chatter")
        runBlocking { controller.start(TimerPhase.FOCUS) }
        scenario = ActivityScenario.launch(BlockActivity.intent(context, "com.example.chat"))
        compose.onNodeWithText("Chatter can wait").assertIsDisplayed()
    }

    @After
    fun close() = scenario.close()

    private fun startedIntent(): Intent = generateSequence { shadowOf(context as android.app.Application).nextStartedActivity }
        .first { it.component?.className != BlockActivity::class.java.name }

    private fun assertClosed() = compose.waitUntil(5_000) {
        scenario.state == Lifecycle.State.DESTROYED || run {
            var finishing = false
            scenario.onActivity { finishing = it.isFinishing }
            finishing
        }
    }

    @Test
    fun `back to focus opens the app and keeps the timer`() {
        compose.onNodeWithTag(BlockTags.BACK_TO_FOCUS).performScrollTo().performClick()
        assertEquals(MainActivity::class.java.name, startedIntent().component?.className)
        assertClosed()
        assertTrue(controller.state.value.isFocusing)
    }

    @Test
    fun `home and the phone are one tap away`() {
        compose.onNodeWithTag(BlockTags.HOME).performScrollTo().performClick()
        assertTrue(startedIntent().hasCategory(Intent.CATEGORY_HOME))
        assertClosed()
    }

    @Test
    fun `calling is always possible`() {
        compose.onNodeWithTag(BlockTags.PHONE).performScrollTo().performClick()
        assertEquals(Intent.ACTION_DIAL, startedIntent().action)
        assertClosed()
    }

    @Test
    fun `the emergency exit asks once, ends the focus and uncovers the app`() {
        compose.onNodeWithTag(BlockTags.END_FOCUS).performScrollTo().performClick()
        assertTrue(controller.state.value.isFocusing)
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()
        assertClosed()
        assertFalse(controller.state.value.isActive)
    }

    @Test
    fun `it closes by itself when the focus is over`() {
        runBlocking { controller.stop() }
        assertClosed()
    }
}
