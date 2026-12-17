package ir.metromax.tracking

import ir.metromax.tracking.contract.MixedRoute
import ir.metromax.engine.EngineEvent
import ir.metromax.engine.Trip
import ir.metromax.engine.TripLeg
import ir.metromax.engine.WayLegs

/** Chooses the next tracker and origin for a mixed trip, independently of Android and notifications. */
internal class RideLegTransitions {
    private var way: WayLegs? = null
    val route: MixedRoute? get() = way?.let { MixedRoute(it.trip.legs, it.index) }
    val onMiddleLeg: Boolean get() = way?.isLast == false

    /** Describes the leg to follow and the original trip information needed for transfer notices. */
    data class LegStart(
        val trip: Trip,
        val leg: TripLeg,
        val number: Int,
        val total: Int,
        val finalDestination: Int,
        val transferFromId: Int? = null,
    )

    /** Keeps ordinary destination handling separate from a leg transfer or an unrelated arrival. */
    data class Arrival(val handled: Boolean, val next: LegStart? = null)

    /** Replaces any prior route and returns the first leg when the new trip is mixed. */
    fun reset(trip: Trip? = null): LegStart? {
        way = trip?.takeIf { it.legs.size >= 2 }?.let(::WayLegs)
        return way?.start()
    }

    /** Advances only at the end of the current leg. The final arrival belongs to the destination alarm. */
    fun arrived(station: Int, ordinaryDestination: Int?): Arrival {
        val mixed = way ?: return Arrival(ordinaryDestination != station)
        if (mixed.current.toId != station) return Arrival(true)
        if (!mixed.ended(station)) return Arrival(mixed.trip.destinationId != station)
        return Arrival(true, mixed.start(transferFromId = station))
    }

    /** Hands over from bus tracking at the latest confirmed stop of the following metro leg. */
    fun metroReached(events: List<EngineEvent>): LegStart? {
        val mixed = way ?: return null
        val arrival =
            events.filterIsInstance<EngineEvent.Arrived>().lastOrNull { it.stops } ?: return null
        return if (mixed.metroReached(arrival.stationId)) mixed.start(arrival.stationId) else null
    }

    /** Hands over from metro when the existing GPS and radio timing rules confirm the planned bus stop. */
    fun busReached(stop: Int?, fixTime: Long?, now: Long, metroHeardAt: Long): LegStart? {
        val mixed = way ?: return null
        return if (mixed.busReached(stop, fixTime, now, metroHeardAt)) mixed.start(stop) else null
    }

    fun onNextLeg(station: Int): Boolean = way?.next?.stationIds?.contains(station) == true

    /** The detector has already checked sustained movement, so no second GPS dwell is needed. */
    fun confirmedBus(station: Int?): LegStart? {
        val mixed = way ?: return null
        val next = mixed.next ?: return null
        if (next.mode != ir.metromax.model.TransitMode.BRT || station == null ||
            station == next.toId || !onNextLeg(station)) return null
        return if (mixed.ended(mixed.current.toId)) mixed.start(station) else null
    }

    /** The engine may have reached this platform before the independent dwell gate opened. */
    fun confirmedMetro(station: Int): LegStart? {
        val mixed = way ?: return null
        return if (mixed.metroReached(station)) mixed.start(station) else null
    }

    /** Takes a snapshot so applying the leg does not depend on later mutations of the cursor. */
    private fun WayLegs.start(from: Int? = null, transferFromId: Int? = null): LegStart {
        // Only the tracker and announcement skip passed stops. The display keeps the full route.
        val remaining = if (from == null) current else current.copy(
            stationIds = current.stationIds.dropWhile { it != from }
        )
        return LegStart(legTrip(from), remaining, index + 1, trip.legs.size, trip.destinationId, transferFromId)
    }
}
