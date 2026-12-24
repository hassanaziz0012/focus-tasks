package app.focustasks.domain.timer

import app.focustasks.core.TimeStamp
import app.focustasks.data.db.SessionStatus
import kotlinx.serialization.Serializable

/** The settings a transition depends on, already converted to milliseconds and to the linked task. */
data class TimerConfig(
    val focusMillis: Long = 25 * 60_000,
    val shortBreakMillis: Long = 5 * 60_000,
    val longBreakMillis: Long = 15 * 60_000,
    val longBreakEvery: Int = 4,
    val autoStartBreaks: Boolean = true,
    val autoStartPomodoros: Boolean = false,
    val breaksEnabled: Boolean = true,
    /** False when the linked task was completed or deleted: the next focus then starts without it. */
    val linkIsOpen: Boolean = true,
) {
    fun millisOf(phase: TimerPhase): Long = when (phase) {
        TimerPhase.FOCUS -> focusMillis
        TimerPhase.SHORT_BREAK -> shortBreakMillis
        TimerPhase.LONG_BREAK -> longBreakMillis
    }.coerceAtLeast(1)
}

/** What to write to the focus records when a phase ends. */
@Serializable
data class SessionDraft(
    val runId: String,
    val phase: TimerPhase,
    val mode: TimerMode,
    val startAt: Long,
    val endAt: Long,
    val focusedMillis: Long,
    val plannedMillis: Long,
    val status: SessionStatus,
    val stopReason: StopReason? = null,
    val link: FocusLink = FocusLink.None,
)

/** One event with the record that belongs to it. */
@Serializable
data class TimerStep(val event: FocusEvent, val session: SessionDraft? = null)

data class Transition(val state: TimerState, val steps: List<TimerStep> = emptyList()) {
    val events: List<FocusEvent> get() = steps.map { it.event }
    val sessions: List<SessionDraft> get() = steps.mapNotNull { it.session }
}

/**
 * The timer's rules, without side effects. Every command first catches up with the clocks, so it does not matter
 * whether the alarm, a restore or a tap notices that a phase has ended.
 */
class TimerReducer(private val newRunId: () -> String) {

    fun reduce(state: TimerState, command: TimerCommand, now: TimeStamp, config: TimerConfig): Transition {
        val offUntil = if (state.isRunning && !state.isAnchoredTo(now)) now.wall - now.elapsed else Long.MIN_VALUE
        val before = state.reanchored(now).withoutStaleWait(now)
        val steps = mutableListOf<TimerStep>()
        val current = catchUp(before, now, config, offUntil, steps)
        // Somebody pressed a button of a phase that had just ended: the press was not meant for the next phase.
        val outdated = current.runId != before.runId
        val result = when (command) {
            is TimerCommand.Start -> start(current, command.phase, now, config, steps)
            is TimerCommand.LinkTask -> current.copy(link = command.link)
            is TimerCommand.SetMode -> setMode(current, command.mode)
            TimerCommand.PhaseEnded -> current
            TimerCommand.Pause -> if (outdated) current else pause(current, now, steps)
            TimerCommand.Resume -> if (outdated) current else resume(current, now, steps)
            TimerCommand.Skip -> if (outdated) current else skip(current, now, config, steps)
            is TimerCommand.Stop -> if (outdated) current else stop(current, command, now, steps)
            is TimerCommand.Extend -> if (outdated) current else extend(current, command.millis)
        }
        return Transition(result, steps)
    }

    /** Ends every phase whose time is up, at the moment it really ended, and starts the ones that follow by themselves. */
    private fun catchUp(
        initial: TimerState,
        now: TimeStamp,
        config: TimerConfig,
        offUntil: Long,
        steps: MutableList<TimerStep>,
    ): TimerState {
        var state = initial
        var ended = 0
        while (state.isRunning && state.targetMillis > 0) {
            val overshoot = state.elapsedMillis(now) - state.targetMillis
            if (overshoot < 0) break
            val endAt = now.wall - overshoot
            steps += TimerStep(
                FocusEvent.Completed(
                    at = endAt,
                    state = state,
                    focusedMillis = state.targetMillis,
                    fullPomodoro = state.isFocus && state.mode == TimerMode.POMODORO,
                    late = overshoot > LATE_AFTER_MILLIS,
                ),
                state.draft(endAt, state.targetMillis, SessionStatus.COMPLETED),
            )
            ended++
            val next = phaseAfter(state, config)
            val waiting = state.idle(
                phase = next,
                endedAt = endAt,
                status = TimerStatus.AWAITING_NEXT,
                cycle = if (state.isFocus) state.completedInCycle + 1 else cycleAfterBreak(state),
                link = if (state.isFocus && !config.linkIsOpen) FocusLink.None else state.link,
            )
            val auto = if (next == TimerPhase.FOCUS) config.autoStartPomodoros else config.autoStartBreaks
            // Nobody starts a pomodoro while the phone is off.
            val phoneWasOff = next == TimerPhase.FOCUS && endAt < offUntil
            if (!auto || phoneWasOff || ended >= MAX_CHAIN) {
                state = waiting
                break
            }
            state = begin(waiting, next, TimeStamp(endAt, now.elapsed - overshoot, now.bootCount), config)
            steps += TimerStep(FocusEvent.Started(endAt, state))
        }
        // Only the last end is news.
        val last = steps.indexOfLast { it.event is FocusEvent.Completed }
        steps.forEachIndexed { index, step ->
            val event = step.event
            if (index != last && event is FocusEvent.Completed) steps[index] = step.copy(event = event.copy(late = true))
        }
        return state
    }

