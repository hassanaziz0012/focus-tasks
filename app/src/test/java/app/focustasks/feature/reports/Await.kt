package app.focustasks.feature.reports

import android.os.Looper
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import org.robolectric.Shadows.shadowOf

/** Waits, in real time, for data that Room loads on its own threads and the view model takes on the main looper. */
fun waitFor(condition: () -> Boolean) {
    val end = System.nanoTime() + 10_000_000_000
    while (true) {
        shadowOf(Looper.getMainLooper()).idle()
        if (condition()) return
        check(System.nanoTime() < end) { "Timed out" }
        Thread.sleep(10)
    }
}

fun ComposeTestRule.awaitTag(tag: String) = waitFor { onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
