package ir.metroyab.tracking

import ir.metroyab.engine.Trip
import ir.metroyab.notify.DestinationAlarm

/**
 * What the user does with a ringing alarm: stops it (which ends the trip at the destination), and, when
 * they slept through stations, answers "plan the way again?". The service says whether tracking is
 * running; this class decides and acts through the controller and the alarm.
 */
class AlarmAnswers(
    private val host: RideHost,
    private val controller: TrackingController,
    private val ring: RingWatch,
    private val alarm: DestinationAlarm,
    private val events: RideEvents,
    /** Ends the trip (and the tracking if nothing else runs). */
    private val endTrip: () -> Unit,
) {
    /** The user stops the alarm (the screen, or the notification's button). */
    fun stopByUser(trackingRunning: Boolean) {
        val tracking = trackingRunning && host.tripOn
        val here = host.activeEngine()?.currentEstimate()?.stationId
        when (val outcome = ring.onStopRequested(tracking, controller.trip.value?.destinationId, here)) {
            is RingWatch.Outcome.Slept -> {
                // The user slept on: ask (after the alarm is off) whether to plan the way again. Published
                // first, so the alarm screen never sees a moment with neither the alarm nor the question.
                controller.publish { it.copy(missed = outcome.missed) }
                alarm.stop()
            }
            is RingWatch.Outcome.Plain -> {
                // Confirming the destination alarm ends the tracking too; a line-change alert does not.
                alarm.stop()
                if (outcome.endsTrip) endTrip()
            }
        }
        ring.reset()
        controller.publish { it.copy(overshoot = emptyList()) }
    }

    /** The answer to "plan the way again?" after the user slept on. */
    fun answerMissed(reroute: Boolean, trackingRunning: Boolean) {
        val missed = controller.state.value.missed
        controller.publish { it.copy(missed = null) }
        if (missed == null || !trackingRunning || !host.tripOn) return
        val from = ring.rerouteFrom(missed)
        if (reroute && from != null) {
            // The destination is still known, and so is the place we are at now: plan again from here.
            ring.reset()
            events.forgetTransfer()
            controller.setTrip(Trip(missed.destinationId, host.settings.alarmStopsBefore, from))
        } else if (missed.atDestination) {
            endTrip()
        }
    }

    /** Called by [DestinationAlarm] after the alarm went quiet. */
    fun onAlarmStopped() {
        controller.publish { it.copy(alarmRinging = false) }
        if (ring.atDestination && controller.state.value.missed == null) {
            ring.reset()
            controller.clearTrip()
        }
        host.refreshNotification()
    }
}
