package app.focustasks.domain.timer

import app.focustasks.core.TimeSource
import java.util.UUID
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory controller for tests and previews; the real one is `FocusEngine`. It keeps no records, arms no
 * alarm and never finishes a phase by itself: call [finishPhase]. [state] can also be set directly.
 */
class FakeFocusController(
    private val time: TimeSource,
    initial: TimerState = TimerState(),
    private val observers: () -> List<FocusObserver> = { emptyList() },
    private val targetMillis: (TimerPhase) -> Long = ::defaultTarget,
) : FocusController {
    private val mutableState = MutableStateFlow(initial)
    private val mutableEvents = MutableSharedFlow<FocusEvent>(extraBufferCapacity = 64)
    override val state: StateFlow<TimerState> = mutableState.asStateFlow()
    override val events: SharedFlow<FocusEvent> = mutableEvents.asSharedFlow()

    suspend fun setState(state: TimerState) {
        mutableState.value = state
        observers().forEach { it.onStateChanged(state) }
    }

    override suspend fun start(phase: TimerPhase?) {
        val old = state.value
        if (old.isActive) return
        val next = phase ?: old.phase
        val countUp = next == TimerPhase.FOCUS && old.mode == TimerMode.COUNT_UP
        val now = time.stamp()
        setState(
            old.copy(
                runId = UUID.randomUUID().toString(),
                phase = next,
                status = TimerStatus.RUNNING,
                targetMillis = if (countUp) 0 else targetMillis(next),
                accumulatedMillis = 0,
                startedAtWall = now.wall,
                segmentStartWall = now.wall,
                segmentStartElapsed = now.elapsed,
                segmentBootCount = now.bootCount,
            ),
        )
        emit(FocusEvent.Started(now.wall, state.value))
    }

    override suspend fun pause() {
        val old = state.value
        if (!old.isRunning) return
        setState(
            old.copy(
                status = TimerStatus.PAUSED,
                accumulatedMillis = old.elapsedMillis(time.stamp()),
                segmentStartWall = null,
                segmentStartElapsed = null,
            ),
        )
        emit(FocusEvent.Paused(time.nowMillis(), state.value))
    }

    override suspend fun resume() {
        val old = state.value
        if (!old.isPaused) return
        val now = time.stamp()
        setState(
            old.copy(
                status = TimerStatus.RUNNING,
                segmentStartWall = now.wall,
                segmentStartElapsed = now.elapsed,
                segmentBootCount = now.bootCount,
            ),
        )
        emit(FocusEvent.Resumed(now.wall, state.value))
    }

    override suspend fun skip() {
        val old = state.value
        if (old.isFocus) return
        setState(idle(old, TimerPhase.FOCUS))
        emit(FocusEvent.Skipped(time.nowMillis(), old))
    }

    override suspend fun stop(keepTime: Boolean, reason: StopReason) {
        val old = state.value
        if (old.status == TimerStatus.AWAITING_NEXT) setState(idle(old, TimerPhase.FOCUS))
        if (!old.isActive) return
        val now = time.stamp()
        val focused = old.elapsedMillis(now)
        setState(idle(old, TimerPhase.FOCUS))
        emit(
            if (keepTime) {
                FocusEvent.Completed(now.wall, old, focused, sessionId = null, fullPomodoro = false)
            } else {
                FocusEvent.Abandoned(now.wall, old, focused, sessionId = null, reason = reason)
            },
        )
    }

    override suspend fun extend(millis: Long) {
        val old = state.value
        if (old.isActive && old.targetMillis > 0) setState(old.copy(targetMillis = old.targetMillis + millis))
    }

    override suspend fun linkTask(link: FocusLink) = setState(state.value.copy(link = link))

    override suspend fun setMode(mode: TimerMode) {
        if (!state.value.isActive) setState(state.value.copy(mode = mode))
    }

    /** Ends the active phase as if its time was up. */
    /** With [thenStart] the next phase is already running when the end is announced, as with the auto-start settings. */
    suspend fun finishPhase(thenStart: Boolean = false) {
        val old = state.value
        if (!old.isActive) return
        val cycle = if (old.isFocus) old.completedInCycle + 1 else old.completedInCycle
        val next = if (old.isFocus) TimerPhase.SHORT_BREAK else TimerPhase.FOCUS
        val waiting = idle(old, next).copy(status = TimerStatus.AWAITING_NEXT, completedInCycle = cycle)
        if (thenStart) {
            mutableState.value = waiting
            start(next)
        } else {
            setState(waiting)
        }
        emit(
            FocusEvent.Completed(
                at = time.nowMillis(),
                state = old,
                focusedMillis = if (old.targetMillis > 0) old.targetMillis else old.elapsedMillis(time.stamp()),
                sessionId = null,
                fullPomodoro = old.isFocus && old.mode == TimerMode.POMODORO,
            ),
        )
    }

    private fun idle(old: TimerState, phase: TimerPhase) =
        TimerState(phase = phase, mode = old.mode, link = old.link, completedInCycle = old.completedInCycle)

    private suspend fun emit(event: FocusEvent) {
        mutableEvents.emit(event)
        observers().forEach { it.onEvent(event) }
    }

    private companion object {
        fun defaultTarget(phase: TimerPhase): Long = when (phase) {
            TimerPhase.FOCUS -> 25L
            TimerPhase.SHORT_BREAK -> 5L
            TimerPhase.LONG_BREAK -> 15L
        } * 60_000
    }
}
