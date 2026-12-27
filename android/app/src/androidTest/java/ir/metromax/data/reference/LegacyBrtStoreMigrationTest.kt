package ir.metromax.data.reference

import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.MetroApp
import ir.metromax.data.history.FavouriteTripEntity
import ir.metromax.data.history.HistoryDatabase
import ir.metromax.data.history.RideEntity
import ir.metromax.data.settings.SettingsRepository
import ir.metromax.model.City
import ir.metromax.planner.FavouriteTripStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Real DataStore and Room rewrite, only on an explicitly disposable emulator. */
class LegacyBrtStoreMigrationTest {
    @Test
    fun uniqueIdsRewriteAndUnknownIdsStayAcrossCityRestartAndASecondRun() = runBlocking {
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
        assumeTrue(InstrumentationRegistry.getArguments().getString("disposable") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MetroApp
        LegacyBrtAsset.install(app)
        val settings = app.container.settings
        settings.migrate()
        settings.setCity(City.TEHRAN)
        settings.update {
            it.copy(
                pinnedOrigins = listOf(5062, 142, 5001),
                pinnedDestinations = listOf(5062, 5099),
                recentOrigins = mapOf(City.TEHRAN.id to listOf(5062, 5001)),
            )
        }
        settings.setCity(City.MASHHAD)
        settings.update { it.copy(pinnedOrigins = listOf(1001), pinnedDestinations = listOf(1002)) }
        settings.applyLegacyBrtIds()
        settings.applyLegacyBrtIds()

        val mashhad = SettingsRepository(app).current()
        assertEquals(listOf(1001), mashhad.pinnedOrigins)
        assertEquals(listOf(1002), mashhad.pinnedDestinations)
        settings.setCity(City.TEHRAN)
        val tehran = SettingsRepository(app).current()
        assertEquals(listOf(105427, 142, 5001), tehran.pinnedOrigins)
        assertEquals(listOf(105427, 5099), tehran.pinnedDestinations)
        assertEquals(listOf(105427, 5001), tehran.recentOrigins[City.TEHRAN.id])

        val db = HistoryDatabase.open(app)
        try {
            db.userState().replaceFavourites(
                listOf(
                    FavouriteTripEntity(
                        id = 1,
                        city = City.TEHRAN.id,
                        name = "آزمون",
                        originName = "قدیم",
                        originLat = 35.7,
                        originLon = 51.4,
                        originStation = 5062,
                        destinationName = "نامشخص",
                        destinationLat = 35.71,
                        destinationLon = 51.41,
                        destinationStation = 5001,
                    )
                )
            )
            val store = FavouriteTripStore(app) { db }
            val saved = store.trips.first().single()
            assertEquals(105427, saved.origin?.stationId)
            assertEquals(5001, saved.destination.stationId)
            store.trips.first()
            assertEquals(105427, store.trips.first().single().origin?.stationId)

            db.dao().insertRide(
                RideEntity(id = "legacy-ride", startedAt = 1L, originId = 5062, destinationId = 5001)
            )
            val ride = db.dao().rides().first { it.id == "legacy-ride" }
            assertEquals(5062, ride.originId)
            assertEquals(5001, ride.destinationId)
            assertEquals(105427, LegacyBrtIds.currentId(ride.originId!!))
            assertEquals(5001, LegacyBrtIds.currentId(ride.destinationId!!))
            assertNull(LegacyBrtIds.mapped(5001))
        } finally {
            db.close()
        }

        settings.setCity(City.TEHRAN)
        val again = SettingsRepository(app).current()
        assertEquals(listOf(105427, 142, 5001), again.pinnedOrigins)
        settings.setCity(City.TEHRAN)
    }
}