    private fun phaseAfter(state: TimerState, config: TimerConfig): TimerPhase = when {
        !state.isFocus || !config.breaksEnabled -> TimerPhase.FOCUS
        state.completedInCycle + 1 >= config.longBreakEvery -> TimerPhase.LONG_BREAK
        else -> TimerPhase.SHORT_BREAK
    }

    private fun cycleAfterBreak(state: TimerState) = if (state.phase == TimerPhase.LONG_BREAK) 0 else state.completedInCycle

    private fun start(state: TimerState, phase: TimerPhase?, now: TimeStamp, config: TimerConfig, steps: MutableList<TimerStep>): TimerState {
        if (state.isActive) return state
        val next = begin(state, phase ?: state.phase, now, config)
        steps += TimerStep(FocusEvent.Started(now.wall, next))
        return next
    }

    private fun begin(state: TimerState, phase: TimerPhase, at: TimeStamp, config: TimerConfig): TimerState {
        val focus = phase == TimerPhase.FOCUS
        val newCycle = focus && (state.completedInCycle >= config.longBreakEvery || state.pausedForHours(at.wall))
        return TimerState(
            runId = newRunId(),
            phase = phase,
            mode = state.mode,
            status = TimerStatus.RUNNING,
            targetMillis = if (focus && state.mode == TimerMode.COUNT_UP) 0 else config.millisOf(phase),
            startedAtWall = at.wall,
            segmentStartWall = at.wall,
            segmentStartElapsed = at.elapsed,
            segmentBootCount = at.bootCount,
            link = if (focus && !config.linkIsOpen) FocusLink.None else state.link,
            completedInCycle = if (newCycle) 0 else state.completedInCycle,
            lastEndedAt = state.lastEndedAt,
        )
    }

    private fun pause(state: TimerState, now: TimeStamp, steps: MutableList<TimerStep>): TimerState {
        if (!state.isRunning) return state
        val next = state.copy(
            status = TimerStatus.PAUSED,
            accumulatedMillis = state.elapsedMillis(now),
            segmentStartWall = null,
            segmentStartElapsed = null,
            segmentBootCount = now.bootCount,
            pausedAtWall = now.wall,
            pausedAtElapsed = now.elapsed,
        )
        steps += TimerStep(FocusEvent.Paused(now.wall, next))
        return next
    }

    private fun resume(state: TimerState, now: TimeStamp, steps: MutableList<TimerStep>): TimerState {
        if (!state.isPaused) return state
        val next = state.copy(
            status = TimerStatus.RUNNING,
            segmentStartWall = now.wall,
            segmentStartElapsed = now.elapsed,
            segmentBootCount = now.bootCount,
            pausedAtWall = null,
            pausedAtElapsed = null,
        )
        steps += TimerStep(FocusEvent.Resumed(now.wall, next))
        return next
    }

    private fun skip(state: TimerState, now: TimeStamp, config: TimerConfig, steps: MutableList<TimerStep>): TimerState {
        if (state.isFocus) return state
        steps += TimerStep(FocusEvent.Skipped(now.wall, state))
        val waiting = state.idle(TimerPhase.FOCUS, now.wall, TimerStatus.AWAITING_NEXT, cycleAfterBreak(state))
        return if (config.autoStartPomodoros) start(waiting, null, now, config, steps) else waiting
    }

    private fun stop(state: TimerState, command: TimerCommand.Stop, now: TimeStamp, steps: MutableList<TimerStep>): TimerState {
        if (state.status == TimerStatus.IDLE) return state
        val idle = state.idle(TimerPhase.FOCUS, now.wall, TimerStatus.IDLE, cycleAfterBreak(state))
        if (!state.isActive) return idle.copy(lastEndedAt = state.lastEndedAt)
        val focused = state.elapsedMillis(now)
        val keep = command.keepTime && state.isFocus && focused > 0
        val status = when {
            !keep -> SessionStatus.ABANDONED
            state.mode == TimerMode.COUNT_UP -> SessionStatus.COMPLETED
            else -> SessionStatus.PARTIAL
        }
        steps += TimerStep(
            if (keep) {
                FocusEvent.Completed(now.wall, state, focused, fullPomodoro = false)
            } else {
                FocusEvent.Abandoned(now.wall, state, focused, reason = command.reason)
            },
            if (state.isFocus && focused > 0) state.draft(now.wall, focused, status, command.reason.takeUnless { keep }) else null,
        )
        return idle
    }

