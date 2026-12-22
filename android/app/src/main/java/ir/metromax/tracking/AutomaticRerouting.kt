package ir.metromax.tracking

import ir.metromax.data.reference.ReferenceData
import ir.metromax.engine.Trip
import ir.metromax.engine.detection.DetectionDecision
import ir.metromax.model.TransitMode
import ir.metromax.planner.GuidedWay
import ir.metromax.planner.Place
import ir.metromax.planner.TripPlanner
import ir.metromax.planner.tripLegs
import ir.metromax.schedule.TehranClock
import ir.metromax.session.TripSession
import ir.metromax.tracking.contract.MixedRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ir.metromax.data.settings.shown

/** Replaces only an incompatible itinerary. Normal planned transfers remain owned by the leg cursor. */
internal class AutomaticRerouting {
    private var lastAttempt = 0L
    private var lastStation: Int? = null

    fun reset() {
        lastAttempt = 0L
        lastStation = null
    }

    /** Retain the original destination (including a final walk) and never resurrect a cancelled trip. */
    suspend fun correct(
        trip: Trip, decision: DetectionDecision, bus: Boolean, route: MixedRoute?,
        ref: ReferenceData, session: TripSession, controller: TrackingController, now: Long,
    ): Boolean {
        val station = decision.station ?: return false
        if (!eligible(decision, bus, route)) return false
        if (station == lastStation && now - lastAttempt < RETRY_MS) return false
        lastStation = station
        lastAttempt = now
        val guided = session.guidedWay.value
        val replacement = withContext(Dispatchers.Default) {
            correctedRoute(trip, station, ref, guided, now)
        } ?: return false
        if (controller.trip.value !== trip || session.guidedWay.value !== guided ||
            !controller.state.value.trackingOn || controller.state.value.alarmRinging) return false
        session.guidedWay.value = replacement.second
        controller.setTrip(replacement.first)
        return true
    }

    /** Shared with offline replay so the transfer guard is exercised before any new plan is built. */
    internal fun eligible(decision: DetectionDecision, bus: Boolean, route: MixedRoute?): Boolean {
        val station = decision.station ?: return false
        if (!decision.confirmed || (decision.mode == TransitMode.BRT) == bus) return false
        if (route?.atTransfer(station) == true) return false
        val nextLeg = route?.let { it.legs.getOrNull(it.active + 1) }
        if (nextLeg != null && station in nextLeg.stationIds &&
            (nextLeg.mode == TransitMode.METRO || station != nextLeg.toId)) return false
        return true
    }

    /** Rebuild from a confirmed platform and preserve the original alarm offset and final place. */
    internal fun correctedRoute(
        trip: Trip, station: Int, ref: ReferenceData, guided: GuidedWay?, now: Long,
    ): Pair<Trip, GuidedWay>? {
        val from = ref.network.stationById[station] ?: return null
        val end = ref.network.stationById[trip.destinationId] ?: return null
        val origin = Place(from.shown(), from.lat ?: 0.0, from.lon ?: 0.0, station)
        val target = guided?.takeIf { it.way.rides.isNotEmpty() }?.to
            ?: Place(end.shown(), end.lat ?: 0.0, end.lon ?: 0.0, end.id)
        val planner = TripPlanner(
            ref.network, ref.lineTimes, language = ir.metromax.data.settings.AppLocale.current,
            unknownStation = ir.metromax.data.settings.AppLocale.unknownStation,
        )
        val way = planner.plan(origin, target, TehranClock.secondOfDay(now), boardHere = true)
            ?: return null
        val rides = way.rides
        if (rides.firstOrNull()?.stations?.firstOrNull() != station) return null
        val legs = way.tripLegs { ref.network.lineById[it]?.mode }
        val next = Trip(rides.last().stations.last(), trip.alarmStopsBefore, station, legs)
        return next to GuidedWay(now, origin, target, way)
    }

    private companion object {
        const val RETRY_MS = 30_000L
    }
}
