package app.focustasks.feature.sound

class FakeSoundOutputs {
    /** "rain@0.5", "volume@0.1", "stop" */
    val noise = mutableListOf<String>()
    val alarms = mutableListOf<Int>()
    var alarmStops = 0
    var finishAlarm: () -> Unit = {}
    val effects = mutableListOf<Int>()
    val vibrations = mutableListOf<LongArray>()
    val spoken = mutableListOf<String>()
    var focusGranted = true
    var focusHeld = false
    var changeFocus: (FocusChange) -> Unit = {}
    var awake = false

    val outputs = SoundOutputs(
        noise = object : NoiseOutput {
            override fun play(noise: Noise, volume: Float) {
                this@FakeSoundOutputs.noise += "${noise.key}@$volume"
            }
            override fun setVolume(volume: Float) {
                noise += "volume@$volume"
            }
            override fun stop() {
                noise += "stop"
            }
        },
        alarm = object : OneShotOutput {
            override fun play(res: Int, volume: Float, onDone: () -> Unit) {
                alarms += res
                finishAlarm = onDone
            }
            override fun stop() {
                alarmStops++
            }
        },
        effects = object : OneShotOutput {
            override fun play(res: Int, volume: Float, onDone: () -> Unit) {
                effects += res
            }
            override fun stop() = Unit
        },
        vibration = object : VibrationOutput {
            override fun vibrate(pattern: LongArray) {
                vibrations += pattern
            }
            override fun cancel() = Unit
        },
        speech = object : SpeechOutput {
            override fun speak(text: String) {
                spoken += text
            }
            override fun shutdown() = Unit
        },
        gate = object : AudioGate {
            override fun request(onChange: (FocusChange) -> Unit): Boolean {
                changeFocus = onChange
                if (focusGranted) focusHeld = true
                return focusGranted
            }
            override fun abandon() {
                focusHeld = false
            }
        },
        wake = object : WakeHold {
            override fun acquire(timeoutMillis: Long) {
                awake = true
            }
            override fun release() {
                awake = false
            }
        },
    )
}
