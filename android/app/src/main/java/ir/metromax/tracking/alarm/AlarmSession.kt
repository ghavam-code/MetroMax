package ir.metromax.tracking.alarm

import ir.metromax.tracking.contract.MissedStops

/**
 * The alarm that rings now and what happens while nobody answers it. Pure logic, no Android: the service
 * tells it what happened and acts on what it answers (docs/proposals/alarm-scenarios.md).
 */
class AlarmSession {
    /** The ringing alarm; null when none rings (or it was answered). */
    var spec: AlarmSpec? = null
        private set

    private val _passed = mutableListOf<Int>()

    /** Stops the train made since the alarm started (in order, each once). */
    val passed: List<Int> get() = _passed

    /** A wrong-way alarm was answered "no, I mean to go this way": no more for this trip (scenario A6). */
    var wrongWayMuted = false
        private set

    /** The destination alarm has rung on this trip: whatever comes after is not "off the route" (X6). */
    var destinationRung = false
        private set

    fun start(spec: AlarmSpec) {
        this.spec = spec
        if (spec.kind == AlarmKind.DESTINATION) destinationRung = true
        _passed.clear()
    }

    /** What an arrival means while an alarm may be ringing. */
    enum class Arrival {
        /** No alarm rings: the arrival is handled as usual. */
        NOT_RINGING,

        /** Counted (or the alarm's own station): nothing else is said. */
        COUNTED,

        /** The person is (back) on the right way: stop the alarm, then handle the arrival as usual. */
        BACK_ON_ROUTE,
    }

    fun onArrived(stationId: Int, stops: Boolean, ringing: Boolean): Arrival {
        val spec = spec ?: return Arrival.NOT_RINGING
        if (!ringing) return Arrival.NOT_RINGING
        // A station run through counts as being on the way too: the train is heading the right way (B6).
        if (stationId in spec.backOnRoute) return Arrival.BACK_ON_ROUTE
        // Each station once: a train turning back at the end of the line does not add the same ones again.
        if (spec.countStops && stops && stationId != spec.stationId && stationId !in _passed) _passed += stationId
        return Arrival.COUNTED
    }

    /** What the user's "stop" means now. */
    sealed interface Outcome {
        /** Stop it; [endsTrip] at the destination when nobody was passed. */
        data class Plain(val endsTrip: Boolean) : Outcome

        /** Publish [missed] (before the alarm goes quiet) and wait for "plan again?". */
        data class Ask(val missed: MissedStops) : Outcome
    }

    fun onStop(tracking: Boolean, hereId: Int?): Outcome {
        val spec = spec ?: return Outcome.Plain(endsTrip = false)
        if (!tracking) return Outcome.Plain(endsTrip = false)
        val ask = when (spec.askReroute) {
            AskReroute.NEVER -> false
            AskReroute.IF_PASSED -> _passed.isNotEmpty()
            AskReroute.ALWAYS -> true
        }
        if (ask) {
            val here = hereId ?: _passed.lastOrNull() ?: spec.stationId
            return Outcome.Ask(
                MissedStops(
                    spec.kind,
                    spec.stationId,
                    spec.destinationId,
                    _passed.toList(),
                    here
                )
            )
        }
        return Outcome.Plain(endsTrip = spec.endsTripOnStop)
    }

    /** Where to plan again from; null at the destination itself (nothing to plan). */
    fun rerouteFrom(missed: MissedStops): Int? =
        missed.hereId?.takeIf { it != missed.destinationId }

    /** The answer "no" to a wrong-way question: the person means it, no more wrong-way alarms on this trip. */
    fun muteWrongWay() {
        wrongWayMuted = true
    }

    /** The alarm is over (answered or given up); the mute stays with the trip. */
    fun clear() {
        spec = null
        _passed.clear()
    }

    /** A new trip (or none): everything starts clean. */
    fun reset() {
        clear()
        wrongWayMuted = false
        destinationRung = false
    }
}
