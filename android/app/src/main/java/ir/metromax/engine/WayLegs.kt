package ir.metromax.engine

import ir.metromax.model.TransitMode

/**
 * Follows a mixed way leg by leg (owner, Dec 2026: from a BRT stop by bus, then on by metro, or the other way round).
 * Each leg is a trip of its own for the tracker of its mode; the end of a leg that is not the last is a change (a notice,
 * never the destination's alarm), and the next leg starts there. Pure: the service asks, this answers.
 */
class WayLegs(val trip: Trip) {
    init { require(trip.legs.size >= 2) { "a mixed way has two legs or more" } }

    var index = 0
        private set

    val current: TripLeg get() = trip.legs[index]
    val next: TripLeg? get() = trip.legs.getOrNull(index + 1)
    val isLast: Boolean get() = index == trip.legs.lastIndex

    /**
     * The current leg as a trip for its tracker: from its first station (or [from], where the person turned out to be)
     * to its last; only the last leg keeps the person's own warning, the others warn nothing before their end.
     */
    fun legTrip(from: Int? = null): Trip =
        Trip(current.toId, if (isLast) trip.alarmStopsBefore else 0, from ?: current.fromId)

    /** The current leg ended at [stationId]: true when it was a middle one (the next leg begins); false at the last. */
    fun ended(stationId: Int): Boolean {
        if (isLast || stationId != current.toId) return false
        index++
        return true
    }

    /**
     * On a bus leg the metro's engine announced [stationId]: when the next leg is the metro and passes there, the bus
     * part is over (its last stop may have no position, or the GPS missed it). The leg then starts from [stationId].
     */
    fun metroReached(stationId: Int): Boolean {
        val n = next ?: return false
        if (current.mode != TransitMode.BRT || n.mode != TransitMode.METRO || stationId !in n.stationIds) return false
        index++
        return true
    }
}
