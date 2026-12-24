package app.focustasks.core.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FormattingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun durations() {
        assertEquals("0 min", formatDuration(context, 59_000))
        assertEquals("25 min", formatDuration(context, 25 * 60_000))
        assertEquals("2 h", formatDuration(context, 120 * 60_000))
        assertEquals("1 h 5 min", formatDuration(context, 65 * 60_000))
    }

    @Test
    fun `a countdown never shows zero while time is left`() {
        assertEquals("25:00", formatCountdown(25 * 60_000L))
        assertEquals("00:01", formatCountdown(1))
        assertEquals("00:00", formatCountdown(0))
        assertEquals("1:00:00", formatElapsed(3_600_999))
    }

    @Test
    fun days() {
        val today = LocalDate.of(2026, 1, 14)
        assertEquals("Today", formatDay(context, today, today))
        assertEquals("Tomorrow", formatDay(context, today.plusDays(1), today))
        assertEquals("Yesterday", formatDay(context, today.minusDays(1), today))
        assertEquals("Tue, Jan 20", formatDay(context, LocalDate.of(2026, 1, 20), today))
        assertEquals("Jan 20, 2027", formatDay(context, LocalDate.of(2027, 1, 20), today))
    }
}
