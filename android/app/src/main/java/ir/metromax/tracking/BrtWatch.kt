package ir.metromax.tracking

import ir.metromax.data.journal.EventType
import ir.metromax.data.journal.JournalRepository
import ir.metromax.engine.GpsPositioning
import ir.metromax.model.GpsFix
import ir.metromax.model.MetroNetwork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Everything the tracking knows about the BRT: where its stops are (from the data and learned on
 * rides), the GPS dot near a stop, and when the satellite receiver is worth switching on. No cell
 * heard on the street is ever kept (owner, Dec 2026: it would spoil the metro's cell knowledge).
 */
class BrtWatch(
    private val journal: JournalRepository,
    private val scope: CoroutineScope,
    private val rideLog: RideLog,
) {
    /** Stop positions; null when the data has no BRT line. */
    var gps: GpsPositioning? = null
        private set

    /** BRT hop durations measured on this ride (s), and the last BRT arrival (station, time). */
    val hopsS = ArrayDeque<Int>()
    private var lastArrival: Pair<Int, Long>? = null

    /** When a known metro cell was last heard (the receiver sleeps meanwhile). */
    var metroHeardAt = 0L

    /** Builds the stop positions: the data's, plus those learned here; and loads the learned cells. */
    suspend fun start(brt: MetroNetwork) {
        val learnedPositions = runCatching { journal.learnedStations() }.getOrDefault(emptyMap())
        val positions = brt.stations.mapNotNull { s ->
            // The data's position wins; a learned one fills stations the data does not place.
            (if (s.lat != null && s.lon != null) s.lat to s.lon else learnedPositions[s.id])?.let { s.id to it }
        }.toMap()
        // Cells learned at BRT stops by older versions are dropped (never used, never to be).
        runCatching { journal.forgetLearnedCells() }
        gps = GpsPositioning(positions)
        rideLog.log(
            EventType.BRT_READY,
            detail = "stations=${brt.stations.size} located=${positions.size}"
        )
    }

    fun reset() {
        gps = null
        metroHeardAt = 0L
        hopsS.clear()
        lastArrival = null
    }

    /** The BRT stop the fix is within [BRT_SNAP_M] m of, and the distance: the pulsing dot of the map. */
    fun nearStop(fix: GpsFix?, now: Long): Pair<Int, Int>? {
        val positioning = gps ?: return null
        if (fix == null || now - fix.timeMillis > FIX_MAX_AGE_MS || fix.accuracyM > SNAP_MAX_ACCURACY_M) return null
        val (id, d) = positioning.nearest(fix) ?: return null
        return if (d <= BRT_SNAP_M) id to d.toInt() else null
    }

    /** Times one BRT hop (previous station -> [stationId]) for this ride's ETA. */
    fun measureHop(stationId: Int) {
        val now = System.currentTimeMillis()
        val last = lastArrival
        lastArrival = stationId to now
        if (last == null || last.first == stationId) return
        val s = ((now - last.second) / 1000).toInt()
        // A plausible hop only: not a wait at the first stop, nor a stop the GPS missed.
        if (s !in HOP_MIN_S..HOP_MAX_S) return
        hopsS.addLast(s)
        while (hopsS.size > HOPS_KEPT) hopsS.removeFirst()
    }

    /**
     * The satellite receiver, while tracking and out of the metro's reach (no known cell for 20 s): twenty
     * seconds in every forty, so the map's pulsing dot can find a BRT stop; while collecting data on a bus line it follows the line.
     */
    fun gpsWanted(
        now: Long,
        tracking: Boolean,
        surveying: Boolean,
        surveyOnBrtLine: Boolean
    ): Boolean {
        if (gps == null) return false
        if (surveying && surveyOnBrtLine) return true
        if (!tracking) return false
        val silent = now - metroHeardAt
        // Out of reach of the metro the receiver only looks around now and then (the dot on a BRT stop):
        // twenty seconds in every forty from the start (long enough for a first fix; the dot appears within ~40 s). It used to stay on for the first three minutes; the
        // ground-level stations, where it must be on, are [SurfaceWatch]'s business and not limited here.
        return silent >= GPS_AFTER_METRO_SILENT_MS && (now / 1000) % GPS_BURST_PERIOD_S < GPS_BURST_ON_S
    }

    /** The user marked a BRT station: its position from a precise fix (stations the data lacks get placed). */
    fun learnStationPosition(stationId: Int, brt: MetroNetwork?, latest: GpsFix?) {
        brt ?: return
        if (stationId !in brt.stationById) return
        val fix =
            latest?.takeIf { it.accuracyM <= MARK_FIX_ACCURACY_M && System.currentTimeMillis() - it.timeMillis in 0..FIX_MAX_AGE_MS }
                ?: return
        scope.launch {
            try {
                journal.learnStation(stationId, fix)
            } catch (error: android.database.SQLException) {
                android.util.Log.w(TAG, "Could not save surveyed stop position", error)
            }
        }
        rideLog.log(
            EventType.BRT_STATION_FIX,
            stationId,
            value = fix.accuracyM.toDouble(),
            detail = "lat=${fix.lat} lon=${fix.lon}"
        )
    }

    private companion object {
        const val TAG = "BrtWatch"
        const val FIX_MAX_AGE_MS = 10_000L

        /** A rougher fix cannot tell which of two stops 500 m apart it is at. */
        const val SNAP_MAX_ACCURACY_M = 100f

        /** The GPS stays off while metro cells are heard; on after this long without them. */
        const val GPS_AFTER_METRO_SILENT_MS = 20_000L
        const val GPS_BURST_PERIOD_S = 40L
        const val GPS_BURST_ON_S = 20L

        /** A measured BRT hop counts within these bounds (s); the last few are kept. */
        const val HOP_MIN_S = 30
        const val HOP_MAX_S = 600
        const val HOPS_KEPT = 8

        /** A marked BRT station's position is learned only from a fix this precise. */
        const val MARK_FIX_ACCURACY_M = 20f
    }
}
