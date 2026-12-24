package app.focustasks.domain.sound

/**
 * Turns a mono PCM loop into an endless stream. The read position wraps sample-exactly, so there is no gap at the
 * loop point. The volume moves linearly to its target, which gives fade-in, fade-out and click-free changes.
 */
class LoopRenderer(private val loop: ShortArray) {
    init {
        require(loop.isNotEmpty())
    }

    var position: Int = 0
        private set
    var gain: Float = 0f
        private set
    private var target = 0f
    private var step = 0f

    /** Reach [level] (0..1) after [frames] samples. */
    fun fadeTo(level: Float, frames: Int) {
        target = level.coerceIn(0f, 1f)
        step = (target - gain) / frames.coerceAtLeast(1)
    }

    /** Faded out: nothing more will be heard. */
    val finished: Boolean get() = gain == 0f && target == 0f

    fun render(out: ShortArray) {
        for (i in out.indices) {
            if (gain != target) {
                gain += step
                if (step == 0f || (step > 0 && gain >= target) || (step < 0 && gain <= target)) gain = target
            }
            out[i] = (loop[position] * gain).toInt().toShort()
            position++
            if (position == loop.size) position = 0
        }
    }
}
