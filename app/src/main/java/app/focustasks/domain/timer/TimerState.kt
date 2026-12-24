package app.focustasks.domain.timer

import app.focustasks.core.TimeStamp
import kotlinx.serialization.Serializable

/** Stored by name in the database and in the saved timer: never rename an entry. */
enum class TimerPhase { FOCUS, SHORT_BREAK, LONG_BREAK }

enum class TimerMode { POMODORO, COUNT_UP }

enum class TimerStatus {
    IDLE,
    RUNNING,
    PAUSED,

    /** A phase ended and auto-start is off: [TimerState.phase] is the one waiting to be started. */
    AWAITING_NEXT,
}

/** What the focus time is credited to. Names are resolved when the session is recorded. */
@Serializable
data class FocusLink(
    val taskId: Long? = null,
    val subtaskId: Long? = null,
    val projectId: Long? = null,
) {
    companion object {
        val None = FocusLink()
    }
}

/**
 * Immutable snapshot of the timer. Everything on screen is derived from it and a [TimeStamp]; nothing ticks.
 *
 * Focused time = [accumulatedMillis] + the running segment, which began at [segmentStartWall] / [segmentStartElapsed].
 */
@Serializable
data class TimerState(
    /** Unique per phase run. Recorded sessions carry it, so a phase can never be recorded twice. */
    val runId: String = "",
    val phase: TimerPhase = TimerPhase.FOCUS,
    val mode: TimerMode = TimerMode.POMODORO,
    val status: TimerStatus = TimerStatus.IDLE,
    /** Planned length including extensions. 0 in count-up mode. */
    val targetMillis: Long = 0,
    val accumulatedMillis: Long = 0,
    /** Wall clock when the phase first started. */
    val startedAtWall: Long? = null,
    val segmentStartWall: Long? = null,
    val segmentStartElapsed: Long? = null,
    val segmentBootCount: Int = 0,
    val link: FocusLink = FocusLink.None,
    /** Pomodoros finished since the last long break. */
    val completedInCycle: Int = 0,
    /** Both clocks at the moment of pausing, to notice a changed wall clock. Null unless paused. */
    val pausedAtWall: Long? = null,
    val pausedAtElapsed: Long? = null,
    /** When the previous phase ended. After a long gap a new cycle begins. */
    val lastEndedAt: Long? = null,
) {
    val isRunning: Boolean get() = status == TimerStatus.RUNNING
    val isPaused: Boolean get() = status == TimerStatus.PAUSED

    /** A phase is under way, running or paused. */
    val isActive: Boolean get() = isRunning || isPaused
    val isFocus: Boolean get() = phase == TimerPhase.FOCUS

    /** True while the user is supposed to be focusing right now. */
    val isFocusing: Boolean get() = isRunning && isFocus

    fun elapsedMillis(now: TimeStamp): Long {
        val segmentWall = segmentStartWall
        val segmentElapsed = segmentStartElapsed
        if (!isRunning || segmentWall == null || segmentElapsed == null) return accumulatedMillis
        // elapsedRealtime ignores clock changes but restarts at boot; only then fall back to the wall clock.
        val segment = if (now.isSameBoot(segmentBootCount, segmentElapsed)) now.elapsed - segmentElapsed else now.wall - segmentWall
        return accumulatedMillis + segment.coerceAtLeast(0)
    }

    /** Time left, never negative. 0 in count-up mode. */
    fun remainingMillis(now: TimeStamp): Long =
        if (mode == TimerMode.COUNT_UP && isFocus) 0 else (targetMillis - elapsedMillis(now)).coerceAtLeast(0)

    /** 0..1, or null when there is no target (count-up). */
    fun progress(now: TimeStamp): Float? =
        if (targetMillis <= 0) null else (elapsedMillis(now).toFloat() / targetMillis).coerceIn(0f, 1f)
}

/** Whether [elapsed], read during boot [boot], can be compared with this stamp. A smaller value now means a reboot too. */
internal fun TimeStamp.isSameBoot(boot: Int, elapsed: Long): Boolean = bootCount == boot && this.elapsed >= elapsed
