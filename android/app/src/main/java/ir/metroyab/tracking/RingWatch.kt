package ir.metroyab.tracking

import ir.metroyab.engine.EngineEvent
import ir.metroyab.tracking.contract.MissedStops

/**
 * The alarm that is ringing (at the destination, or for a line change) and what happens while
 * nobody answers it: the user may be asleep, and the train goes on. Every stop it makes meanwhile
 * is counted, so that when the alarm is finally stopped the user can be told "you passed N
 * stations" and asked whether to plan the way again.
 *
 * Pure logic, no Android: the service tells it what happened and acts on what it answers.
 */
class RingWatch {
    /** The station the alarm rang for; null when no alarm has rung (or it was answered). */
    var station: Int? = null
        private set

    /** The alarm is the one at the destination (answering it ends the trip), not a line change. */
    var atDestination = false
        private set

    private val _passed = mutableListOf<Int>()

    /** Stops the train made since the alarm started (in order, without repeats). */
    val passed: List<Int> get() = _passed

    fun start(stationId: Int, atDestination: Boolean) {
        station = stationId
        this.atDestination = atDestination
        _passed.clear()
    }

    /**
     * An arrival while the alarm rings: counted when it is a stop beyond the alarm's station.
     * True means the event was dealt with here (the service says and does nothing else with it).
     */
    fun onArrived(event: EngineEvent.Arrived, ringing: Boolean): Boolean {
        if (!ringing || station == null) return false
        // Each station counts once: a train turning back at the end of the line does not add the same ones again.
        if (event.stops && event.stationId != station && event.stationId !in _passed) _passed += event.stationId
        return true
    }

    /** What the user's "stop the alarm" means now. */
    sealed interface Outcome {
        /** Nobody was passed: stop the alarm; at the destination the trip ends with it. */
        data class Plain(val endsTrip: Boolean) : Outcome

        /** The user slept on: publish [missed] (before the alarm is stopped) and wait for the answer. */
        data class Slept(val missed: MissedStops) : Outcome
    }

    fun onStopRequested(tracking: Boolean, tripDestinationId: Int?, hereId: Int?): Outcome {
        val rung = station
        if (rung != null && _passed.isNotEmpty() && tracking) {
            return Outcome.Slept(MissedStops(atDestination, rung, tripDestinationId ?: rung, _passed.toList(), hereId ?: _passed.last()))
        }
        return Outcome.Plain(endsTrip = atDestination && tracking)
    }

    /** Where to plan again from, or null when that makes no sense (we are at the destination itself). */
    fun rerouteFrom(missed: MissedStops): Int? = missed.hereId?.takeIf { it != missed.destinationId }

    fun reset() {
        station = null
        atDestination = false
        _passed.clear()
    }
}
