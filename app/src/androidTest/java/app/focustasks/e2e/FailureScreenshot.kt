package app.focustasks.e2e

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** Takes a picture of the screen when a test fails. `scripts/e2e.sh` collects them. */
class FailureScreenshot : TestWatcher() {
    override fun failed(e: Throwable?, description: Description) {
        val name = "${description.testClass.simpleName}_${description.methodName}".replace(Regex("[^A-Za-z0-9_]"), "_")
        // Written by the shell, so the file is still there after the app is uninstalled.
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /data/local/tmp/e2e-screens/$name.png")
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
