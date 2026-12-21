package ir.metromax.ui

import ir.metromax.profile.Feature
import org.junit.Assert.assertEquals
import org.junit.Test

/** Building the drawer resolves every entry's policy, even for screens never opened. */
class SectionAccessTest {
    @Test fun drawerResolvesAllPoliciesIncludingWatchGuide() {
        val policies = AppSections.filter { it.inMenu }.associate { it.key to it.feature }
        assertEquals(Feature.SETTINGS, policies["watch_guide"])
    }
}
