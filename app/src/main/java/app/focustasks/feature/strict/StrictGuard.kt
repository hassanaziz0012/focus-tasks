package app.focustasks.feature.strict

import android.content.ActivityNotFoundException
import app.focustasks.domain.strict.ViolationKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What strict mode is doing right now, for the timer screen. */
data class StrictStatus(
    /** Enforcing during the current focus. */
    val active: Boolean = false,
    /** Seconds until the penalty, while the user is breaking a rule. */
    val graceSecondsLeft: Int? = null,
    /** The rule being broken. Without [graceSecondsLeft] there is only a warning. */
    val violation: ViolationKind? = null,
)

interface StrictGuard {
    val status: StateFlow<StrictStatus>

    /**
     * Call before opening a system screen for the user (settings, file picker, share sheet), so that it does not count as
     * leaving the app. Ends when the user is back, and after two minutes.
     */
    fun excuseLeaving()

    val isLeavingExcused: Boolean
}

/**
 * The one way to open another app's screen for the user. False when no app can show it. Strict mode still blocks whatever
 * app the user goes on to from there.
 */
inline fun StrictGuard.openOutside(launch: () -> Unit): Boolean {
    excuseLeaving()
    return try {
        launch()
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: IllegalArgumentException) {
        // What Compose's UriHandler throws without a browser.
        false
    }
}

object NoStrictGuard : StrictGuard {
    override val status: StateFlow<StrictStatus> = MutableStateFlow(StrictStatus())
    override fun excuseLeaving() = Unit
    override val isLeavingExcused = false
}
