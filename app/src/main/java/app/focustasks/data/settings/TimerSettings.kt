package app.focustasks.data.settings

import app.focustasks.domain.timer.TimerPhase
import kotlinx.serialization.Serializable

enum class ClockStyle { RING, DOTS, PLAIN, FLIP }

@Serializable
data class TimerSettings(
    val pomodoroMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    /** A long break comes after this many pomodoros. */
    val longBreakEvery: Int = 4,
    val autoStartBreaks: Boolean = true,
    val autoStartPomodoros: Boolean = false,
    val breaksEnabled: Boolean = true,
    val confirmStop: Boolean = true,
    val extendMinutes: Int = 5,
    val keepScreenOn: Boolean = false,
    val fullScreenOnStart: Boolean = false,
    val clockStyle: ClockStyle = ClockStyle.RING,
    /** Key of a timer background; "none" is the plain theme colour. */
    val background: String = "none",
    val pictureInPicture: Boolean = false,
    val floatingTimer: Boolean = false,
    /** 0.2..1 */
    val floatingTimerOpacity: Float = 0.9f,
    val speakRemaining: Boolean = false,
    val speakEveryMinutes: Int = 5,
    val endWarning: Boolean = false,
    val endWarningMinutes: Int = 2,
) {
    fun minutesOf(phase: TimerPhase): Int = when (phase) {
        TimerPhase.FOCUS -> pomodoroMinutes
        TimerPhase.SHORT_BREAK -> shortBreakMinutes
        TimerPhase.LONG_BREAK -> longBreakMinutes
    }
}
