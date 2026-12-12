package ir.metromax.ui

import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.MetroApp
import ir.metromax.data.settings.AppSettings
import ir.metromax.engine.EngineEvent
import ir.metromax.engine.Trip
import ir.metromax.engine.TripLeg
import ir.metromax.model.TransitMode
import ir.metromax.notify.ArrivalAlerts
import ir.metromax.notify.DestinationAlarm
import ir.metromax.notify.OverlayBanner
import ir.metromax.notify.Speaker
import ir.metromax.notify.WarningAlerts
import ir.metromax.tracking.BrtWatch
import ir.metromax.tracking.RideEvents
import ir.metromax.tracking.RideHost
import ir.metromax.tracking.RideLegTransitions
import ir.metromax.tracking.RideLog
import ir.metromax.tracking.RideRecorder
import ir.metromax.tracking.ScheduleWatch
import ir.metromax.tracking.TrackingController
import ir.metromax.tracking.alarm.AlarmKind
import ir.metromax.tracking.alarm.AlarmSession
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the production event-to-alarm path with controlled arrivals and no recording session. */
class MixedRideAlarmIntegrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as MetroApp
    private val metro = TripLeg(TransitMode.METRO, listOf(101, 142))
    private val bus = TripLeg(TransitMode.BRT, listOf(5062, 5063, 5064))

    @Test
    fun metroToBusChangesOnceAndThenRingsForTheDestination() = checkAlarms(metro, bus)
    @Test
    fun busToMetroChangesOnceAndThenRingsForTheDestination() = checkAlarms(bus, metro)

    /** Replays a duplicate leg-end event after dismissal, then confirms the real destination. */
    private fun checkAlarms(first: TripLeg, last: TripLeg) {
        val container = app.container
        val ref = runBlocking { container.reference.get() }
        val trip = Trip(last.toId, originId = first.fromId, legs = listOf(first, last))
        instrumentation.runOnMainSync {
            val controller = TrackingController(app)
            val timeline = RideLegTransitions().apply { reset(trip) }
            val alarm = DestinationAlarm(app)
            val session = AlarmSession()
            val speaker = Speaker(app)
            val overlay = OverlayBanner(app)
            lateinit var events: RideEvents
            val host = object : RideHost {
                override val context = app
                override val settings = AppSettings(
                    alarmSound = false,
                    alarmSpeak = false,
                    alarmVibrate = false,
                    alarmNotify = false,
                    alarmFullScreen = false,
                )
                override val reference = ref
                override val tripOn = true
                override var surveyOnBrtLine = false
                override val quietForCall = false
                override val onMiddleLeg get() = timeline.onMiddleLeg
                override fun activeEngine() = null
                override fun currentEstimate() = null
                override fun engineOf(stationId: Int) = null
                override fun refreshNotification() = Unit

                override fun legEnded(destinationId: Int): Boolean {
                    val arrival = timeline.arrived(destinationId, trip.destinationId)
                    arrival.next?.let {
                        events.ringLegTransfer(
                            ref.network,
                            destinationId,
                            it.leg,
                            it.finalDestination
                        )
                        controller.publish { state -> state.copy(transit = it.leg.mode) }
                    }
                    return arrival.handled
                }
            }
            val log = RideLog(container.journal, container.appScope, { host.settings })
            events = RideEvents(
                host,
                controller,
                log,
                session,
                alarm,
                ArrivalAlerts(app, overlay, speaker),
                WarningAlerts(app),
                BrtWatch(container.journal, container.appScope, log),
                ScheduleWatch(controller, log) { emptyList() },
                RideRecorder(container.history, container.appScope),
            )
            try {
                controller.publish { it.copy(transit = first.mode) }
                val endOfLeg = listOf(EngineEvent.DestinationReached(first.toId))
                events.handle(endOfLeg)
                assertTrue(alarm.isRinging)
                assertEquals(AlarmKind.TRANSFER, controller.state.value.alarmKind)
                assertEquals(first.toId, controller.state.value.alarmStationId)
                assertEquals(last.mode, controller.state.value.transit)

                session.clear()
                alarm.stop()
                controller.publish { it.copy(alarmRinging = false, alarmKind = null) }
                events.handle(endOfLeg)
                assertFalse(alarm.isRinging)
                assertEquals(null, controller.state.value.alarmKind)

                events.handle(listOf(EngineEvent.DestinationReached(last.toId)))
                assertTrue(alarm.isRinging)
                assertEquals(AlarmKind.DESTINATION, controller.state.value.alarmKind)
                assertEquals(last.toId, controller.state.value.alarmStationId)
            } finally {
                alarm.stop()
                overlay.dismiss()
                speaker.release()
            }
        }
    }
}
