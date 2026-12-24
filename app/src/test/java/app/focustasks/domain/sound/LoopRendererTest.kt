package app.focustasks.domain.sound

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopRendererTest {
    private val loop = ShortArray(7) { (1000 + it).toShort() }

    @Test
    fun wrapsWithoutGapOrRepeatWhateverTheChunkSize() {
        listOf(1, 3, 7, 10, 23).forEach { chunk ->
            val renderer = LoopRenderer(loop).apply { fadeTo(1f, 1) }
            val out = mutableListOf<Short>()
            val buffer = ShortArray(chunk)
            while (out.size < 70) {
                renderer.render(buffer)
                out += buffer.toList()
            }
            assertArrayEquals(ShortArray(out.size) { loop[it % 7] }, out.toShortArray())
            assertEquals(out.size % 7, renderer.position)
        }
    }

    @Test
    fun aChunkLongerThanTheLoopGoesRoundSeveralTimes() {
        val renderer = LoopRenderer(shortArrayOf(1, 2)).apply { fadeTo(1f, 1) }
        val buffer = ShortArray(5)
        renderer.render(buffer)
        assertArrayEquals(shortArrayOf(1, 2, 1, 2, 1), buffer)
        assertEquals(1, renderer.position)
    }

    @Test
    fun fadesInAndOutLinearly() {
        val renderer = LoopRenderer(ShortArray(3) { 1000 })
        renderer.fadeTo(1f, 4)
        val buffer = ShortArray(6)
        renderer.render(buffer)
        assertArrayEquals(shortArrayOf(250, 500, 750, 1000, 1000, 1000), buffer)
        assertFalse(renderer.finished)
        renderer.fadeTo(0f, 2)
        renderer.render(buffer)
        assertArrayEquals(shortArrayOf(500, 0, 0, 0, 0, 0), buffer)
        assertTrue(renderer.finished)
    }

    @Test
    fun volumeIsClamped() {
        val renderer = LoopRenderer(shortArrayOf(1000)).apply { fadeTo(3f, 1) }
        val buffer = ShortArray(2)
        renderer.render(buffer)
        assertArrayEquals(shortArrayOf(1000, 1000), buffer)
    }
}
