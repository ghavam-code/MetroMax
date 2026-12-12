package ir.metromax.ui

import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.MetroApp
import ir.metromax.data.journal.ExportScan
import ir.metromax.engine.EngineEvent
import ir.metromax.engine.TrackingEngine
import ir.metromax.engine.Trip
import ir.metromax.model.CellObservation
import ir.metromax.model.GpsFix
import ir.metromax.model.RadioSnapshot
import ir.metromax.model.Rat
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Optional device replay. Supply only the two scan arrays in the debug cache, never bundle survey files. */
class PlatformReplayTest {
    @Test fun noRepeatedAnnouncementsInEitherDirection() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MetroApp
        val outward = File(app.cacheDir, "platform-outward.json")
        val inbound = File(app.cacheDir, "platform-inbound.json")
        assumeTrue(outward.isFile && inbound.isFile)
        val ref = runBlocking { withTimeout(60_000) { app.container.session.reference.filterNotNull().first() } }
        val json = Json { ignoreUnknownKeys = true }

        fun arrivals(file: File, tripAt: Long? = null): List<Int> {
            val engine = TrackingEngine(ref.metro, ref.knowledge)
            val heard = mutableListOf<Int>()
            var pending = tripAt
            for (scan in json.decodeFromString<List<ExportScan>>(file.readText())) {
                if (pending?.let { scan.t >= it } == true) {
                    engine.startTrip(Trip(NAVVAB, alarmStopsBefore = 0, originId = BASIJ))
                    pending = null
                }
                val cells = scan.cells.mapNotNull { c ->
                    val rat = Rat.entries.firstOrNull { it.name == c.rat } ?: return@mapNotNull null
                    CellObservation(c.slot, c.mcc, c.mnc, rat, c.reg, c.area, c.cid, c.pci, c.arfcn, c.rsrp, c.rsrq)
                }
                val fix = scan.gps?.let { GpsFix(scan.t - (it.ageMs ?: 0L), it.lat, it.lon, it.acc, it.speed) }
                val result = engine.onScan(RadioSnapshot(scan.t, emptyList(), cells), surfaceFix = fix)
                for (event in result.events.filterIsInstance<EngineEvent.Arrived>()) {
                    if (event.stationId == HELAL || event.stationId == MAHDIYEH) heard.add(event.stationId)
                }
            }
            return heard
        }

        assertEquals(listOf(HELAL, MAHDIYEH), arrivals(outward))
        assertEquals(listOf(MAHDIYEH, HELAL), arrivals(inbound, METRO_START))
    }

    private companion object {
        const val BASIJ = 142
        const val NAVVAB = 35
        const val HELAL = 136
        const val MAHDIYEH = 94
        const val METRO_START = 1797049375225L
    }
}
