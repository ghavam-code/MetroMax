package ir.metromax.tracking

import android.util.Log
import ir.metromax.data.history.RideEntity
import ir.metromax.data.history.RideSink
import ir.metromax.data.history.VisitEntity
import ir.metromax.engine.EngineEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

/** The planned trip an arrival belongs to. */
data class PlannedWay(val originId: Int?, val destinationId: Int)

/**
 * Keeps the person's rides as they happen, in both editions (unlike [RideLog], which records data for the PC).
 * Only what the app detected counts: a station the person marked by hand is no visit, so stamps and points come
 * from going there. Each visit is written at once, so a killed process loses nothing.
 */
class RideRecorder(
    private val sink: RideSink,
    private val scope: CoroutineScope,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    /** A ride is over (tracking off, a long silence, a new trip): it can go to the server. */
    private val captureClose: (() -> (String) -> Unit)? = null,
    private val closed: (String) -> Unit = {},
) {
    private var finish = closed
    private var rideId: String? = null
    private var lastStationId: Int? = null
    private var lastAt = 0L
    private var way: PlannedWay? = null
    private var reached = false
    private var writing: Job? = null

    fun onArrived(
        event: EngineEvent.Arrived,
        lineId: String?,
        planned: PlannedWay?,
        byBus: Boolean,
        now: Long
    ) {
        if (!event.stops || event.byUser) return
        // A long silence, or a new destination after the last one was reached: another ride.
        val newTrip = reached && planned != null && planned.destinationId != way?.destinationId
        if (rideId != null && (now - lastAt > GAP_MS || newTrip)) end()
        val id = rideId ?: newId().also { new ->
            finish = captureClose?.invoke() ?: closed
            rideId = new
            way = planned
            write {
                sink.ride(
                    RideEntity(
                        new,
                        now,
                        planned?.originId,
                        planned?.destinationId,
                        byBus = byBus
                    )
                )
            }
        }
        if (planned != null && planned != way) {
            way = planned
            write { sink.plan(id, planned.originId, planned.destinationId) }
        }
        lastAt = now
        if (event.stationId == lastStationId) return
        lastStationId = event.stationId
        write {
            sink.visit(
                VisitEntity(
                    rideId = id,
                    t = now,
                    stationId = event.stationId,
                    lineId = lineId
                )
            )
        }
    }

    fun onDestination() {
        val id = rideId ?: return
        reached = true
        write { sink.reached(id) }
    }

    /** Tracking was switched off: the next station starts a new ride. */
    fun end() {
        val close = finish
        rideId?.let { id -> write { close(id) } }
        rideId = null
        lastStationId = null
        way = null
        reached = false
    }

    /** One write after another, off the caller's thread; a failed one never ends the tracking. */
    private fun write(block: suspend () -> Unit) {
        val before = writing
        writing = scope.launch {
            before?.join()
            runCatching { block() }.onFailure { Log.e("RideRecorder", "history write failed", it) }
        }
    }

    private companion object {
        const val GAP_MS = 30 * 60 * 1000L
    }
}
