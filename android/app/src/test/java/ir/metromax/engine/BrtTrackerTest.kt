package ir.metromax.engine

import ir.metromax.data.journal.ExportDoc
import ir.metromax.model.GpsFix
import ir.metromax.model.TransitMode
import ir.metromax.model.distanceM
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The GPS jam filter, and the BRT ride on a real line of the shipped data with a bus driven along it. */
class BrtTrackerTest {
    private val repo = File(System.getProperty("metromax.repo") ?: "../..")

    private fun fix(t: Long, lat: Double, lon: Double, accuracy: Float = 8f, speed: Float? = null) =
        GpsFix(t, lat, lon, accuracy, speed)

    // ---- jammer

    @Test
    fun a_jump_faster_than_200_kmh_is_refused_until_three_plausible_fixes() {
        val jam = GpsJamFilter()
        assertTrue(jam.accept(fix(0, 35.70, 51.40)) != null)
        assertTrue(jam.accept(fix(3_000, 35.7001, 51.40)) != null)
        // 5 km in 3 s.
        assertNull(jam.accept(fix(6_000, 35.745, 51.40)))
        assertTrue(jam.jammed)
        // Back at the true place: also a jump from the fake one, then three plausible in a row.
        assertNull(jam.accept(fix(9_000, 35.7002, 51.40)))
        assertNull(jam.accept(fix(12_000, 35.7003, 51.40)))
        assertNull(jam.accept(fix(15_000, 35.7004, 51.40)))
        assertTrue(jam.accept(fix(18_000, 35.7005, 51.40)) != null)
        assertTrue(!jam.jammed)
    }

    @Test
    fun a_reported_speed_over_200_kmh_is_a_jammer_and_a_rough_fix_is_not() {
        assertNull(GpsJamFilter().accept(fix(0, 35.70, 51.40, speed = 80f)))
        val jam = GpsJamFilter()
        jam.accept(fix(0, 35.70, 51.40, accuracy = 150f))
        // 300 m in 3 s, but the two fixes may be 150 m off each: no jump.
        assertTrue(jam.accept(fix(3_000, 35.7027, 51.40, accuracy = 150f)) != null)
        // The same fix asked again keeps its answer.
        assertTrue(jam.accept(fix(3_000, 35.7027, 51.40, accuracy = 150f)) != null)
    }

    @Test
    fun a_long_dropout_is_not_a_jump() {
        val jam = GpsJamFilter()
        jam.accept(fix(0, 35.70, 51.40))
        assertTrue(jam.accept(fix(600_000, 35.75, 51.40)) != null)
    }

    /** How much of the really recorded GPS the filter would refuse: next to nothing, or it is too strict. */
    @Test
    fun recorded_rides_are_not_mistaken_for_jamming() {
        val dirs = listOf("data/processed", "data/review").map { File(repo, it) }
        val files =
            dirs.flatMap { it.listFiles { f -> f.name.endsWith(".json") }?.toList().orEmpty() }
        assumeTrue(files.isNotEmpty())
        val json = Json { ignoreUnknownKeys = true }
        var total = 0
        var refused = 0
        for (file in files) {
            // Only phone exports; other JSON files may lie beside them.
            val doc = runCatching {
                json.decodeFromString(
                    ExportDoc.serializer(),
                    file.readText()
                )
            }.getOrNull() ?: continue
            for (session in doc.sessions) {
                val jam = GpsJamFilter()
                for (scan in session.scans) {
                    val g = scan.gps ?: continue
                    total++
                    if (jam.accept(
                            GpsFix(
                                scan.t - (g.ageMs ?: 0L),
                                g.lat,
                                g.lon,
                                g.acc,
                                g.speed
                            )
                        ) == null
                    ) refused++
                }
            }
        }
        println("GPS jam filter: refused $refused of $total recorded fixes")
        if (total > 0) assertTrue("refused $refused of $total", refused <= total / 50)
    }

    // ---- the ride

    private class Line(
        val tracker: BrtTracker,
        val stops: List<Int>,
        val at: Map<Int, Pair<Double, Double>>
    )

    /** A real BRT direction with positions and stops far enough apart to be told from each other. */
    private fun line(): Line {
        assumeTrue(File(repo, "android/app/src/main/assets/database/metro.db").exists())
        val ref = ReplayTest().loadReferenceForTmp()
        val brt = ref.brt
        assumeTrue(brt != null)
        val positions = brt!!.stations.filter { it.lat != null && it.lon != null }
            .associate { it.id to (it.lat!! to it.lon!!) }
        val stops = brt.routes.asSequence()
            .filter { brt.lineById[it.lineId]?.mode == TransitMode.BRT }
            .map { r -> r.stationIds.filter { it in positions } }
            .mapNotNull { ids ->
                ids.windowed(6).firstOrNull { w ->
                    w.zipWithNext().all { (a, b) ->
                        gap(
                            positions.getValue(a),
                            positions.getValue(b)
                        ) in 450.0..900.0
                    }
                }
            }
            .firstOrNull()
        assumeTrue(stops != null)
        return Line(BrtTracker(brt, positions), stops!!, positions)
    }

