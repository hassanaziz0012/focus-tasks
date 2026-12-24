package app.focustasks.e2e

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.platform.app.InstrumentationRegistry
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.feature.update.AndroidApkInspector
import app.focustasks.feature.update.AndroidApkInstaller
import app.focustasks.feature.update.UpdateTags
import app.focustasks.feature.update.sha256
import app.focustasks.testing.FakeHttpServer
import app.focustasks.testing.FakeResponse
import app.focustasks.testing.releaseJson
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

private const val VERSION = "99.0.0"

/**
 * The whole update against a fake GitHub on the device. The "new release" is the app's own APK, and the installed
 * app is pretended to be one version older, so the package and signing certificate checks run for real.
 */
class UpdateE2eTest : E2eTest() {
    private var server: FakeHttpServer? = null

    /** Set per test before the download. */
    @Volatile
    private var apk = ByteArray(0)

    @Volatile
    private var checksum = ""

    override suspend fun prepare() {
        val updates = container.updateModule
        container.settings.update { it.copy(update = it.update.copy(autoCheck = true)) }
        val real = AndroidApkInspector(context).installed()
        updates.testInstalled = real.copy(versionName = "0.0.1", versionCode = real.versionCode - 1)
        updates.testInstallAllowed = false
        serve(File(context.applicationInfo.sourceDir).readBytes())
        server = FakeHttpServer(TestApp.FAKE_GITHUB_PORT) { request ->
            val base = "http://127.0.0.1:${TestApp.FAKE_GITHUB_PORT}"
            when {
                request.path.endsWith("/releases/latest") ->
                    FakeResponse(releaseJson(VERSION, base, apk.size, notes = "- Shiny new things"))
                request.path.endsWith(".sha256") -> FakeResponse("$checksum  focus-tasks-$VERSION.apk\n")
                else -> FakeResponse(body = apk)
            }
        }
    }

    @After
    fun stopServer() {
        server?.close()
        container.updateModule.testInstalled = null
        container.updateModule.testInstallAllowed = false
    }

    private fun serve(bytes: ByteArray, hash: String = sha256(bytes)) {
        apk = bytes
        checksum = hash
    }

    private fun download() {
        waitForTag(UpdateTags.PROMPT, 30_000)
        compose.onAllNodesWithText("Shiny new things", substring = true)[0].assertIsDisplayed()
        compose.onNodeWithTag(UpdateTags.DOWNLOAD).performClick()
    }

    private fun assertRefused(message: String) {
        download()
        waitForTag(UpdateTags.ERROR, 90_000)
        compose.onNodeWithTag(UpdateTags.ERROR).assertTextContains(message, substring = true)
        assertEquals(emptyList<String>(), File(context.cacheDir, "updates").list().orEmpty().toList())
    }

    @Test
    fun wrongChecksumIsRefused() {
        serve(apk, hash = "0".repeat(64))
        assertRefused("checksum")
    }

    @Test
    fun otherSigningCertificateIsRefused() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        serve(assets.open("other-signer-apk.bin").use { it.readBytes() })
        assertRefused("different key")
    }

    @Test
    fun missingInstallPermissionIsExplained() {
        download()
        waitForTag(UpdateTags.INSTALL, 90_000)
        compose.onNodeWithTag(UpdateTags.INSTALL).performScrollTo().performClick()
        waitForTag(CommonTags.CONFIRM, 30_000)
    }

    @Test
    fun verifiedDownloadIsHandedToTheInstaller() {
        download()
        waitForTag(UpdateTags.INSTALL, 90_000)
        container.updateModule.testInstallAllowed = true
        Intents.init()
        try {
            Intents.intending(hasAction(Intent.ACTION_VIEW))
                .respondWith(Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null))
            compose.onNodeWithTag(UpdateTags.INSTALL).performScrollTo().performClick()
            compose.waitUntil(30_000) {
                Intents.getIntents().any { it.action == Intent.ACTION_VIEW && it.type == AndroidApkInstaller.APK_TYPE }
            }
        } finally {
            Intents.release()
        }
    }
}
