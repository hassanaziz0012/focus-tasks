package app.focustasks.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicensesTest {
    @Test
    fun everyShippedDependencyGroupIsListed() {
        // Set by the build from the release runtime classpath.
        val groups = System.getProperty("runtime.groups").orEmpty().split(",").filter { it.isNotEmpty() }
        assertTrue("no groups from the build", groups.size > 5)
        assertEquals(emptyList<String>(), groups.filterNot(::isCovered))
    }

    @Test
    fun aGroupCoversItsSubgroupsButNotLookalikes() {
        assertTrue(isCovered("androidx.compose.ui"))
        assertTrue(!isCovered("androidxtra.thing"))
    }
}
