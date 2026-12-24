package app.focustasks.testing

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focustasks.core.AppContainer
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.theme.FocusTasksTheme
import app.focustasks.data.settings.AppearanceSettings
import app.focustasks.data.settings.ThemeMode
import app.focustasks.data.settings.ThemeScheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment

/** A device and theme to render a screen in. [name] ends up in the file name. */
data class ScreenVariant(
    val name: String,
    val qualifiers: String,
    val dark: Boolean = false,
    val fontScale: Float = 1f,
    val amoled: Boolean = false,
    val scheme: ThemeScheme = ThemeScheme.MARIGOLD,
) {
    companion object {
        private const val PHONE = "w411dp-h891dp-port-420dpi"
        val PhoneLight = ScreenVariant("phone_light", PHONE)
        val PhoneDark = ScreenVariant("phone_dark", PHONE, dark = true)
        val PhoneLargeText = ScreenVariant("phone_font200", PHONE, fontScale = 2f)
        val PhoneLandscape = ScreenVariant("phone_landscape", "w891dp-h411dp-land-420dpi")
        val TabletLight = ScreenVariant("tablet_light", "w1280dp-h800dp-land-mdpi")

        /** What every screen should survive. */
        val All = listOf(PhoneLight, PhoneDark, PhoneLargeText, PhoneLandscape, TabletLight)
    }
}

/**
 * Base class for tests that show Compose content under Robolectric.
 *
 * - [show] displays content once; then use [compose] to click and assert.
 * - [screenshot] renders content in several variants and, under `scripts/screenshot.sh`, writes
 *   `build/screenshots/<name>_<variant>.png`. In a normal test run it still renders, so crashes are caught.
 */
@RunWith(AndroidJUnit4::class)
abstract class ScreenTest {
    @get:Rule
    val compose: ComposeTestRule = createEmptyComposeRule()

    val testContainer: TestContainer by containerDelegate()
    val container: AppContainer get() = testContainer.app

    private var scenario: ActivityScenario<ComponentActivity>? = null
    private var created: TestContainer? = null

    /** Override to change the fakes. */
    protected open fun createContainer(): TestContainer = TestContainer()

    private fun containerDelegate() = lazy { createContainer().also { created = it } }

    @After
    fun closeScreen() {
        scenario?.close()
        created?.close()
    }

    fun show(variant: ScreenVariant = ScreenVariant.PhoneLight, content: @Composable () -> Unit) {
        scenario?.close()
        RuntimeEnvironment.setQualifiers(
            if (variant.dark) variant.qualifiers.replace(Regex("-(port|land)-"), "-$1-night-") else variant.qualifiers,
        )
        RuntimeEnvironment.setFontScale(variant.fontScale)
        val appearance = AppearanceSettings(
            themeMode = if (variant.dark) ThemeMode.DARK else ThemeMode.LIGHT,
            amoledBlack = variant.amoled,
            dynamicColor = false,
            scheme = variant.scheme,
        )
        scenario = ActivityScenario.launch(ComponentActivity::class.java).onActivity { activity ->
            activity.enableEdgeToEdge()
            activity.setContent {
                CompositionLocalProvider(LocalAppContainer provides container) {
                    FocusTasksTheme(appearance) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { content() } }
                }
            }
        }
        compose.waitForIdle()
    }

    /** [prepare] runs before the picture is taken, for example to open a menu. */
    @OptIn(ExperimentalRoborazziApi::class)
    fun screenshot(
        name: String,
        variants: List<ScreenVariant> = ScreenVariant.All,
        prepare: () -> Unit = {},
        content: @Composable () -> Unit,
    ) = variants.forEach { variant ->
        show(variant, content)
        prepare()
        compose.waitForIdle()
        captureScreenRoboImage(File(System.getProperty("screenshots.dir")!!, "${name}_${variant.name}.png").path)
    }
}
