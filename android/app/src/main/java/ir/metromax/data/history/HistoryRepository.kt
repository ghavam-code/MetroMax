package ir.metromax.data.history

import android.content.Context
import ir.metromax.data.journal.RecordedArrival
import ir.metromax.history.Ride
import ir.metromax.history.RideRecord
import ir.metromax.history.StationCollection
import ir.metromax.history.Visit
import ir.metromax.model.MetroNetwork
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the recorder writes while a ride goes on. */
interface RideSink {
    suspend fun ride(ride: RideEntity)
    suspend fun visit(visit: VisitEntity)
    suspend fun plan(rideId: String, originId: Int?, destinationId: Int)
    suspend fun reached(rideId: String)
}

/** The person's rides and line badges on this phone. */
class HistoryRepository(
    context: Context,
    private val dao: () -> HistoryDao,
    /** Rides the journal still holds from before this history existed (the admin edition recorded them). */
    private val earlier: suspend () -> Pair<List<RecordedArrival>, Set<String>>,
) : RideSink {
    private val prefs = context.getSharedPreferences("history", Context.MODE_PRIVATE)
    private val importing = Mutex()

    /** Takes over the journal's earlier rides, once. Safe to call at any time. */
    suspend fun ready() = importing.withLock {
        if (prefs.getBoolean(KEY_IMPORTED, false)) return@withLock
        val (arrivals, reached) = earlier()
        val rides = ArrayList<RideEntity>()
        val visits = ArrayList<VisitEntity>()
        for ((session, list) in arrivals.groupBy { it.sessionId }) {
            rides += RideEntity(session, list.first().t, reached = session in reached)
            var last: Int? = null
            for (a in list) {
                if (a.stationId != last) visits += VisitEntity(
                    rideId = session,
                    t = a.t,
                    stationId = a.stationId,
                    lineId = a.lineId
                )
                last = a.stationId
            }
        }
        dao().takeOver(rides, visits)
        prefs.edit().putBoolean(KEY_IMPORTED, true).apply()
    }

    override suspend fun ride(ride: RideEntity) {
        dao().insertRide(ride)
    }

    override suspend fun visit(visit: VisitEntity) = dao().insertVisit(visit)
    override suspend fun plan(rideId: String, originId: Int?, destinationId: Int) =
        dao().plan(rideId, originId, destinationId)

    override suspend fun reached(rideId: String) = dao().reached(rideId)

    suspend fun rides(): List<Ride> {
        ready()
        val visits = dao().visits().groupBy { it.rideId }
        return dao().rides().mapNotNull { r ->
            val reached = visits[r.id] ?: return@mapNotNull null
            Ride(
                reached.map { Visit(it.stationId, it.t, it.lineId) },
                r.originId,
                r.destinationId,
                r.reached,
                r.byBus
            )
        }
    }

    /** One ride as it goes to the server; null when it has no station. */
    suspend fun record(id: String): RideRecord? {
        val ride = dao().ride(id) ?: return null
        return recordOf(ride, dao().visitsOf(id))
    }

    /** Every ride with a station, oldest first. */
    suspend fun records(): List<RideRecord> {
        ready()
        val visits = dao().visits().groupBy { it.rideId }
        return dao().rides().mapNotNull { recordOf(it, visits[it.id].orEmpty()) }
    }

    private fun recordOf(r: RideEntity, visits: List<VisitEntity>): RideRecord? =
        visits.takeIf { it.isNotEmpty() }?.let {
            RideRecord(
                r.id,
                r.startedAt,
                r.originId,
                r.destinationId,
                r.reached,
                r.byBus,
                it.map { v -> Visit(v.stationId, v.t, v.lineId) })
        }

    suspend fun visitedStations(): Set<Int> {
        ready()
        return dao().visitedStations().toSet()
    }

    /** Rides, stations reached, different stations. */
    suspend fun totals(): Triple<Int, Int, Int> {
        ready()
        return Triple(dao().tripCount(), dao().visitCount(), dao().visitedStations().size)
    }

    suspend fun badges(): Map<String, Long> = dao().badges().associate { it.lineId to it.earnedAt }

    /** Gives the badge of every line of [network] that is now complete; returns all badges held. */
    suspend fun awardLines(
        network: MetroNetwork,
        now: Long = System.currentTimeMillis()
    ): Map<String, Long> {
        val visited = visitedStations()
        StationCollection.of(network, visited).filter { it.complete }
            .forEach { dao().insertBadge(LineBadgeEntity(it.line.id, now)) }
        return badges()
    }

    /** Forgets every ride and badge (the person asked). The journal is not imported again. */
    suspend fun deleteAll() {
        ready()
        dao().deleteAll()
    }

    private companion object {
        const val KEY_IMPORTED = "journal_imported_v2"
    }
}
