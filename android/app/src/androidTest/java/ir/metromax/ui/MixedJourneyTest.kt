package ir.metromax.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import ir.metromax.MetroApp
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.planner.GuidedWay
import ir.metromax.planner.TripPlanner
import ir.metromax.planner.tripLegs
import ir.metromax.tracking.RideLegTransitions
import ir.metromax.ui.live.LiveScreen
import ir.metromax.ui.theme.MetroTheme
import ir.metromax.ui.trip.TripScreen
import ir.metromax.ui.trip.placeOfStation
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test

/** Exercise both real tabs with a controlled tracker state, without starting sensors or recording a ride. */
class MixedJourneyTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun bothModesStayVisibleAcrossTheTransfer() {
        val app = rule.activity.application as MetroApp
        val tracker = app.container.tracking
        val old = tracker.state.value
        check(!old.running && tracker.trip.value == null)
        val vm = rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java] }
        val ref = runBlocking { withTimeout(60_000) { vm.reference.filterNotNull().first() } }
        val net = ref.network
        fun station(id: Int) = net.stationById.getValue(id)
        val from = placeOfStation(station(5064))
        val to = placeOfStation(station(35))
        val way = requireNotNull(TripPlanner(net, ref.lineTimes).plan(from, to, 8 * 3600))
        val legs = way.tripLegs { net.lineById[it]?.mode }
        check(legs.size == 2 && legs.first().toId == 5062 && legs.last().fromId == 142) { legs.toString() }
        val live = mutableStateOf(false)
        val transitions = RideLegTransitions()
        fun verify() {
            for (id in listOf(5064, 5063, 5062, 142, 94, 136, 35)) {
                val name = station(id).nameFa
                rule.waitUntil(15_000) { rule.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
            }
        }
        try {
            rule.runOnUiThread {
                tracker.publish { it.copy(trackingOn = true) }
                vm.startTrip(35, 5064, GuidedWay(1, from, to, way), legs)
                transitions.reset(requireNotNull(tracker.trip.value))
                tracker.publish { it.copy(mixedRoute = transitions.route, estimate = it.estimate.copy(stationId = 5063)) }
            }
            rule.setContent {
                MetroTheme(ThemeMode.DARK) { if (live.value) LiveScreen(vm) else TripScreen(vm) }
            }
            verify()
            rule.runOnIdle { live.value = true }
            val manage = app.getString(R.string.live_manage)
            rule.onNodeWithText(manage).assertExists()
            rule.onNodeWithText(station(5063).nameFa).performClick()
            rule.onNodeWithText(manage).assertDoesNotExist()
            rule.onNodeWithText(station(5063).nameFa).performClick()
            rule.onNodeWithText(manage).assertExists()
            rule.onNodeWithText(app.getString(R.string.live_trip_details)).performClick()
            verify()
            rule.runOnIdle {
                transitions.arrived(5062, 35)
                tracker.publish { it.copy(mixedRoute = transitions.route, estimate = it.estimate.copy(stationId = 142)) }
            }
            rule.waitUntil(15_000) {
                rule.onAllNodesWithText(app.getString(R.string.trip_stop_passed)).fetchSemanticsNodes().size == 3
            }
            verify()
            rule.runOnIdle { live.value = false }
            verify()
        } finally {
            rule.runOnUiThread {
                tracker.clearTrip()
                tracker.publish { old }
            }
        }
    }
}
