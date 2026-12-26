package ir.metromax.tracking

import ir.metromax.R
import ir.metromax.engine.Trip
import ir.metromax.notify.DestinationAlarm
import ir.metromax.tracking.alarm.AlarmKind
import ir.metromax.tracking.alarm.AlarmSession
import ir.metromax.util.format.persianDigits

/**
 * What the user does with a ringing alarm, whatever its kind (docs/proposals/alarm-scenarios.md): stops it, which
 * ends the trip at the destination or asks "plan the way again from here?" as its spec says, and answers that
 * question. The service says whether tracking is running; this class decides and acts.
 */
class AlarmAnswers(
    private val host: RideHost,
    private val controller: TrackingController,
    private val ring: AlarmSession,
    private val alarm: DestinationAlarm,
    private val events: RideEvents,
    /** Ends the trip (and the tracking if nothing else runs). */
    private val endTrip: () -> Unit,
) {
    /** The user stops the alarm (the screen, or the notification's button). */
    fun stopByUser(trackingRunning: Boolean) {
        val tracking = trackingRunning && host.tripOn
        val here = host.currentEstimate()?.stationId
        try {
            when (val outcome = ring.onStop(tracking, here)) {
                is AlarmSession.Outcome.Ask -> {
                    // Published first, so the alarm screen never sees a moment with neither the alarm nor the question.
                    controller.publish { it.copy(missed = outcome.missed) }
                    alarm.stop()
                }

                is AlarmSession.Outcome.Plain -> {
                    alarm.stop()
                    if (outcome.endsTrip) endTrip()
                }
            }
        } finally {
            // A second stop, or a cleanup error, must still silence the player and clear the session.
            alarm.stop()
            ring.clear()
            controller.publish { it.copy(overshoot = emptyList(), alarmKind = null) }
        }
    }

    /** The answer to "plan the way again?". */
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
        } else if (missed.kind == AlarmKind.WRONG_WAY && !reroute) {
            // "No": the person means to go this way. The trip goes on from here (the engine already planned from
            // here); no more wrong-way alarms on this trip, only the quiet warning (A6).
            ring.muteWrongWay()
        }
    }

    /** Called by [DestinationAlarm] after the alarm went quiet; [gaveUp] = nobody answered within the ceiling. */
    fun onAlarmStopped(gaveUp: Boolean) {
        controller.publish { it.copy(alarmRinging = false, alarmKind = null) }
        if (gaveUp && ring.spec != null) {
            // The 30-minute ceiling: the stations counted are not lost - the question waits, and a notification opens it (X1).
            val outcome =
                ring.onStop(tracking = host.tripOn, hereId = host.currentEstimate()?.stationId)
            if (outcome is AlarmSession.Outcome.Ask) {
                controller.publish { it.copy(missed = outcome.missed, overshoot = emptyList()) }
                val context = ir.metromax.data.settings.AppLocale.localized(host.context)
                alarm.notifyMissed(
                    context.getString(R.string.missed_notify_title),
                    context.resources.getQuantityString(
                        R.plurals.missed_notify_text,
                        outcome.missed.passed.size,
                        persianDigits(outcome.missed.passed.size)
                    )
                )
                ring.clear()
                host.refreshNotification()
                return
            }
        }
        if (ring.spec?.kind == AlarmKind.DESTINATION && controller.state.value.missed == null) {
            ring.clear()
            controller.clearTrip()
        }
        host.refreshNotification()
    }
}
