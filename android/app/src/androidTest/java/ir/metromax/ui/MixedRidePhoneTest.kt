package ir.metromax.ui

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.MetroApp
import ir.metromax.R
import ir.metromax.engine.BrtTracker
import ir.metromax.engine.EngineEvent
import ir.metromax.engine.GpsPositioning
import ir.metromax.engine.Trip
import ir.metromax.engine.TripLeg
import ir.metromax.engine.WayLegs
import ir.metromax.model.TransitMode
import ir.metromax.tracking.alarm.AlarmKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Feeds controlled states to the installed alarm activity without recording a synthetic passenger journey. */
class MixedRidePhoneTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MetroApp

    @Test
    fun transferStaysBlueUntilDismissed() = checkTransfer(true)
    @Test
    fun unattendedTransferDoesNotBecomeDestination() = checkTransfer(false)

    private fun checkTransfer(touch: Boolean) {
        val controller = app.container.tracking
        val before = controller.state.value
        try {
            controller.publish {
                it.copy(
                    alarmRinging = true,
                    alarmKind = AlarmKind.TRANSFER,
                    alarmStationId = 94
                )
            }
            ActivityScenario.launch(AlarmActivity::class.java).use {
                val blue = compose.onNodeWithText(app.getString(R.string.ring_kind_transfer))
                blue.assertExists()
                if (touch) compose.onNodeWithText(app.getString(R.string.alarm_dismiss))
                    .performClick()
                else android.os.SystemClock.sleep(1200)
                controller.publish { it.copy(alarmRinging = false, alarmKind = null) }
                compose.onNodeWithText(app.getString(R.string.ring_kind_destination))
                    .assertDoesNotExist()
            }
        } finally {
            controller.publish { before }
        }
    }

    @Test
    fun artworkAppearsOnlyAtLaunchAndExpiresAfterOneSecond() {
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            val artwork = compose.onNodeWithTag("opening_artwork")
            compose.mainClock.advanceTimeByFrame()
            artwork.assertExists()
            compose.mainClock.advanceTimeBy(800)
            artwork.assertExists()
            compose.mainClock.advanceTimeBy(300)
            artwork.assertDoesNotExist()
            activity.moveToState(Lifecycle.State.CREATED)
            activity.moveToState(Lifecycle.State.RESUMED)
            compose.mainClock.advanceTimeByFrame()
            artwork.assertDoesNotExist()
        }
    }

    @Test
    fun stablePlannedBusFixesStartAtMahalati() {
        val route = WayLegs(
            Trip(
                5064, legs = listOf(
                    TripLeg(TransitMode.METRO, listOf(101, 142)),
                    TripLeg(TransitMode.BRT, listOf(5062, 5063, 5064))
                )
            )
        )
        val bus = kotlinx.coroutines.runBlocking { app.container.reference.get() }.brt!!
        val positions = bus.stations.filter { it.lat != null && it.lon != null }
            .associate { it.id to (it.lat!! to it.lon!!) }
        val positioning = GpsPositioning(positions)
        fun fix(id: Int, at: Long) = positions.getValue(id).let { (lat, lon) ->
            ir.metromax.model.GpsFix(at, lat, lon, 85f)
        }
        for (t in listOf(30_000L, 33_000L, 36_000L, 39_000L)) {
            val stop = positioning.nearest(fix(5062, t))!!.first
            assertEquals(5062, stop)
            assertEquals(t == 39_000L, route.busReached(stop, t, t, 0))
        }
        val tracker = BrtTracker(bus, positions)
        tracker.startTrip(route.legTrip(5062))
        assertEquals(5062, tracker.currentEstimate().stationId)
        val middle = tracker.onFix(fix(5063, 100_000), 100_000)
        assertTrue(middle.events.any { it is EngineEvent.Arrived && it.stationId == 5063 })
        val end = tracker.onFix(fix(5064, 200_000), 200_000)
        assertTrue(end.events.any { it is EngineEvent.DestinationReached && it.destinationId == 5064 })
    }
}
