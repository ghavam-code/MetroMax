package ir.metromax

import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.data.settings.SettingsRepository
import ir.metromax.model.City
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Intentionally synthetic state. Only run in an explicitly disposable emulator. */
class CityPinsTest {
    @Test fun orderedPinsSurviveCityChanges() = runBlocking {
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
        assumeTrue(InstrumentationRegistry.getArguments().getString("disposable") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repo = SettingsRepository(context)
        repo.setCity(City.Default)
        repo.update { it.copy(pinnedOrigins = listOf(2, 1), pinnedDestinations = listOf(3, 2)) }
        repo.setCity(City.MASHHAD)
        repo.update { it.copy(pinnedOrigins = listOf(1, 2), pinnedDestinations = listOf(2)) }
        repeat(2) {
            repo.setCity(City.Default)
            val home = SettingsRepository(context).current()
            assertEquals(listOf(2, 1), home.pinnedOrigins)
            assertEquals(listOf(3, 2), home.pinnedDestinations)
            repo.setCity(City.MASHHAD)
            assertEquals(listOf(1, 2), repo.current().pinnedOrigins)
            assertEquals(listOf(2), repo.current().pinnedDestinations)
        }
        repo.setCity(City.Default)
    }
}
