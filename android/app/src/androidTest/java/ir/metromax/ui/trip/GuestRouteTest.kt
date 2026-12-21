package ir.metromax.ui.trip

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ir.metromax.ui.live.LiveScreen
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import ir.metromax.MetroApp
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.theme.MetroTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

/** Exercise both directions with the actual Tehran network, without starting a tracking session. */
class GuestRouteTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private companion object {
        const val WATCH_MS = 75000L
        const val POLL_MS = 500L
    }

    /** Replay the reported first station using the bundled network without changing phone tracking. */
    @Test fun bagheriBoardingDirection() {
        val app = rule.activity.application as MetroApp
        val network = runBlocking { app.container.reference.get() }.network
        val start = network.stations.first { !network.isBrtStation(it.id) && "باقری" in it.nameFa }
        val destination = network.stations.first { !network.isBrtStation(it.id) && "نواب" in it.nameFa }
        val tracker = ir.metromax.engine.TripTracker(network)
        tracker.start(ir.metromax.engine.Trip(destination.id), null)
        tracker.onArrived(start.id)
        val trip = requireNotNull(tracker.progress())
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[MainViewModel::class.java] }
        val state = app.container.tracking
        val before = state.state.value
        check(!before.running && state.trip.value == null)
        try {
            state.publish { before.copy(trackingOn = true, estimate = before.estimate.copy(
                stationId = start.id, nextStationId = trip.nextStationId, trip = trip
            )) }
            rule.setContent {
                MetroTheme(ThemeMode.LIGHT) {
                    Box(Modifier.height(320.dp)) { LiveScreen(vm) }
                }
            }
            val toggle = app.getString(R.string.live_trip_details)
            rule.waitUntil(20_000) { rule.onAllNodesWithText(toggle).fetchSemanticsNodes().isNotEmpty() }
            val manage = app.getString(R.string.live_manage)
            rule.onNodeWithText(manage).assertIsDisplayed()
            rule.onNodeWithText(start.nameFa).performTouchInput {
                swipe(bottomCenter, topCenter)
            }
            rule.onNodeWithText(manage).assertDoesNotExist()
            rule.onNodeWithText(start.nameFa).performTouchInput { swipeDown() }
            rule.onNodeWithText(manage).assertIsDisplayed()
            rule.onNodeWithText(toggle).performClick()
            rule.onNodeWithText(app.getString(R.string.trip_cancel)).performScrollTo().assertIsDisplayed()
            rule.onNodeWithText("صادقیه", substring = true).performScrollTo().assertIsDisplayed()
            rule.onAllNodesWithText("علم و صنعت", substring = true).onLast().assertIsDisplayed()
        } finally {
            state.publish { before }
        }
    }

    @Test fun mixedRoutes() {
        val app = rule.activity.application as MetroApp
        val network = runBlocking { app.container.reference.get() }.network
        val bus = network.stations.first { network.isBrtStation(it.id) && "اطهار" in it.nameFa }
        val metro = network.stations.first { !network.isBrtStation(it.id) && "آزادگان" in it.nameFa }
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[MainViewModel::class.java] }
        val before = vm.tripPlaces.value
        val title = app.getString(R.string.route_title)
        try {
            val visible = mutableStateOf(true)
            rule.setContent {
                val tabs = rememberSaveableStateHolder()
                if (visible.value) tabs.SaveableStateProvider("trip") {
                    MetroTheme(ThemeMode.DARK) { TripScreen(vm) }
                }
            }
            for ((a,b) in listOf(bus to metro, metro to bus)) {
                rule.runOnIdle { vm.setDestination(null) }
                rule.waitForIdle()
                rule.runOnIdle { vm.setOrigin(placeOfStation(a)); vm.setDestination(placeOfStation(b)) }
                rule.waitUntil(20000) { rule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
                rule.onNodeWithText(title).performScrollTo().assertIsDisplayed()
                if (!vm.profile.value.verified) rule.onNodeWithText(app.getString(R.string.trip_pro_only)).assertExists()
                val snapshot = checkNotNull(vm.mixedPreview.result.value)
                check(snapshot.from.stationId == a.id && snapshot.to.stationId == b.id)
                val longCheck = InstrumentationRegistry.getArguments().getString("watchRoute") == "true"
                if (longCheck) {
                    val until = android.os.SystemClock.elapsedRealtime() + WATCH_MS
                    while (android.os.SystemClock.elapsedRealtime() < until) {
                        rule.onNodeWithText(title).assertIsDisplayed()
                        android.os.SystemClock.sleep(POLL_MS)
                        rule.mainClock.advanceTimeBy(POLL_MS)
                    }
                    rule.waitUntil(5000) { vm.mixedPreview.result.value !== snapshot }
                }
                rule.runOnIdle { visible.value = false }
                rule.onNodeWithText(title).assertDoesNotExist()
                rule.runOnIdle { visible.value = true }
                rule.onNodeWithText(title).assertIsDisplayed()
                rule.onAllNodesWithText(a.nameFa, substring = true).onLast().assertExists()
                rule.onAllNodesWithText(b.nameFa, substring = true).onLast().assertExists()
            }
        } finally {
            rule.runOnIdle { vm.setOrigin(before.origin); vm.setDestination(before.destination) }
        }
    }
}
