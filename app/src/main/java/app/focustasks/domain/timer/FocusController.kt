package app.focustasks.domain.timer

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** Why a phase stopped before its end. Stored by name with the session. */
enum class StopReason { USER, LEFT_APP, PHONE_LIFTED, BLOCKED_APP }

/** Input of the pure timer reducer. [FocusController]'s functions map one to one. */
sealed interface TimerCommand {
    data class Start(val phase: TimerPhase? = null) : TimerCommand
    data object Pause : TimerCommand
    data object Resume : TimerCommand
    data object Skip : TimerCommand

    /** Ends the phase now. [keepTime] records the focused time so far, else the session counts as abandoned. */
    data class Stop(val keepTime: Boolean = false, val reason: StopReason = StopReason.USER) : TimerCommand
    data class Extend(val millis: Long) : TimerCommand
    data class LinkTask(val link: FocusLink) : TimerCommand
    data class SetMode(val mode: TimerMode) : TimerCommand

    /** The target time was reached. Sent by the alarm or by the restore after process death. */
    data object PhaseEnded : TimerCommand
}

/** Things that happened. [at] is the wall clock time it really happened, which can be in the past after a restore. */
sealed interface FocusEvent {
    val at: Long
    val state: TimerState

    data class Started(override val at: Long, override val state: TimerState) : FocusEvent
    data class Paused(override val at: Long, override val state: TimerState) : FocusEvent
    data class Resumed(override val at: Long, override val state: TimerState) : FocusEvent

    /** The phase reached its target, or a count-up / finished-early focus was kept. [state] is the state before the end. */
    data class Completed(
        override val at: Long,
        override val state: TimerState,
        val focusedMillis: Long,
        /** Row id of the recorded session, for focus phases. */
        val sessionId: Long?,
        /** True when a full pomodoro was completed, false for kept partial or count-up time and for breaks. */
        val fullPomodoro: Boolean,
        /** Found while restoring: the app was dead when it ended. Do not play an alarm for it. */
        val late: Boolean = false,
    ) : FocusEvent

    data class Abandoned(
        override val at: Long,
        override val state: TimerState,
        val focusedMillis: Long,
        val sessionId: Long?,
        val reason: StopReason,
    ) : FocusEvent

    data class Skipped(override val at: Long, override val state: TimerState) : FocusEvent
}

/** The one timer. Implemented by the timer feature; everybody else only calls or observes it. */
interface FocusController {
    val state: StateFlow<TimerState>
    val events: SharedFlow<FocusEvent>

    /** Starts [phase], or the phase in [state]. Ignored while a phase is active. */
    suspend fun start(phase: TimerPhase? = null)
    suspend fun pause()
    suspend fun resume()

    /** Goes to the next phase without recording a break; for focus use [stop]. */
    suspend fun skip()
    suspend fun stop(keepTime: Boolean = false, reason: StopReason = StopReason.USER)
    suspend fun extend(millis: Long)
    suspend fun linkTask(link: FocusLink)
    suspend fun setMode(mode: TimerMode)

    /** Links the task and starts focusing; an active focus keeps running and only switches task. */
    suspend fun startFocus(link: FocusLink) {
        linkTask(link)
        if (!state.value.isActive) start(TimerPhase.FOCUS)
    }
}

/**
 * Reacts to the timer without the timer knowing about it (sound, strict mode, rewards, habits, widgets).
 * Called one at a time on a background dispatcher, after the state was persisted. Keep it quick; an
 * exception is caught and logged and does not stop other observers.
 */
interface FocusObserver {
    suspend fun onStateChanged(state: TimerState) {}
    suspend fun onEvent(event: FocusEvent) {}
}