    private fun gap(a: Pair<Double, Double>, b: Pair<Double, Double>) =
        distanceM(a.first, a.second, b.first, b.second)

    /** Fixes every 3 s on the straight way from one stop to the next, [stepM] at a time, standing at the end. */
    private fun drive(
        from: Pair<Double, Double>,
        to: Pair<Double, Double>,
        start: Long,
        stepM: Double = 25.0
    ): List<GpsFix> {
        val n = (gap(from, to) / stepM).toInt().coerceAtLeast(1)
        return (0..n + 3).map { i ->
            val f = (i.toDouble() / n).coerceAtMost(1.0)
            fix(
                start + i * 3_000L,
                from.first + (to.first - from.first) * f,
                from.second + (to.second - from.second) * f,
                speed = if (i >= n) 0f else (stepM / 3).toFloat()
            )
        }
    }

    @Test
    fun each_stop_of_the_way_is_announced_once_in_order_before_it_is_reached() {
        val line = line()
        line.tracker.startTrip(
            Trip(
                line.stops.last(),
                alarmStopsBefore = 1,
                originId = line.stops.first()
            )
        )
        val warned = mutableListOf<Int>()
        val arrived = mutableListOf<Int>()
        val events = mutableListOf<EngineEvent>()
        var t = 1_000_000L
        for ((a, b) in line.stops.zipWithNext()) {
            for (f in drive(line.at.getValue(a), line.at.getValue(b), t)) {
                val update = line.tracker.onFix(f, f.timeMillis)
                update.nearStop?.let { warned += it }
                update.events.filterIsInstance<EngineEvent.Arrived>().forEach {
                    arrived += it.stationId
                    val left = gap(f.lat to f.lon, line.at.getValue(it.stationId))
                    assertTrue("announced ${left.toInt()} m ahead", left <= 300.5)
                }
                events += update.events
                t = f.timeMillis + 3_000
            }
        }
        assertEquals(line.stops.drop(1), warned)
        assertEquals(line.stops.drop(1), arrived)
        assertEquals(1, events.count { it is EngineEvent.PreAlarm })
        assertEquals(1, events.count { it is EngineEvent.DestinationReached })
    }

    @Test
    fun standing_at_a_stop_announces_nothing_and_a_dropout_holds_it() {
        val line = line()
        line.tracker.startTrip(Trip(line.stops.last(), originId = line.stops.first()))
        val here = line.at.getValue(line.stops.first())
        for (i in 0 until 20) {
            assertTrue(
                line.tracker.onFix(
                    fix(
                        1_000_000L + i * 3_000,
                        here.first,
                        here.second,
                        speed = 0f
                    ), 1_000_000L + i * 3_000
                ).events.isEmpty()
            )
        }
        assertTrue(line.tracker.onFix(null, 1_100_000L).events.isEmpty())
        // A stale fix of the next stop says nothing either.
        val next = line.at.getValue(line.stops[1])
        assertTrue(
            line.tracker.onFix(
                fix(1_000_000L, next.first, next.second),
                1_200_000L
            ).events.isEmpty()
        )
        assertEquals(line.stops.first(), line.tracker.currentEstimate().stationId)
    }

    @Test
    fun the_next_stop_is_80_percent_at_400_m_and_certain_at_300() {
        val line = line()
        assertEquals(0.0, line.tracker.probability(401.0), 1e-9)
        assertEquals(0.8, line.tracker.probability(400.0), 1e-9)
        assertEquals(0.9, line.tracker.probability(350.0), 1e-9)
        assertTrue(line.tracker.probability(301.0) < 1.0)
        assertEquals(1.0, line.tracker.probability(300.0), 1e-9)
        assertEquals(1.0, line.tracker.probability(20.0), 1e-9)
    }

    @Test
    fun without_an_origin_the_first_observed_stop_is_announced_once() {
        val line = line()
        line.tracker.startTrip(Trip(line.stops.last()))
        val here = line.at.getValue(line.stops.first())
        val update =
            line.tracker.onFix(fix(1_000_000L, here.first, here.second, speed = 0f), 1_000_000L)
        assertEquals(line.stops.first(), (update.events.single() as EngineEvent.Arrived).stationId)
        assertTrue(
            line.tracker.onFix(
                fix(1_003_000L, here.first, here.second, speed = 0f),
                1_003_000L
            ).events.isEmpty()
        )
        assertEquals(line.stops.first(), update.estimate.stationId)
    }
}
