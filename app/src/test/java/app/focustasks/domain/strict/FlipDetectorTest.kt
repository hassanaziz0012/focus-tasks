package app.focustasks.domain.strict

import app.focustasks.data.settings.StrictRule
import app.focustasks.data.settings.StrictSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FlipDetectorTest {
    private val detector = FlipDetector()
    private var at = 0L

    private fun hold(z: Float, millis: Long): Boolean? {
        repeat((millis / 100).toInt()) { detector.add(z, at.also { at += 100 }) }
        return detector.faceDown
    }

    @Test
    fun `the first reading counts at once`() {
        assertNull(detector.faceDown)
        assertEquals(true, detector.add(-9.8f, 0))
        assertEquals(false, FlipDetector().add(9.8f, 0))
        assertEquals("standing on its edge is not face down", false, FlipDetector().add(-6f, 0))
    }

    @Test
    fun `a bump on the table is ignored`() {
        hold(-9.8f, 1_000)
        assertEquals(true, hold(2f, 400))
        assertEquals(true, hold(-9.8f, 200))
        assertEquals(true, hold(2f, 600))
    }

    @Test
    fun `lifting and putting down are seen once they settle`() {
        hold(-9.8f, 1_000)
        assertEquals(false, hold(0f, 800))
        assertEquals(true, hold(-9.8f, 800))
    }

    @Test
    fun `between the thresholds nothing changes`() {
        hold(-9.8f, 500)
        assertEquals(true, hold(-6f, 5_000))
        hold(9.8f, 1_000)
        assertEquals(false, hold(-6f, 5_000))
    }
}

class StrictSettingsTest {
    @Test
    fun `switching on without a rule picks the one without permissions`() {
        assertEquals(setOf(StrictRule.STAY_IN_APP), StrictSettings().withEnabled(true).rules)
    }

    @Test
    fun `off keeps the choice but enforces nothing`() {
        val off = StrictSettings().withRule(StrictRule.FLIP_PHONE, true).withEnabled(false)
        assertEquals(emptySet<StrictRule>(), off.rules)
        assertEquals(setOf(StrictRule.FLIP_PHONE), off.withEnabled(true).rules)
    }

    @Test
    fun `picking a rule while off switches only that one on`() {
        val off = StrictSettings(preventLeaving = true)
        assertEquals(setOf(StrictRule.BLOCK_APPS), off.withRule(StrictRule.BLOCK_APPS, true).rules)
    }

    @Test
    fun `removing the last rule switches strict mode off`() {
        val one = StrictSettings().withRule(StrictRule.FLIP_PHONE, true)
        assertEquals(false, one.withRule(StrictRule.FLIP_PHONE, false).enabled)
    }
}
