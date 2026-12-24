package app.focustasks.domain.strict

/**
 * Tells from gravity along the screen's axis (+9.8 lying face up, -9.8 face down) whether the phone lies on its face.
 * Two thresholds and a settling time keep a bump on the table from counting as lifting it.
 */
class FlipDetector {
    /** Null until the first reading. */
    var faceDown: Boolean? = null
        private set

    private var changingSince: Long? = null

    /** Returns [faceDown] after this reading. */
    fun add(z: Float, atMillis: Long): Boolean? {
        val current = faceDown
        val seen = when {
            z <= DOWN -> true
            z >= UP -> false
            else -> current ?: false
        }
        when {
            current == null -> faceDown = seen
            seen == current -> changingSince = null
            else -> {
                val since = changingSince ?: atMillis.also { changingSince = it }
                if (atMillis - since >= SETTLE_MILLIS) {
                    faceDown = seen
                    changingSince = null
                }
            }
        }
        return faceDown
    }

    companion object {
        const val DOWN = -7.5f
        const val UP = -5f
        const val SETTLE_MILLIS = 600L
    }
}
