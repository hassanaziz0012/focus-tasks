package app.focustasks.feature.settings

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.focustasks.core.nav.AboutDest
import app.focustasks.core.nav.Dest
import app.focustasks.core.nav.LicensesDest
import app.focustasks.core.nav.Navigator
import app.focustasks.core.nav.UpdatesDest
import app.focustasks.core.ui.components.CommonTags
import app.focustasks.data.settings.OptionalFeature
import app.focustasks.data.settings.ThemeMode
import app.focustasks.data.settings.ThemeScheme
import app.focustasks.domain.tasks.SmartList
import app.focustasks.testing.ScreenTest
import app.focustasks.testing.ScreenVariant
import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsScreensTest : ScreenTest() {
    private val opened = mutableListOf<Dest>()
    private val navigator = object : Navigator {
        override fun navigate(dest: Dest) {
            opened += dest
        }

        override fun back() {}
    }

    private val settings get() = container.settings.settings.value

    private fun tap(tag: String) {
        compose.onNodeWithTag(tag).performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun appearanceChoicesAreSaved() {
        show { AppearanceRoute(navigator) }
        compose.onNodeWithText("Dark").performClick()
        compose.waitForIdle()
        assertEquals(ThemeMode.DARK, settings.appearance.themeMode)

        tap(SettingsTags.scheme(ThemeScheme.LAGOON.name))
        assertEquals(ThemeScheme.LAGOON, settings.appearance.scheme)
        assertEquals(false, settings.appearance.dynamicColor)
        compose.onNodeWithTag(SettingsTags.scheme(ThemeScheme.LAGOON.name)).assertIsSelected()

        tap(SettingsTags.DYNAMIC_COLOR)
        assertEquals(true, settings.appearance.dynamicColor)
        tap(SettingsTags.AMOLED)
        assertEquals(true, settings.appearance.amoledBlack)
    }

    @Test
    fun generalChoicesAreSaved() {
        show { GeneralSettingsRoute(navigator) }
        compose.onNodeWithText("Mon").performClick()
        compose.waitForIdle()
        assertEquals(DayOfWeek.MONDAY, settings.general.weekStart)

        compose.onNodeWithTag(SettingsTags.feature(OptionalFeature.FOREST.name)).performScrollTo().assertIsOn()
        tap(SettingsTags.feature(OptionalFeature.FOREST.name))
        assertEquals(setOf(OptionalFeature.FOREST), settings.general.hiddenFeatures)
        tap(SettingsTags.smartList(SmartList.SOMEDAY.name))
        assertEquals(setOf(SmartList.SOMEDAY), settings.tasks.hiddenSmartLists)

        tap(SettingsTags.DAY_START)
        compose.onNodeWithTag(CommonTags.CONFIRM).performClick()
        compose.onNodeWithTag(CommonTags.CONFIRM).assertDoesNotExist()
    }

    @Test
    fun dailyRemindersAndSnoozeAreSaved() {
        show { NotificationSettingsRoute(navigator) }
        compose.onNodeWithTag(SettingsTags.DAILY_PLAN_TIME).assertIsNotEnabled()
        tap(SettingsTags.DAILY_PLAN)
        assertTrue(settings.notifications.dailyPlan)
        // Robolectric grants nothing, so turning it on explains the permission first.
        if (compose.onAllNodesWithTagCount(CommonTags.DISMISS) > 0) {
            compose.onNodeWithTag(CommonTags.DISMISS).performClick()
            compose.waitForIdle()
        }
        tap(SettingsTags.DAILY_REVIEW)
        assertTrue(settings.notifications.dailyReview)
    }

    @Test
    fun deniedAccessIsExplainedWithAWayToFixIt() {
        val asked = mutableListOf<String>()
        show {
            NotificationSettingsScreen(
                settings = settings.notifications,
                access = NotificationAccess(notifications = false, exactAlarms = false),
                onChange = {},
                onAllow = { asked += it.name },
                onOpenChannel = { asked += it },
                onOpenAll = {},
                onBack = {},
            )
        }
        tap(SettingsTags.ALLOW_NOTIFICATIONS)
        tap(SettingsTags.ALLOW_EXACT_ALARMS)
        tap(SettingsTags.channel("task_reminders"))
        assertEquals(listOf("NOTIFICATIONS", "EXACT_ALARMS", "task_reminders"), asked)
    }

    @Test
    fun aboutLinksToUpdatesAndLicences() {
        show { AboutRoute(navigator) }
        tap(SettingsTags.UPDATES)
        tap(SettingsTags.LICENSES)
        assertEquals(listOf(UpdatesDest, LicensesDest), opened)
        compose.onNodeWithText("github.com/hassanaziz0012/focus-tasks").assertExists()
    }

    @Test
    fun screenshots() {
        screenshot("settings_appearance") { AppearanceRoute(navigator) }
        screenshot("settings_general", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneLargeText)) { GeneralSettingsRoute(navigator) }
        screenshot("settings_notifications", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark, ScreenVariant.PhoneLargeText)) {
            NotificationSettingsScreen(settings.notifications, NotificationAccess(notifications = false), {}, {}, {}, {}, {})
        }
        screenshot("settings_about") { AboutRoute(navigator) }
        screenshot("settings_licenses", listOf(ScreenVariant.PhoneLight)) { LicensesRoute(navigator) }
        screenshot("widgets_config", listOf(ScreenVariant.PhoneLight, ScreenVariant.PhoneDark)) {
            app.focustasks.feature.widgets.WidgetConfigScreen(
                listOf("Tasks" to "inbox", "Client work" to "work", "Home" to "home").mapIndexed { index, (name, icon) ->
                    app.focustasks.data.db.ProjectEntity(id = index + 1L, name = name, color = 0, icon = icon, createdAt = 0)
                },
            ) {}
        }
        assertTrue(AboutDest !in opened)
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTagCount(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
}