    private fun extend(state: TimerState, millis: Long): TimerState {
        if (!state.isActive || state.targetMillis <= 0 || millis <= 0) return state
        return state.copy(targetMillis = (state.targetMillis + millis).coerceAtMost(maxOf(MAX_TARGET_MILLIS, state.targetMillis)))
    }

    private fun setMode(state: TimerState, mode: TimerMode): TimerState {
        if (state.isActive || state.mode == mode) return state
        return state.idle(TimerPhase.FOCUS, state.lastEndedAt, TimerStatus.IDLE, cycleAfterBreak(state)).copy(mode = mode)
    }

    private fun TimerState.idle(
        phase: TimerPhase,
        endedAt: Long?,
        status: TimerStatus,
        cycle: Int,
        link: FocusLink = this.link,
    ) = TimerState(phase = phase, mode = mode, status = status, link = link, completedInCycle = cycle, lastEndedAt = endedAt)

    private fun TimerState.draft(endAt: Long, focused: Long, status: SessionStatus, reason: StopReason? = null) = SessionDraft(
        runId = runId,
        phase = phase,
        mode = mode,
        // A record can never be shorter than the time spent, whatever happened to the clock.
        startAt = minOf(startedAtWall ?: Long.MAX_VALUE, endAt - focused),
        endAt = endAt,
        focusedMillis = focused,
        plannedMillis = targetMillis,
        status = status,
        stopReason = reason,
        link = link,
    )

    private fun TimerState.isAnchoredTo(now: TimeStamp) =
        now.isSameBoot(segmentBootCount, segmentStartElapsed ?: pausedAtElapsed ?: Long.MIN_VALUE)

    /**
     * Moves the saved clock readings to today's clocks. If the user changed the wall clock, the phase's start moves along,
     * so the record keeps its length. After a reboot the time so far is added up and counting goes on with the new
     * elapsedRealtime.
     */
    private fun TimerState.reanchored(now: TimeStamp): TimerState {
        val wall = segmentStartWall ?: pausedAtWall
        val elapsed = segmentStartElapsed ?: pausedAtElapsed
        if (!isActive || wall == null || elapsed == null) return this
        if (isAnchoredTo(now)) {
            val shift = (now.wall - wall) - (now.elapsed - elapsed)
            if (shift in -CLOCK_TOLERANCE_MILLIS..CLOCK_TOLERANCE_MILLIS) return this
            return copy(
                startedAtWall = startedAtWall?.plus(shift),
                segmentStartWall = segmentStartWall?.plus(shift),
                pausedAtWall = pausedAtWall?.plus(shift),
            )
        }
        if (isPaused) return copy(segmentBootCount = now.bootCount, pausedAtWall = now.wall, pausedAtElapsed = now.elapsed)
        // Some phones boot in the past and get the time from the network a moment later. Wait for that.
        if (now.wall < wall - DAY_MILLIS) return this
        return copy(
            accumulatedMillis = elapsedMillis(now),
            segmentStartWall = now.wall,
            segmentStartElapsed = now.elapsed,
            segmentBootCount = now.bootCount,
        )
    }

    /** Yesterday's "start your break" is not worth keeping. */
    private fun TimerState.withoutStaleWait(now: TimeStamp): TimerState =
        if (status == TimerStatus.AWAITING_NEXT && pausedForHours(now.wall)) {
            idle(TimerPhase.FOCUS, lastEndedAt, TimerStatus.IDLE, cycle = 0)
        } else {
            this
        }

    private fun TimerState.pausedForHours(wall: Long) = lastEndedAt != null && wall - lastEndedAt >= NEW_CYCLE_AFTER_MILLIS

    companion object {
        /** An alarm for something that ended longer ago than this would only confuse. */
        const val LATE_AFTER_MILLIS: Long = 2 * 60_000

        /** A new cycle of pomodoros begins after a gap this long. */
        const val NEW_CYCLE_AFTER_MILLIS: Long = 4 * 60 * 60_000

        /** Phases that may follow each other unseen. Stops continuous mode if the app was dead for days. */
        const val MAX_CHAIN = 48
        const val MAX_TARGET_MILLIS: Long = 24 * 60 * 60_000
        private const val CLOCK_TOLERANCE_MILLIS = 1_000L
        private const val DAY_MILLIS: Long = 24 * 60 * 60_000
    }
}
