package ir.metromax.tracking

import android.util.Log
import ir.metromax.data.journal.EventType
import ir.metromax.data.reference.ReferenceData
import ir.metromax.engine.Estimate
import ir.metromax.model.TransitMode
import ir.metromax.schedule.BrtRide
import ir.metromax.schedule.ScheduleAdvisor
import ir.metromax.schedule.ScheduleInfo
import ir.metromax.schedule.TehranClock
import ir.metromax.schedule.TrainMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The timetable's view of the ride: which scheduled train we seem to be on (fed by arrivals) and the
 * ETAs and departures for the moment. Both exist only when the data has a timetable (or BRT times).
 */
class ScheduleWatch(
    private val controller: TrackingController,
    private val rideLog: RideLog,
    /** BRT hop durations measured on this ride (s). */
    private val brtHops: () -> List<Int>,
) {
    private var matcher: TrainMatcher? = null
    private var advisor: ScheduleAdvisor? = null

    fun start(ref: ReferenceData) {
        if (!ref.timetable.isEmpty) matcher = TrainMatcher(ref.network, ref.timetable)
        // ETAs: the metro's timetable, the BRT's average hop times and headways.
        if (!ref.timetable.isEmpty || ref.lineTimes.isNotEmpty()) {
            advisor = ScheduleAdvisor(ref.network, ref.timetable, lineTimes = ref.lineTimes)
        }
    }

    fun reset() {
        matcher = null
        advisor = null
    }

    /** The timetable view for [estimate], computed off the main thread (null without a timetable). */
    suspend fun info(estimate: Estimate): ScheduleInfo? {
        val adv = advisor ?: return null
        val now = System.currentTimeMillis()
        val nowS = TehranClock.secondOfDay(now)
        // The matched train only while we can still be on it: not once the platform tells another
        // line (walking to a transfer, Mahdiyeh Nov 2026) or at a station it does not serve.
        val onBrt = controller.state.value.transit == TransitMode.BRT
        val match = matcher?.currentMatch(nowS)?.takeIf { m ->
            !onBrt && (estimate.lineId == null || estimate.lineId == m.train.lineId) &&
                    (estimate.stationId == null || m.train.pattern.serves(estimate.stationId))
        }
        // On the BRT: on board once the bus left a station on this ride, else waiting at the stop.
        val ride = if (!onBrt) null else BrtRide(
            onBoard = estimate.previousStationId != null,
            measuredHopsS = brtHops(),
            sinceDepartS = estimate.departedAtMillis.takeIf { it > 0 }
                ?.let { ((now - it) / 1000).toInt() } ?: 0,
        )
        return withContext(Dispatchers.Default) {
            runCatching {
                adv.info(
                    estimate.trip?.plan,
                    estimate.stationId,
                    match,
                    nowS,
                    TehranClock.dayType(now),
                    ride
                )
            }
                .onFailure { Log.e("ScheduleWatch", "schedule failed", it) }.getOrNull()
        }
    }

    /** Recomputes the view for [estimate] and publishes it. */
    suspend fun publish(estimate: Estimate?) {
        val e = estimate ?: return
        val info = info(e) ?: return
        controller.publish { it.copy(schedule = info) }
    }

    /** Feeds an arrival to the train matcher and logs which scheduled train we seem to be on. */
    fun onArrival(stationId: Int, estimate: Estimate?) {
        val m = matcher ?: return
        val now = System.currentTimeMillis()
        val match = m.onArrival(
            stationId,
            estimate?.travelRouteId,
            TehranClock.secondOfDay(now),
            TehranClock.dayType(now)
        )
            ?: return
        rideLog.log(
            EventType.TRAIN, stationId, match.train.lineId, match.delayS.toDouble(),
            "trip=${match.train.tripNo} pattern=${match.train.pattern.id} route=${match.train.routeId} " +
                    "n=${match.observations} headway=${match.headwayS} reliable=${match.reliable}"
        )
    }
}
