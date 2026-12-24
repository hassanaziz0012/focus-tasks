package app.focustasks.feature.update

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.focustasks.domain.update.ReleaseInfo
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import org.junit.Assert.assertEquals
import org.junit.Test

private val release = ReleaseInfo(
    version = "1.1.0",
    notes = "### Added\n\n- **Calendar view** for planned tasks\n- A new rain sound\n\n### Fixed\n\n- The timer keeps its count after a restart",
    apkUrl = "https://example.invalid/a.apk",
    apkSize = 24_000_000,
    checksumUrl = "https://example.invalid/a.sha256",
)

private val available = UpdateState(installedVersion = "1.0.0", release = release, lastCheckedAt = 1_768_384_800_000)

class UpdatesScreenTest : ScreenTest() {
    private val clicks = mutableListOf<String>()
    private val callbacks = UpdateCallbacks(
        check = { clicks += "check" },
        download = { clicks += "download" },
        cancel = { clicks += "cancel" },
        install = { clicks += "install" },
        later = { clicks += "later" },
        skip = { clicks += "skip" },
        setAutoCheck = { clicks += "auto $it" },
    )

    private fun screen(state: UpdateState) = show { UpdatesScreen(state, autoCheck = true, callbacks, onBack = {}) }

    private fun tap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    @Test
    fun availableReleaseOffersDownloadLaterAndSkip() {
        screen(available)
        tap(UpdateTags.CHECK)
        tap(UpdateTags.DOWNLOAD)
        tap(UpdateTags.LATER)
        tap(UpdateTags.SKIP)
        tap(UpdateTags.AUTO)
        assertEquals(listOf("check", "download", "later", "skip", "auto false"), clicks)
    }

    @Test
    fun downloadCanBeCancelled() {
        screen(available.copy(stage = UpdateStage.DOWNLOADING, downloaded = 6_000_000, total = 24_000_000))
        compose.onNodeWithTag(UpdateTags.PROGRESS).performScrollTo().assertIsDisplayed()
        tap(UpdateTags.CANCEL)
        assertEquals(listOf("cancel"), clicks)
    }

    @Test
    fun readyDownloadCanBeInstalled() {
        screen(available.copy(stage = UpdateStage.READY))
        tap(UpdateTags.INSTALL)
        assertEquals(listOf("install"), clicks)
    }

    @Test
    fun errorsAreSpelledOut() {
        screen(UpdateState(installedVersion = "1.0.0", error = UpdateError.Offline))
        compose.onNodeWithTag(UpdateTags.ERROR).assertTextContains("Could not reach GitHub", substring = true)
    }

    @Test
    fun dialogShowsTheChangelogAndChoices() {
        show { UpdateDialog(available, callbacks) }
        compose.onNodeWithTag(UpdateTags.CHANGELOG).assertIsDisplayed()
        compose.onNodeWithTag(UpdateTags.DOWNLOAD).performClick()
        compose.onNodeWithTag(UpdateTags.LATER).performClick()
        compose.onNodeWithTag(UpdateTags.SKIP).performClick()
        assertEquals(listOf("download", "later", "skip"), clicks)
    }

    @Test
    fun screenshots() {
        screenshot("update_available") { UpdatesScreen(available, autoCheck = true, callbacks, onBack = {}) }
        screenshot("update_downloading", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark)) {
            UpdatesScreen(
                available.copy(stage = UpdateStage.DOWNLOADING, downloaded = 9_000_000, total = 24_000_000),
                autoCheck = true,
                callbacks,
                onBack = {},
            )
        }
        screenshot("update_dialog", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark, ScreenVariant.PhoneLargeText)) {
            UpdateDialog(available, callbacks)
        }
    }
}
