package app.focustasks.e2e

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import app.focustasks.core.nav.TopLevel
import app.focustasks.testing.seedTestData
import org.junit.Test

class NavigationE2eTest : E2eTest() {
    override suspend fun prepare() {
        container.seedTestData()
    }

    @Test
    fun everyTabOpens() {
        TopLevel.entries.forEach { tab ->
            compose.onNodeWithTag(tab.testTag).performClick()
            compose.onNodeWithTag(tab.testTag).assertIsSelected()
        }
    }
}
