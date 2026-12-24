package app.focustasks.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RunAsyncTest {
    @Test
    fun `a failing receiver does not crash the app`() {
        val uncaught = mutableListOf<Throwable>()
        val scope = CoroutineScope(UnconfinedTestDispatcher() + CoroutineExceptionHandler { _, e -> uncaught += e })
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = Unit
        }
        receiver.runAsync(scope) { throw IOException("No space left") }
        assertEquals(emptyList<Throwable>(), uncaught)
    }
}
