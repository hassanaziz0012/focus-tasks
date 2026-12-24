package app.focustasks.feature.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import app.focustasks.domain.sound.LoopRenderer
import java.nio.ByteOrder

/**
 * Gapless looping: `MediaPlayer.isLooping` leaves a gap, so the file is decoded to PCM once and a thread streams it
 * through [LoopRenderer] into an [AudioTrack].
 */
class AudioTrackNoiseOutput(private val context: Context) : NoiseOutput {
    private var current: Stream? = null

    /** The last decoded loop, at most 4.5 MB, so pause and resume are instant. */
    @Volatile
    private var cache: Pair<Noise, Pcm>? = null

    @Synchronized
    override fun play(noise: Noise, volume: Float) {
        current?.stopping = true
        current = Stream(noise, volume).also { it.start() }
    }

    @Synchronized
    override fun setVolume(volume: Float) {
        current?.volume = volume
    }

    @Synchronized
    override fun stop() {
        current?.stopping = true
        current = null
    }

    private class Pcm(val samples: ShortArray, val sampleRate: Int)

    private inner class Stream(private val noise: Noise, @Volatile var volume: Float) : Thread("noise-${noise.key}") {
        @Volatile
        var stopping = false

        override fun run() = safely("play white noise") {
            val wake = PartialWakeHold(context, "FocusTasks:noise")
            var track: AudioTrack? = null
            try {
                wake.acquire(MAX_WAKE_MILLIS)
                val pcm = cache?.takeIf { it.first == noise }?.second ?: decode(noise).also { cache = noise to it }
                if (stopping) return@safely
                track = createTrack(pcm.sampleRate).also { it.play() }
                stream(pcm, track)
            } finally {
                safely("close the track") {
                    track?.stop()
                    track?.release()
                }
                wake.release()
            }
        }

        private fun stream(pcm: Pcm, track: AudioTrack) {
            val renderer = LoopRenderer(pcm.samples)
            val chunk = ShortArray(CHUNK_FRAMES)
            var level = volume
            var fadingOut = false
            renderer.fadeTo(level, pcm.sampleRate * FADE_IN_MILLIS / 1000)
            while (true) {
                if (stopping && !fadingOut) {
                    fadingOut = true
                    renderer.fadeTo(0f, pcm.sampleRate * FADE_OUT_MILLIS / 1000)
                } else if (!fadingOut && volume != level) {
                    level = volume
                    renderer.fadeTo(level, pcm.sampleRate / 10)
                }
                if (fadingOut && renderer.finished) return
                renderer.render(chunk)
                if (track.write(chunk, 0, chunk.size) < 0) return
            }
        }
    }

    private fun createTrack(sampleRate: Int): AudioTrack {
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val minimum = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(attributes(AudioAttributes.USAGE_MEDIA, AudioAttributes.CONTENT_TYPE_MUSIC))
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STREAM)
            // About a third of a second, to ride out a busy CPU with the screen off.
            .setBufferSizeInBytes(maxOf(minimum * 2, sampleRate * 2 / 3))
            .build()
    }

    /** Decodes a mono raw resource, cut to the loop's exact length. */
    private fun decode(noise: Noise): Pcm {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            context.resources.openRawResourceFd(noise.res).use { extractor.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val format = extractor.getTrackFormat(0)
            extractor.selectTrack(0)
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val samples = ShortArray(noise.seconds * sampleRate)
            var count = 0
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var idle = 0
            while (count < samples.size && idle < 500) {
                if (!inputDone) {
                    val index = decoder.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val index = decoder.dequeueOutputBuffer(info, 10_000)
                if (index >= 0) {
                    val out = decoder.getOutputBuffer(index)!!
                    out.position(info.offset).limit(info.offset + info.size)
                    val shorts = out.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val take = minOf(shorts.remaining(), samples.size - count)
                    shorts.get(samples, count, take)
                    count += take
                    decoder.releaseOutputBuffer(index, false)
                    idle = 0
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else {
                    idle++
                }
            }
            check(count > 0) { "Nothing decoded from ${noise.key}" }
            return Pcm(if (count == samples.size) samples else samples.copyOf(count), sampleRate)
        } finally {
            codec?.release()
            extractor.release()
        }
    }

    private companion object {
        const val CHUNK_FRAMES = 2048
        const val FADE_IN_MILLIS = 800
        const val FADE_OUT_MILLIS = 500

        /** Longer than any focus phase; only a safety net. */
        const val MAX_WAKE_MILLIS = 4 * 60 * 60 * 1000L
    }
}
