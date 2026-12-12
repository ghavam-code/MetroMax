package ir.metromax.engine

import ir.metromax.model.TransitMode

/**
 * Follows a mixed way leg by leg (owner, Dec 2026: from a BRT stop by bus, then on by metro, or the other way round).
 * Each leg is a trip of its own for the tracker of its mode; the end of a leg that is not the last is a change (a notice,
 * never the destination's alarm), and the next leg starts there. Pure: the service asks, this answers.
 */
class WayLegs(val trip: Trip) {
    init {
        require(trip.legs.size >= 2) { "a mixed way has two legs or more" }
    }

    var index = 0
        private set

    private var candidate: Int? = null
    private var firstFix = 0L
    private var lastFix = 0L

    /** Advances to the planned bus only after distinct, fresh fixes agree while the metro is silent. */
    fun busReached(stop: Int?, fixTime: Long?, now: Long, metroHeardAt: Long): Boolean {
        val bus = next
        if (current.mode != TransitMode.METRO || bus?.mode != TransitMode.BRT || stop == null ||
            stop == bus.toId || stop !in bus.stationIds || fixTime == null ||
            now - fixTime !in 0..MAX_GAP_MS || now - metroHeardAt < METRO_QUIET_MS
        ) {
            candidate = null
            return false
        }
        if (candidate != stop || fixTime - lastFix !in 0..MAX_GAP_MS) {
            candidate = stop
            firstFix = fixTime
        }
        lastFix = fixTime
        if (fixTime - firstFix < CONFIRM_MS) return false
        candidate = null
        index++
        return true
    }

    private companion object {
        const val CONFIRM_MS = 9_000L
        const val MAX_GAP_MS = 10_000L
        const val METRO_QUIET_MS = 20_000L
    }

    val current: TripLeg get() = trip.legs[index]
    val next: TripLeg? get() = trip.legs.getOrNull(index + 1)
    val isLast: Boolean get() = index == trip.legs.lastIndex

    /**
     * The current leg as a trip for its tracker: from its first station (or [from], where the person turned out to be)
     * to its last; only the last leg keeps the person's own warning, the others warn nothing before their end.
     */
    fun legTrip(from: Int? = null): Trip =
        Trip(
            current.toId, if (isLast) trip.alarmStopsBefore else 0,
            from ?: if (index == 0) trip.originId else current.fromId
        )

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
