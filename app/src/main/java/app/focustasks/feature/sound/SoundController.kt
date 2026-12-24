package app.focustasks.feature.sound

import app.focustasks.core.TimeSource
import app.focustasks.data.settings.AppSettings
import app.focustasks.data.settings.SettingsRepository
import app.focustasks.domain.sound.announcements
import app.focustasks.domain.sound.sessionNoise
import app.focustasks.domain.sound.shouldAlarm
import app.focustasks.domain.timer.FocusEvent
import app.focustasks.domain.timer.FocusObserver
import app.focustasks.domain.timer.TimerPhase
import app.focustasks.domain.timer.TimerState
import app.focustasks.domain.timer.TimerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Decides what is audible: white noise and announcements from the timer state, alarms from its events. */
class SoundController(
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val time: TimeSource,
    private val millisPerMinute: Long,
    private val outputs: SoundOutputs,
    /** "5 minutes left" in the user's language. */
    private val spokenRemaining: (minutes: Int) -> String,
) : SoundPlayer, FocusObserver {
    private val lock = Any()
    private val playingState = MutableStateFlow<String?>(null)
    private val alarmState = MutableStateFlow(false)
    override val playing: StateFlow<String?> = playingState.asStateFlow()
    override val alarmSounding: StateFlow<Boolean> = alarmState.asStateFlow()

    private var timer = TimerState()
    private var previewNoise: Noise? = null
    private var previewVolume = 0f
    private var previewJob: Job? = null
    private var previewingAlarm = false

    private var hasFocus = false
    private var lostForNow = false

    /** Focus was taken or headphones unplugged: stay quiet until the user resumes or picks a sound. */
    private var silenced = false
    private var focusRetries = 0
    private var retryJob: Job? = null

    private var lastAlarmRun: String? = null
    private var alarmTimeout: Job? = null

    private var announceKey: Any? = null
    private var announceJob: Job? = null

    init {
        var chosen = settings.settings.value.sound.ambientSound
        scope.launch {
            settings.settings.collect { new ->
                synchronized(lock) {
                    if (new.sound.ambientSound != chosen) {
                        chosen = new.sound.ambientSound
                        silenced = false
                    }
                    applyNoise()
                    applyAnnouncements()
                }
            }
        }
    }

    override suspend fun onStateChanged(state: TimerState) = sync(state)

    /** Also called once at process start, to pick up a restored session. */
    fun sync(state: TimerState) = synchronized(lock) {
        if (state.runId != timer.runId || state.status != timer.status) {
            silenced = false
            focusRetries = 0
        }
        // The user started the next phase or dismissed it. An automatic start goes from running to running.
        if (timer.status == TimerStatus.AWAITING_NEXT && state.status != TimerStatus.AWAITING_NEXT) stopAlarm()
        timer = state
        applyNoise()
        applyAnnouncements()
    }

    override suspend fun onEvent(event: FocusEvent) = synchronized(lock) {
        when (event) {
            is FocusEvent.Completed -> if (shouldAlarm(event)) ring(event)
            // The user is at the phone: stop ringing. Not on Started, which auto-start sends right after an end.
            is FocusEvent.Paused, is FocusEvent.Skipped, is FocusEvent.Abandoned -> stopAlarm()
            is FocusEvent.Started, is FocusEvent.Resumed -> Unit
        }
    }

    private fun ring(event: FocusEvent.Completed) {
        val run = event.state.runId
        if (run.isNotEmpty() && run == lastAlarmRun) return
        lastAlarmRun = run
        val sound = settings.settings.value.sound
        val phase = event.state.phase
        if (sound.vibrate) outputs.vibration.vibrate(if (phase == TimerPhase.FOCUS) FOCUS_END_PATTERN else BREAK_END_PATTERN)
        val key = if (phase == TimerPhase.FOCUS) sound.focusEndSound else sound.breakEndSound
        val alarm = Alarm.resolve(key, phase) ?: return
        previewingAlarm = false
        alarmState.value = true
        alarmTimeout?.cancel()
        alarmTimeout = scope.launch {
            delay(ALARM_LIMIT_MILLIS)
            synchronized(lock) { stopAlarm() }
        }
        applyNoise()
        outputs.alarm.play(alarm.res, sound.alarmVolume) { synchronized(lock) { alarmEnded() } }
    }

    private fun alarmEnded() {
        alarmTimeout?.cancel()
        alarmState.value = false
        applyNoise()
    }

    private fun stopAlarm() {
        if (!alarmState.value) return
        outputs.alarm.stop()
        outputs.vibration.cancel()
        alarmEnded()
    }

    private fun applyNoise() {
        val sound = settings.settings.value.sound
        val session = if (silenced) null else Noise.of(sessionNoise(timer, sound))
        val wanted = session ?: previewNoise
        if (wanted == null) {
            quiet()
            if (hasFocus) {
                hasFocus = false
                lostForNow = false
                outputs.gate.abandon()
            }
            return
        }
        if (!hasFocus) {
            if (!outputs.gate.request(::onFocusChange)) {
                quiet()
                retryLater()
                return
            }
            hasFocus = true
        }
        if (lostForNow) {
            quiet()
            return
        }
        // Make room for the alarm when the next phase starts right away.
        val volume = (if (session != null) sound.ambientVolume else previewVolume) * if (alarmState.value) DUCKED else 1f
        if (playingState.value == wanted.key) {
            outputs.noise.setVolume(volume)
        } else {
            outputs.noise.play(wanted, volume)
            playingState.value = wanted.key
        }
    }

    private fun quiet() {
        if (playingState.value == null) return
        outputs.noise.stop()
        playingState.value = null
    }

    /** The request can lose a race with the timer's foreground service starting, so try a few more times. */
    private fun retryLater() {
        if (focusRetries >= MAX_FOCUS_RETRIES || retryJob?.isActive == true) return
        focusRetries++
        retryJob = scope.launch {
            delay(1_000)
            synchronized(lock) {
                retryJob = null
                applyNoise()
            }
        }
    }

    private fun onFocusChange(change: FocusChange) = synchronized(lock) {
        when (change) {
            FocusChange.GAINED -> lostForNow = false
            FocusChange.LOST_FOR_NOW -> lostForNow = true
            FocusChange.LOST -> {
                silenced = true
                endPreviewNoise()
            }
        }
        applyNoise()
    }

    private fun applyAnnouncements() {
        val prefs: AppSettings = settings.settings.value
        val speakEvery = prefs.timer.speakEveryMinutes.takeIf { prefs.timer.speakRemaining }
        val warnAt = prefs.timer.endWarningMinutes.takeIf { prefs.timer.endWarning }
        val wanted = timer.isRunning && timer.isFocus && timer.targetMillis > 0 && (speakEvery != null || warnAt != null)
        val key = if (wanted) listOf(timer.runId, timer.segmentStartElapsed, timer.targetMillis, speakEvery, warnAt) else null
        if (key == announceKey) return
        announceKey = key
        announceJob?.cancel()
        outputs.wake.release()
        if (!prefs.timer.speakRemaining) outputs.speech.shutdown()
        if (!wanted) return
        var remaining = timer.remainingMillis(time.stamp())
        val due = announcements(remaining, speakEvery, warnAt, millisPerMinute)
        if (due.isEmpty()) return
        outputs.wake.acquire(remaining - due.last().atRemaining + 5_000)
        announceJob = scope.launch {
            for (next in due) {
                delay(remaining - next.atRemaining)
                remaining = next.atRemaining
                if (next.warn) {
                    cue(SoundCue.WARNING)
                    if (settings.settings.value.sound.vibrate) outputs.vibration.vibrate(WARNING_PATTERN)
                }
                if (next.speak) outputs.speech.speak(spokenRemaining(next.minutes))
            }
            outputs.wake.release()
        }
    }

    override fun preview(soundKey: String, volume: Float): Unit = synchronized(lock) {
        val noise = Noise.of(soundKey)
        if (noise != null) {
            previewNoise = noise
            previewVolume = volume
            previewJob?.cancel()
            previewJob = scope.launch {
                delay(NOISE_PREVIEW_MILLIS)
                synchronized(lock) {
                    previewNoise = null
                    applyNoise()
                }
            }
            applyNoise()
        } else {
            endPreviewNoise()
            applyNoise()
            val alarm = Alarm.entries.firstOrNull { it.key == soundKey }
            // A real alarm is never cut off by a picker.
            if (alarmState.value) return
            previewingAlarm = alarm != null
            if (alarm == null) outputs.alarm.stop() else outputs.alarm.play(alarm.res, volume)
        }
    }

    override fun stopPreview() = synchronized(lock) {
        endPreviewNoise()
        applyNoise()
        if (previewingAlarm && !alarmState.value) outputs.alarm.stop()
        previewingAlarm = false
    }

    private fun endPreviewNoise() {
        previewJob?.cancel()
        previewNoise = null
    }

    override fun cue(cue: SoundCue) = outputs.effects.play(cue.res, 1f)

    companion object {
        val FOCUS_END_PATTERN = longArrayOf(0, 400, 200, 400, 200, 600)
        val BREAK_END_PATTERN = longArrayOf(0, 250, 150, 250)
        val WARNING_PATTERN = longArrayOf(0, 120, 100, 120)
        const val DUCKED = 0.2f
        const val NOISE_PREVIEW_MILLIS = 8_000L
        const val ALARM_LIMIT_MILLIS = 12_000L
        private const val MAX_FOCUS_RETRIES = 3
    }
}
