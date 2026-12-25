package ir.metromax.tracking

import ir.metromax.R
import ir.metromax.data.journal.EventType
import ir.metromax.engine.EngineEvent
import ir.metromax.engine.Estimate
import ir.metromax.engine.TransferGuide
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TransitMode
import ir.metromax.notify.ArrivalAlerts
import ir.metromax.engine.boardingRoute
import ir.metromax.engine.TripTracker
import ir.metromax.engine.Trip
import ir.metromax.notify.Notifications
import ir.metromax.notify.RideNotices
import ir.metromax.notify.DestinationAlarm
import ir.metromax.notify.WarningAlerts
import ir.metromax.tracking.alarm.AlarmSession
import ir.metromax.tracking.alarm.AlarmSpec
import ir.metromax.tracking.alarm.AlarmSpecs
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.shown

/**
 * What the engine's events turn into: the station announcement, the line-change instruction, the
 * pre-alarm and the alarm at the destination, the warnings (off the route), the stations the train
 * ran through, and, while an alarm rings unanswered, the count of stops it goes on making.
 */
class RideEvents(
    private val host: RideHost,
    private val controller: TrackingController,
    private val rideLog: RideLog,
    private val ring: AlarmSession,
    private val alarm: DestinationAlarm,
    private val arrivals: ArrivalAlerts,
    private val warnings: WarningAlerts,
    private val brt: BrtWatch,
    private val schedule: ScheduleWatch,
    private val recorder: RideRecorder,
) {
    private val passes = PassDetector()
    private val strings get() = AppLocale.localized(host.context)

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
        val (station, text) = reminder.due(host.currentEstimate()?.stationId, now) ?: return
        if (!host.settings.transferReminder) return
        rideLog.log(EventType.PRE_ALARM, station, detail = "transfer_reminder")
        arrivals.onTransferReminder(network, station, text, host.settings)
    }

    /** The user answered "plan again": the line-change alert may ring again. */
    fun forgetTransfer() {
        transferRungAt = null
    }

    fun handle(events: List<EngineEvent>) {
        // Announcements, alarms and the pass detector belong to tracking: data collection alone is silent.
        if (!host.tripOn) return
        val network = host.reference?.network ?: return
        for (event in events) {
            when (event) {
                is EngineEvent.Arrived -> {
                    rideLog.reached(event.stationId, host.currentEstimate()?.lineId)
                    remember(event)
                    when (ring.onArrived(event.stationId, event.stops, alarm.isRinging)) {
                        // Nobody has answered the alarm: the stops the train goes on making are counted, nothing else is said.
                        AlarmSession.Arrival.COUNTED -> {
                            controller.publish { it.copy(overshoot = ring.passed.toList()) }
                            continue
                        }
                        // On the right way again (the right train after a line change, or turned round): the alarm
                        // stops by itself and the station is announced as usual (alarm-scenarios B3, B5, B6).
                        AlarmSession.Arrival.BACK_ON_ROUTE -> {
                            rideLog.log(
                                EventType.PRE_ALARM,
                                event.stationId,
                                detail = "alarm_back_on_route kind=${ring.spec?.kind} passed=${ring.passed.size}"
                            )
                            ring.clear()
                            alarm.stop()
                            controller.publish {
                                it.copy(
                                    overshoot = emptyList(),
                                    alarmKind = null
                                )
                            }
                        }

                        AlarmSession.Arrival.NOT_RINGING -> Unit
                    }
                    val covered = RideNotices.hasDestination(events, event.stationId) &&
                        (host.settings.alarmNotify || host.settings.alarmFullScreen) &&
                        Notifications.alarmEnabled(host.context)
                    onArrived(event, network, covered)
                }

                is EngineEvent.OffRoute -> {
                    if (alarm.isRinging && ring.spec != null) continue
                    rideLog.log(
                        EventType.OFF_ROUTE, event.stationId,
                        detail = "expected=${event.expectedNextId} wrong_direction=${event.wrongDirection} boarded=${event.boarded}"
                    )
                    // Rode off the plan: a full alarm (A2, A4, A7) - unless the person said they mean to go this way (A6).
                    // The platform of the opposite direction is only a warning: not boarded yet (A8).
                    // Past the destination (its alarm went unanswered) the train going on is not a wrong way (X6).
                    if (ring.destinationRung) continue
                    if (event.boarded && !ring.wrongWayMuted) ringWrongWay(event, network)
                    else warnings.offRoute(
                        network,
                        event.stationId,
                        event.expectedNextId,
                        event.wrongDirection,
                        event.boarded
                    )
                }

                is EngineEvent.Overdue -> {
                    if (alarm.isRinging || host.quietForCall) continue
                    rideLog.log(
                        EventType.OFF_ROUTE,
                        event.fromStationId,
                        detail = "overdue expected=${event.expectedNextId}"
                    )
                    warnings.overdue(network, event.expectedNextId)
                }

                is EngineEvent.PreAlarm -> {
                    // A middle leg of a mixed way: its end is a change, said when it comes (no warning before).
                    if (host.onMiddleLeg) continue
                    rideLog.log(
                        EventType.PRE_ALARM,
                        event.destinationId,
                        value = event.stopsLeft.toDouble()
                    )
                    alarm.preAlarm(network, event.destinationId, event.stopsLeft, host.settings)
                }

                is EngineEvent.DestinationReached -> {
                    // The end of a middle leg (off the bus for the metro, or the other way): a change, not the destination.
                    if (host.legEnded(event.destinationId)) continue
                    rideLog.log(EventType.DESTINATION, event.destinationId)
                    recorder.onDestination()
                    val dest = network.stationById[event.destinationId]?.shown().orEmpty()
                    // Replaces any other alarm that may ring (X2).
                    ring(
                        AlarmSpecs.destination(
                            event.destinationId, host.settings.alarmQuiz,
                            strings.getString(R.string.alarm_title, dest),
                            strings.getString(R.string.alarm_text)
                        )
                    )
                }
            }
        }
    }

    /** The station goes into the person's own history (stamps, points, analysis). */
    private fun remember(event: EngineEvent.Arrived) {
        val estimate = host.currentEstimate()
        val planned = estimate?.trip?.trip?.let { PlannedWay(it.originId, it.destinationId) }
        recorder.onArrived(
            event,
            estimate?.lineId,
            planned,
            controller.state.value.transit == TransitMode.BRT,
            System.currentTimeMillis()
        )
    }

    /** Keep recording and measuring even when the destination alarm replaces the arrival. */
    private fun onArrived(event: EngineEvent.Arrived, network: MetroNetwork, covered: Boolean) {
        val estimate = host.currentEstimate()
        val line = estimate?.lineId
        rideLog.log(
            EventType.ARRIVED, event.stationId, line, estimate?.probability,
            "stops=${event.stops} next=${event.nextStationId} route=${estimate?.routeId} travel=${estimate?.travelRouteId} by_user=${event.byUser}"
        )
        val transit = controller.state.value.transit
        // The pass detector reads the metro's radio stops.
        if (transit == TransitMode.METRO) detectPassed(
            event.stationId,
            event.previousStopped,
            estimate
        )
        if (transit == TransitMode.BRT) brt.measureHop(event.stationId)
        if (transit == TransitMode.METRO) schedule.onArrival(event.stationId, estimate)
        if (!event.stops) return
        // No questions while tracking (Nov 2026): the station is shown and notified, not asked.
        val transfer = transferText(event.stationId, estimate)
        if (transfer != null && transferRungAt != event.stationId) {
            transferRungAt = event.stationId
            transferText(
                event.stationId,
                estimate,
                R.string.transfer_reminder_towards,
                R.string.transfer_reminder
            )
                ?.let { reminder.arm(event.stationId, it, System.currentTimeMillis()) }
            rideLog.log(EventType.PRE_ALARM, event.stationId, line, detail = "transfer")
            val plan = estimate?.trip?.plan.orEmpty()
            val at = plan.indexOfFirst { it.stationId == event.stationId }
            val ahead =
                if (at >= 0) plan.drop(at + 1).mapTo(HashSet()) { it.stationId } else emptySet()
            ring(
                AlarmSpecs.transfer(
                    event.stationId,
                    estimate?.trip?.trip?.destinationId ?: event.stationId,
                    ahead,
                    host.settings.alarmQuiz,
                    strings.getString(
                        R.string.alarm_transfer_title,
                        network.stationById[event.stationId]?.shown().orEmpty()
                    ),
                    transfer,
                    TransferGuide.next(network, plan)
                )
            )
        } else if (transfer == null && !covered) {
            val route = event.trip?.boardingRoute(network)?.takeIf { event.trip.plan.firstOrNull()?.stationId == event.stationId }
            arrivals.onArrived(network, event.stationId, host.settings, false, line,
                towards = route?.stopIds?.lastOrNull())
        }
    }

    /** Uses the transfer alarm at the boundary between two trackers so answering keeps the final destination. */
    fun ringLegTransfer(
        network: MetroNetwork,
        stationId: Int,
        next: ir.metromax.engine.TripLeg,
        destinationId: Int
    ) {
        val tracker = TripTracker(network, next.stationIds)
        tracker.start(Trip(next.toId, originId = next.fromId), next.fromId)
        val route = tracker.progress()?.boardingRoute(network)
        val terminal = route?.stopIds?.lastOrNull()
        val direction = terminal?.let { network.stationById[it]?.shown() }
        val here = network.stationById[stationId]?.shown().orEmpty()
        val there = network.stationById[next.fromId]?.shown().orEmpty()
        val message =
            if (next.mode == TransitMode.BRT) R.string.leg_end_to_bus else R.string.leg_end_to_metro
        ring(
            AlarmSpecs.transfer(
                stationId,
                destinationId,
                next.stationIds.drop(1).toSet(),
                host.settings.alarmQuiz,
                strings.getString(R.string.leg_end_title, here),
                strings.getString(message, there) + if (direction == null) "" else
                    " " + strings.getString(R.string.jv_towards, direction)
            ).copy(walkTo = next.fromId.takeIf { it != stationId }, nextTerminal = terminal)
        )
    }

    /** Starts [spec]: the session follows it, the player rings it, the screen learns its kind. */
    private fun ring(spec: AlarmSpec) {
        ring.start(spec)
        alarm.ring(spec, host.settings)
        controller.publish {
            it.copy(
                alarmRinging = true,
                alarmKind = spec.kind,
                alarmStationId = spec.stationId,
                alarmChange = spec.change,
                overshoot = emptyList()
            )
        }
    }

    /** Off the plan: the wrong-way alarm, with the way back as the stations that stop it by themselves. */
    private fun ringWrongWay(event: EngineEvent.OffRoute, network: MetroNetwork) {
        val trip = host.currentEstimate()?.trip ?: return
        val here = network.stationById[event.stationId]?.shown().orEmpty()
        val expected = event.expectedNextId?.let { network.stationById[it]?.shown() }
        val context = strings
        val text = if (expected != null) context.getString(
            R.string.alarm_wrong_way_text_next,
            here,
            expected
        )
        else context.getString(R.string.alarm_wrong_way_text, here)
        // The engine has already planned from here; that plan is the way back.
        ring(
            AlarmSpecs.wrongWay(
                event.stationId,
                trip.trip.destinationId,
                trip.plan.mapTo(HashSet()) { it.stationId },
                context.getString(R.string.alarm_wrong_way_title),
                text
            )
        )
    }

    /** Logs and shows a station the train ran through (see [PassDetector]). */
    private fun detectPassed(stationId: Int, previousStopped: Boolean?, estimate: Estimate?) {
        val passed = passes.onArrival(
            stationId,
            previousStopped,
            estimate?.previousStationId,
            System.currentTimeMillis()
        ) ?: return
        val prev = passed.stationId
        val scheduledS = estimate?.travelRouteId?.let { route ->
            host.reference?.timetable?.runTimeS(
                route,
                prev,
                stationId
            )
        }
        rideLog.log(
            EventType.PASSED,
            prev,
            estimate?.lineId,
            passed.tookS.toDouble(),
            "next=$stationId scheduled=$scheduledS"
        )
        controller.publish { it.copy(passedStationIds = (it.passedStationIds - prev) + prev) }
    }

    /** At the trip's line change: what to do there, for the arrival notification. */
    private fun transferText(
        stationId: Int, estimate: Estimate?,
        withTowards: Int = R.string.transfer_now_towards, plain: Int = R.string.transfer_now,
    ): String? {
        val network = host.reference?.network ?: return null
        val plan = estimate?.trip?.plan ?: return null
        val t =
            TransferGuide.next(network, plan)?.takeIf { it.stationId == stationId } ?: return null
        val line = network.lineById[t.toLineId]?.shown() ?: return null
        val towards = t.towardsStationId?.let { network.stationById[it]?.shown() }
        val context = strings
        return if (towards != null) context.getString(
            withTowards,
            line,
            towards
        ) else context.getString(plain, line)
    }
}
