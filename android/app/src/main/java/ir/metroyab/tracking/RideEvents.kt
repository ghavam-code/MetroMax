package ir.metroyab.tracking

import ir.metroyab.R
import ir.metroyab.data.journal.EventType
import ir.metroyab.engine.EngineEvent
import ir.metroyab.engine.Estimate
import ir.metroyab.engine.TransferGuide
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.TransitMode
import ir.metroyab.notify.ArrivalAlerts
import ir.metroyab.notify.DestinationAlarm
import ir.metroyab.notify.WarningAlerts

/**
 * What the engine's events turn into: the station announcement, the line-change instruction, the
 * pre-alarm and the alarm at the destination, the warnings (off the route), the stations the train
 * ran through, and, while an alarm rings unanswered, the count of stops it goes on making.
 */
class RideEvents(
    private val host: RideHost,
    private val controller: TrackingController,
    private val rideLog: RideLog,
    private val ring: RingWatch,
    private val alarm: DestinationAlarm,
    private val arrivals: ArrivalAlerts,
    private val warnings: WarningAlerts,
    private val brt: BrtWatch,
    private val schedule: ScheduleWatch,
) {
    private val passes = PassDetector()

    /** The station whose line-change alert already rang (once per pass). */
    private var transferRungAt: Int? = null
    private val reminder = TransferReminder()

    /** The ride ended or the trip changed: the next one starts clean. */
    fun reset() {
        passes.reset()
        transferRungAt = null
        reminder.reset()
    }

    /** Every scan: still at the line change five minutes on, the platform is said once more (a switch in the settings). */
    fun tick(now: Long) {
        if (!host.tripOn || alarm.isRinging) return
        val network = host.reference?.network ?: return
        val (station, text) = reminder.due(host.activeEngine()?.currentEstimate()?.stationId, now) ?: return
        if (!host.settings.transferReminder) return
        rideLog.log(EventType.PRE_ALARM, station, detail = "transfer_reminder")
        arrivals.onTransferReminder(network, station, text, host.settings)
    }

    /** The user answered "plan again": the line-change alert may ring again. */
    fun forgetTransfer() { transferRungAt = null }

    fun handle(events: List<EngineEvent>) {
        // Announcements, alarms and the pass detector belong to tracking: data collection alone is silent.
        if (!host.tripOn) return
        val network = host.reference?.network ?: return
        for (event in events) {
            when (event) {
                is EngineEvent.Arrived -> {
                    // Nobody has answered the alarm: the stops the train goes on making are counted, nothing else is said.
                    if (ring.onArrived(event, alarm.isRinging)) {
                        controller.publish { it.copy(overshoot = ring.passed.toList()) }
                        continue
                    }
                    onArrived(event, network)
                }
                is EngineEvent.OffRoute -> {
                    if (alarm.isRinging && ring.station != null) continue
                    rideLog.log(EventType.OFF_ROUTE, event.stationId,
                        detail = "expected=${event.expectedNextId} wrong_direction=${event.wrongDirection}")
                    warnings.offRoute(network, event.stationId, event.expectedNextId, event.wrongDirection)
                }
                is EngineEvent.Overdue -> {
                    if (alarm.isRinging) continue
                    rideLog.log(EventType.OFF_ROUTE, event.fromStationId, detail = "overdue expected=${event.expectedNextId}")
                    warnings.overdue(network, event.expectedNextId)
                }
                is EngineEvent.PreAlarm -> {
                    rideLog.log(EventType.PRE_ALARM, event.destinationId, value = event.stopsLeft.toDouble())
                    alarm.preAlarm(network, event.destinationId, event.stopsLeft, host.settings)
                }
                is EngineEvent.DestinationReached -> {
                    rideLog.log(EventType.DESTINATION, event.destinationId)
                    ring.start(event.destinationId, atDestination = true)
                    alarm.ring(network, event.destinationId, host.settings)
                    controller.publish { it.copy(alarmRinging = true) }
                }
            }
        }
    }

    private fun onArrived(event: EngineEvent.Arrived, network: MetroNetwork) {
        val estimate = host.activeEngine()?.currentEstimate()
        val line = estimate?.lineId
        rideLog.log(EventType.ARRIVED, event.stationId, line, estimate?.probability,
            "stops=${event.stops} next=${event.nextStationId} route=${estimate?.routeId} travel=${estimate?.travelRouteId}")
        detectPassed(event.stationId, event.previousStopped, estimate)
        val transit = controller.state.value.transit
        if (transit == TransitMode.BRT) brt.measureHop(event.stationId)
        if (transit == TransitMode.METRO) schedule.onArrival(event.stationId, estimate)
        if (!event.stops) return
        // No questions while tracking (Nov 2026): the station is shown and notified, not asked.
        val transfer = transferText(event.stationId, estimate)
        if (transfer != null && transferRungAt != event.stationId) {
            transferRungAt = event.stationId
            transferText(event.stationId, estimate, R.string.transfer_reminder_towards, R.string.transfer_reminder)
                ?.let { reminder.arm(event.stationId, it, System.currentTimeMillis()) }
            ring.start(event.stationId, atDestination = false)
            rideLog.log(EventType.PRE_ALARM, event.stationId, line, detail = "transfer")
            alarm.ring(network, event.stationId, host.settings, transfer)
            controller.publish { it.copy(alarmRinging = true) }
        } else if (transfer == null) {
            arrivals.onArrived(network, event.stationId, event.nextStationId, host.settings, false, line, null)
        }
    }

    /** Logs and shows a station the train ran through (see [PassDetector]). */
    private fun detectPassed(stationId: Int, previousStopped: Boolean?, estimate: Estimate?) {
        val passed = passes.onArrival(stationId, previousStopped, estimate?.previousStationId, System.currentTimeMillis()) ?: return
        val prev = passed.stationId
        val scheduledS = estimate?.travelRouteId?.let { route -> host.reference?.timetable?.runTimeS(route, prev, stationId) }
        rideLog.log(EventType.PASSED, prev, estimate?.lineId, passed.tookS.toDouble(), "next=$stationId scheduled=$scheduledS")
        controller.publish { it.copy(passedStationIds = (it.passedStationIds - prev) + prev) }
    }

    /** At the trip's line change: what to do there, for the arrival notification. */
    private fun transferText(
        stationId: Int, estimate: Estimate?,
        withTowards: Int = R.string.transfer_now_towards, plain: Int = R.string.transfer_now,
    ): String? {
        val network = host.reference?.network ?: return null
        val plan = estimate?.trip?.plan ?: return null
        val t = TransferGuide.next(network, plan)?.takeIf { it.stationId == stationId } ?: return null
        val line = network.lineById[t.toLineId]?.nameFa ?: return null
        val towards = t.towardsStationId?.let { network.stationById[it]?.nameFa }
        val context = host.context
        return if (towards != null) context.getString(withTowards, line, towards) else context.getString(plain, line)
    }
}
