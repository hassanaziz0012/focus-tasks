package app.focustasks.feature.sound

import app.focustasks.data.settings.SoundSettings
import app.focustasks.domain.timer.TimerPhase
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoundCatalogTest {
    /** The granule position of the last Ogg page is the number of samples in the file. */
    private fun samples(file: File): Long {
        val bytes = file.readBytes()
        val last = (bytes.size - 27 downTo 0).first { at -> "OggS".indices.all { bytes[at + it] == "OggS"[it].code.toByte() } }
        return ByteBuffer.wrap(bytes, last + 6, 8).order(ByteOrder.LITTLE_ENDIAN).long
    }

    @Test
    fun declaredLoopLengthsMatchTheFiles() {
        Noise.entries.forEach {
            assertEquals(it.name, it.seconds * 44_100L, samples(File("src/main/res/raw/noise_${it.key}.ogg")))
        }
    }

    @Test
    fun everyRequiredNoiseIsOffered() {
        val required = "tick_tock countdown rain stream ocean wind crickets bonfire cafe library classroom forest white pink brown"
        assertEquals(required.split(" "), Noise.entries.map { it.key })
    }

    @Test
    fun alarmKeys() {
        assertNull(Alarm.resolve(SoundSettings.SILENT, TimerPhase.FOCUS))
        assertEquals(Alarm.CHIMES, Alarm.resolve("default", TimerPhase.FOCUS))
        assertEquals(Alarm.MARIMBA, Alarm.resolve("default", TimerPhase.LONG_BREAK))
        assertEquals(Alarm.HARP, Alarm.resolve("harp", TimerPhase.FOCUS))
        assertEquals(Alarm.CHIMES, Alarm.resolve("gone", TimerPhase.FOCUS))
    }
}
