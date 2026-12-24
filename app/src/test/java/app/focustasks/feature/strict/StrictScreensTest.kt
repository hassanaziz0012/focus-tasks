package app.focustasks.feature.strict

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.focustasks.core.AppPermission
import app.focustasks.core.nav.RecordingNavigator
import app.focustasks.core.nav.StrictAppsDest
import app.focustasks.core.nav.StrictSettingsDest
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.data.db.AppListType
import app.focustasks.data.settings.StrictPenalty
import app.focustasks.data.settings.StrictRule
import app.focustasks.data.settings.StrictSettings
import app.focustasks.domain.strict.ViolationKind
import app.focustasks.feature.settings.PermissionTags
import app.focustasks.feature.settings.PermissionsRoute
import app.focustasks.feature.settings.PermissionsScreen
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf

class StrictScreensTest : ScreenTest() {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val phone = StrictPhone(context)
    private val navigator = RecordingNavigator()
    private val strict get() = container.settings.settings.value.strict
    private val phones = listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark)

    @Before
    fun setUp() {
        phone.addMotionSensor()
        phone.allowUsage(false)
        listOf(
            "Aurora News" to 0xFF3F6DB5, "Birdsong" to 0xFF2E9E8F, "Blockfall" to 0xFF8C4FB0, "Café Finder" to 0xFFB5623F,
            "Chatter" to 0xFF3FA05A, "Clips" to 0xFFD0453E, "Dailygram" to 0xFFCB4B8A, "Maps" to 0xFF4E8B3A,
            "Notebook" to 0xFFD9A520, "Photos" to 0xFF5667C7, "Streambox" to 0xFFB02A30, "Weather" to 0xFF2F93C9,
        ).forEach { (name, color) -> phone.install("com.example.${name.first().lowercase()}${name.length}", name, color = color.toInt()) }
    }

    private fun allowAll() {
        phone.allowUsage()
        phone.allowOverlay()
        shadowOf(context as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun set(strict: StrictSettings) = runBlocking { container.settings.update { it.copy(strict = strict) }; Unit }

    private fun click(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    /** Room answers on its own threads. */
    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(5_000) { compose.waitForIdle(); condition() }

    private fun waitForState(tag: String, state: ToggleableState) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasTestTag(tag) and SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, state))
            .fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForTag(tag: String) = waitFor { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForText(text: String) = waitFor { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun startedAction(): String? = shadowOf(context as Application).nextStartedActivity?.action

    // Settings

    @Test
    fun `block apps explains usage access before opening the settings`() {
        show { StrictSettingsRoute(navigator) }
        click(StrictTags.rule(StrictRule.BLOCK_APPS))
        assertEquals(setOf(StrictRule.BLOCK_APPS), strict.rules)
        compose.onNodeWithText("only while a pomodoro runs", substring = true).assertExists()
        compose.onNodeWithText("nothing leaves your phone", substring = true).assertExists()
        assertEquals(null, startedAction())
        click(CommonTags.CONFIRM)
        assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, startedAction())
    }

    @Test
    fun `refusing keeps the rule and says what does not work`() {
        show { StrictSettingsRoute(navigator) }
        click(StrictTags.rule(StrictRule.BLOCK_APPS))
        click(CommonTags.DISMISS)
        waitForState(StrictTags.rule(StrictRule.BLOCK_APPS), ToggleableState.On)
        waitForTag(StrictTags.missing(AppPermission.USAGE_ACCESS))
        click(StrictTags.missing(AppPermission.USAGE_ACCESS))
        compose.onNodeWithTag(CommonTags.CONFIRM).assertExists()
    }

    @Test
    fun `with everything allowed nothing is asked`() {
        allowAll()
        show { StrictSettingsRoute(navigator) }
        click(StrictTags.rule(StrictRule.BLOCK_APPS))
        compose.onNodeWithTag(CommonTags.CONFIRM).assertDoesNotExist()
        waitForTag(StrictTags.APPS)
        compose.onNodeWithTag(StrictTags.missing(AppPermission.USAGE_ACCESS)).assertDoesNotExist()
        click(StrictTags.APPS)
        assertEquals(listOf(StrictAppsDest), navigator.visited)
    }

    @Test
    fun `master switch, penalty and grace period are saved`() {
        allowAll()
        show { StrictSettingsRoute(navigator) }
        compose.onNodeWithTag(StrictTags.MASTER).assertIsOff().performClick()
        waitForState(StrictTags.MASTER, ToggleableState.On)
        assertEquals(setOf(StrictRule.STAY_IN_APP), strict.rules)
        compose.onNodeWithText("Pause").performScrollTo().performClick()
        assertEquals(StrictPenalty.PAUSE, strict.penalty)
        compose.onNodeWithText("15 s").assertDoesNotExist()
        compose.onNode(hasContentDescription("Increase Time to come back")).performScrollTo().performClick()
        assertEquals(15, strict.gracePeriodSeconds)
        waitForState(StrictTags.MASTER, ToggleableState.On)
        click(StrictTags.MASTER)
        waitFor { !strict.enabled }
    }

    // App list

    private fun scrollTo(tag: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag(tag))

    @Test
    fun `apps can be searched, picked, all selected and cleared`() {
        show { StrictAppsRoute(navigator) }
        val chat = StrictAppsTags.app("com.example.c7")
        fun waitForList(type: AppListType, vararg labels: String) =
            waitFor { runBlocking { container.strictApps.observe(type).first().map { it.label } } == labels.toList() }

        waitForTag(StrictAppsTags.SELECT_ALL)
        scrollTo(chat)
        compose.onNodeWithTag(chat).assertIsOff().performClick()
        waitForState(chat, ToggleableState.On)
        waitForList(AppListType.BLOCK, "Chatter")

        // Accents and case do not matter, and "all" means what is shown.
        compose.onNodeWithTag(StrictAppsTags.SEARCH).performTextInput("cafe")
        compose.onNodeWithTag(StrictAppsTags.SELECT_ALL).performClick()
        waitForList(AppListType.BLOCK, "Café Finder", "Chatter")
        waitForState(StrictAppsTags.app("com.example.c11"), ToggleableState.On)
        compose.onNodeWithTag(StrictAppsTags.CLEAR).performClick()
        waitForList(AppListType.BLOCK, "Chatter")

        // Each mode has its own list.
        scrollTo(StrictAppsTags.LIST_TYPE)
        compose.onNodeWithText("Allow only").performClick()
        waitFor { strict.listType == AppListType.ALLOW }
        waitForList(AppListType.ALLOW)
    }

    @Test
    fun `a search without a match says so`() {
        show { StrictAppsRoute(navigator) }
        compose.onNodeWithTag(StrictAppsTags.SEARCH).performTextInput("zzz")
        waitForTag(CommonTags.EMPTY_STATE)
    }

    // Timer screen

    @Test
    fun `the chip opens the selector, which leads to the settings`() {
        allowAll()
        show { StrictModeChip(navigator) }
        compose.onNodeWithText("Strict mode off").assertIsDisplayed()
        compose.onNodeWithTag(StrictTags.CHIP).performClick()
        click(StrictTags.rule(StrictRule.FLIP_PHONE))
        assertEquals(setOf(StrictRule.FLIP_PHONE), strict.rules)
        waitForState(StrictTags.MASTER, ToggleableState.On)
        click(StrictTags.MASTER)
        waitFor { !strict.enabled }
        click(StrictTags.ALL_SETTINGS)
        assertEquals(listOf(StrictSettingsDest), navigator.visited)
        compose.onNodeWithTag(StrictTags.SHEET).assertDoesNotExist()
    }

    @Test
    fun `the chip shows the countdown`() {
        show { StrictModeChip(StrictSettings().withRule(StrictRule.FLIP_PHONE, true), StrictStatus(true, 7, ViolationKind.PHONE_LIFTED), {}) }
        compose.onNodeWithText("Turn the phone over · 7 s").assertIsDisplayed()
    }

    // Permissions

    @Test
    fun `permissions are listed with their state and explained`() {
        phone.allowOverlay()
        show { PermissionsRoute(navigator) }
        click(PermissionTags.row(AppPermission.USAGE_ACCESS))
        compose.onNodeWithText("Allow restricted settings", substring = true).assertExists()
        click(CommonTags.CONFIRM)
        assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, startedAction())
        compose.onNodeWithText("Not allowed").assertExists()
        compose.onNodeWithText("Allowed").assertExists()
    }

    // Pictures

    private fun preset() {
        allowAll()
        set(StrictSettings(enabled = true, blockApps = true, preventLeaving = true))
        runBlocking {
            listOf("Chatter" to "c7", "Clips" to "c5", "Dailygram" to "d9", "Streambox" to "s9", "Blockfall" to "b9")
                .forEach { (label, id) -> container.strictApps.set("com.example.$id", label, AppListType.BLOCK, true) }
        }
    }

    @Test
    fun settingsPictures() {
        preset()
        screenshot("strict_settings", prepare = { waitForText("5 apps blocked") }) { StrictSettingsRoute(navigator) }
    }

    @Test
    fun settingsOffPictures() = screenshot("strict_settings_off", phones) { StrictSettingsRoute(navigator) }

    @Test
    fun settingsMissingPictures() {
        set(StrictSettings(enabled = true, blockApps = true))
        screenshot("strict_settings_missing", phones) { StrictSettingsRoute(navigator) }
    }

    @Test
    fun appPictures() {
        preset()
        screenshot("strict_apps", prepare = { waitForText("5 apps blocked") }) { StrictAppsRoute(navigator) }
    }

    @Test
    fun sheetPictures() {
        preset()
        screenshot(
            "strict_sheet",
            phones + ScreenVariant.PhoneLandscape,
            prepare = {
                compose.onNodeWithTag(StrictTags.CHIP).performClick()
                waitForText("5 apps blocked")
            },
        ) { Column(Modifier.systemBarsPadding().padding(16.dp)) { StrictModeChip(navigator) } }
    }

    @Test
    fun chipPictures() = screenshot("strict_chip", phones) {
        Column(Modifier.systemBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val one = StrictSettings().withRule(StrictRule.BLOCK_APPS, true)
            StrictModeChip(StrictSettings(), StrictStatus(), {})
            StrictModeChip(one, StrictStatus(true), {})
            StrictModeChip(one.withRule(StrictRule.FLIP_PHONE, true), StrictStatus(true), {})
            StrictModeChip(one, StrictStatus(true, 7, ViolationKind.PHONE_LIFTED), {})
        }
    }

    @Test
    fun blockPictures() = screenshot("strict_block") { BlockScreen("Streambox", "17:42", false, {}, {}, {}, {}) }

    @Test
    fun permissionPictures() = screenshot("strict_permissions") {
        PermissionsScreen(
            AppPermission.entries,
            listOf(AppPermission.USAGE_ACCESS, AppPermission.OVERLAY, AppPermission.BATTERY_UNRESTRICTED),
            {},
            {},
        )
    }

    @Test
    fun explainerPictures() = screenshot(
        "strict_explainer",
        phones,
        prepare = { click(PermissionTags.row(AppPermission.USAGE_ACCESS)) },
    ) { PermissionsRoute(navigator) }
}
