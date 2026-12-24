package app.focustasks.feature.strict

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What strict mode is doing right now, for the timer screen. */
data class StrictStatus(
    /** Enforcing during the current focus. */
    val active: Boolean = false,
    /** Seconds until the penalty, while the user is breaking a rule. */
    val graceSecondsLeft: Int? = null,
)

interface StrictGuard {
    val status: StateFlow<StrictStatus>
}

object NoStrictGuard : StrictGuard {
    override val status: StateFlow<StrictStatus> = MutableStateFlow(StrictStatus())
}
