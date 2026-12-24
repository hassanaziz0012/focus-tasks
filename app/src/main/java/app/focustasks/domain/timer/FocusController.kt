package app.focustasks.domain.timer

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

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

    /**
     * Catch up with the clocks: ends the phase if its time is up. Sent by the alarm, after process death or reboot and
     * when the wall clock was changed. Harmless at any other moment.
     */
    data object PhaseEnded : TimerCommand
}

/** Things that happened. [at] is the wall clock time it really happened, which can be in the past after a restore. */
@Serializable
sealed interface FocusEvent {
    val at: Long
    val state: TimerState

    @Serializable
    data class Started(override val at: Long, override val state: TimerState) : FocusEvent
    @Serializable
    data class Paused(override val at: Long, override val state: TimerState) : FocusEvent
    @Serializable
    data class Resumed(override val at: Long, override val state: TimerState) : FocusEvent

    /** The phase reached its target, or a count-up / finished-early focus was kept. [state] is the state before the end. */
    @Serializable
    data class Completed(
        override val at: Long,
        override val state: TimerState,
        val focusedMillis: Long,
        /** Row id of the recorded session, for focus phases. */
        val sessionId: Long? = null,
        /** True when a full pomodoro was completed, false for kept partial or count-up time and for breaks. */
        val fullPomodoro: Boolean,
        /** Found out too late (the app or phone was off), or another phase ended since. Do not play an alarm for it. */
        val late: Boolean = false,
    ) : FocusEvent

    @Serializable
    data class Abandoned(
        override val at: Long,
        override val state: TimerState,
        val focusedMillis: Long,
        val sessionId: Long? = null,
        val reason: StopReason,
    ) : FocusEvent

    @Serializable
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

    /** Leaves a break, running or waiting, without recording it. Does nothing during focus: use [stop]. */
    suspend fun skip()

    /** Ends the active phase and goes back to idle. Also dismisses a phase that waits to be started. */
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
 * exception is caught and logged and does not stop other observers. Calling the controller from here is fine.
 *
 * [onStateChanged] is also called once per process start with the restored state. [FocusEvent.Completed] and
 * [FocusEvent.Abandoned] are saved with the state and delivered again if the process died before all observers had
 * them, so make what they cause idempotent (use `runId` or `sessionId`). Other events are not repeated.
 */
interface FocusObserver {
    suspend fun onStateChanged(state: TimerState) {}
    suspend fun onEvent(event: FocusEvent) {}
}
