package app.focustasks.feature.strict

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
}

object NoStrictGuard : StrictGuard {
    override val status: StateFlow<StrictStatus> = MutableStateFlow(StrictStatus())
    override fun excuseLeaving() = Unit
}
