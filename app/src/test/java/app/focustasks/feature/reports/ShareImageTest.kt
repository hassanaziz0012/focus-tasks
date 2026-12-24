package app.focustasks.feature.reports

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareImageTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val content = ShareContent(
        title = "Focus report",
        period = "Wednesday, January 14, 2026",
        total = "1 h 15 min",
        summary = "3 pomodoros · 1 task done",
        sections = listOf(
            ShareSection(
                "Schedule",
                listOf(
                    ShareRow("8:00 AM – 8:25 AM", "Write the quarterly report, including every appendix there is", 0f, 0xFF4684DC.toInt()),
                    ShareRow("8:30 AM – 8:55 AM", "Do the laundry", 0f, 0xFF58914A.toInt()),
                ),
            ),
            ShareSection("By project", listOf(ShareRow("Client work", "50 min", 0.66f, 0xFF4684DC.toInt()), ShareRow("Home", "25 min", 0.34f, null))),
        ),
        footer = "Focus Tasks",
    )
    private val palette = SharePalette(0xFFFFF8F4.toInt(), 0xFFF8ECE2.toInt(), 0xFF211A13.toInt(), 0xFF51453A.toInt(), 0xFF865300.toInt())

    /** Other tests must not inherit this test's folders. */
    @After
    fun cleanUp() = forgetFileProviderPaths()

    @Test
    fun drawsAndWritesAPicture() {
        val bitmap = drawShareImage(content, palette)
        assertEquals(1080, bitmap.width)
        assertNotEquals(palette.background, bitmap.getPixel(40, 500))
        // Kept beside the screenshots, to look at.
        File(System.getProperty("screenshots.dir")!!).mkdirs()
        File(System.getProperty("screenshots.dir")!!, "reports_share_image.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        forgetFileProviderPaths()
        val uri = writeShareImage(context, content, palette)
        assertEquals("${context.packageName}.files", uri.authority)
        assertEquals(bitmap.height, BitmapFactory.decodeFile(File(context.cacheDir, "shared/report.png").path).height)
    }
}
