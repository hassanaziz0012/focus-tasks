package app.focustasks.domain.sound

import app.focustasks.data.settings.SoundSettings
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.TimerState

/** The white noise a session asks for, or null. */
fun sessionNoise(timer: TimerState, sound: SoundSettings): String? =
    sound.ambientSound?.takeIf { timer.isRunning && (timer.isFocus || sound.ambientDuringBreaks) }

/**
 * True when a phase ran to its end just now, so the alarm should sound. Finishing early or stopping a count-up also
 * completes a phase, but the user is looking at the phone then; [FocusEvent.Completed.late] ends are old news.
 */
fun shouldAlarm(event: FocusEvent.Completed): Boolean =
    !event.late && event.state.targetMillis > 0 && event.focusedMillis >= event.state.targetMillis - END_TOLERANCE_MILLIS

private const val END_TOLERANCE_MILLIS = 100L

/** Something to say or signal when [atRemaining] milliseconds are left. */
data class Announcement(val atRemaining: Long, val minutes: Int, val speak: Boolean, val warn: Boolean)

/**
 * What is still to come in a phase with [remaining] milliseconds left, soonest first. The remaining time is spoken
 * at every multiple of [speakEveryMinutes]; [warnMinutes] adds the end warning. Null turns either off.
 */
fun announcements(remaining: Long, speakEveryMinutes: Int?, warnMinutes: Int?, millisPerMinute: Long): List<Announcement> {
    val spoken = if (speakEveryMinutes == null || speakEveryMinutes <= 0) {
        emptyList()
    } else {
        generateSequence(speakEveryMinutes) { it + speakEveryMinutes }.takeWhile { it * millisPerMinute < remaining }.toList()
    }
    val warning = warnMinutes?.takeIf { it > 0 && it * millisPerMinute < remaining }
    return (spoken + listOfNotNull(warning)).distinct().sortedDescending()
        .map { Announcement(it * millisPerMinute, it, speak = it in spoken, warn = it == warning) }
}
