package ir.metromax.ui

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.BuildConfig
import ir.metromax.BuildExpiry
import ir.metromax.MetroApp
import ir.metromax.online.BaseSettings
import ir.metromax.online.OnlineDatabase
import ir.metromax.security.DeviceIntegrity
import ir.metromax.update.Integrity
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks that a fresh Debug process can load its reference and start without release infrastructure. */
class OfflineDebugStartupTest {
    @Test
    fun opensWithLocalReferenceAndNoReleaseGates() {
        val app =
            InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MetroApp
        assertTrue(BuildConfig.DEBUG)
        assertTrue(app.packageName.endsWith(".debug"))
        assertTrue(BuildConfig.SIGNER_SHA256.isEmpty())
        // Debug now shares the online hosts (primary domain + Supabase) so failover can run; rides are still not uploaded.
        assertTrue(OnlineDatabase.configured)
        assertTrue(BuildConfig.ONLINE_PRIMARY_URL.contains("online.metromaxiran.ir"))
        assertFalse(DeviceIntegrity.policy.active)
        assertTrue(Integrity.genuine(app))
        assertFalse(BuildExpiry.expired(app))
        val upgradePolicy = BaseSettings(
            ints = mapOf(BaseSettings.MIN_VERSION to Int.MAX_VALUE.toLong()),
            texts = mapOf("min_version_Mandatory" to "999.999.999"),
        )
        assertTrue(upgradePolicy.updateRequired(BuildConfig.VERSION_NAME))
        assertFalse(upgradePolicy.requiresUpdate(includeVersionCode = true))

        ActivityScenario.launch(MainActivity::class.java).use {
            val reference = runBlocking {
                withTimeout(30_000) { app.container.session.reference.filterNotNull().first() }
            }
            assertTrue(reference.network.stations.isNotEmpty())
            assertTrue(reference.network.routes.isNotEmpty())
        }
    }
}
