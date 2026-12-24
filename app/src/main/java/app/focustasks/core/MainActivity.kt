package app.focustasks.core

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.focustasks.core.nav.AppShell
import app.focustasks.core.nav.DeepLink
import app.focustasks.core.ui.LocalAppContainer
import app.focustasks.core.ui.theme.FocusTasksTheme
import app.focustasks.core.ui.theme.isDark
import app.focustasks.feature.timer.TimerWindowHost
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/** The only activity. Screens live in `core/nav`; links arrive as [DeepLink] intents. */
class MainActivity : ComponentActivity() {
    private val deepLinks = Channel<DeepLink>(Channel.CONFLATED)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // After a restore the back stack already contains the link's screen.
        if (savedInstanceState == null) DeepLink.from(intent)?.let(deepLinks::trySend)

        setContent {
            val settings by appContainer.settings.settings.collectAsStateWithLifecycle()
            val dark = settings.appearance.isDark(isSystemInDarkTheme())
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(TRANSPARENT, TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
            }
            CompositionLocalProvider(LocalAppContainer provides appContainer) {
                FocusTasksTheme(settings.appearance) {
                    TimerWindowHost { AppShell(deepLinks = deepLinks.receiveAsFlow()) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DeepLink.from(intent)?.let(deepLinks::trySend)
    }

    private companion object {
        const val TRANSPARENT = android.graphics.Color.TRANSPARENT
    }
}
