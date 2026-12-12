package ir.metromax.ui

import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.R
import ir.metromax.ui.trip.TripScreen
import ir.metromax.ui.trip.placeOfStation
import ir.metromax.util.Permissions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** Checks the real start button before any fix, including denial of the phone's own location prompt. */
class AutomaticStartPhoneTest {
    @get:Rule
    val ui = createAndroidComposeRule<ComponentActivity>()

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    ).bufferedReader().use { it.readText().trim() }

    /** Ages only the refresh timestamp to reproduce ten offline hours using the phone's real network callback. */
    @Test
    fun overdueSettingsRefreshOnReconnect() {
        val ctx = ui.activity
        val network = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        fun connected() = network.getNetworkCapabilities(network.activeNetwork)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        check(!Permissions.isAirplaneMode(ctx))
        ui.waitUntil(60000) { connected() }
        val prefs = ctx.getSharedPreferences("base_settings", android.content.Context.MODE_PRIVATE)
        val original = prefs.getLong("fetched_at", 0)
        val wifi = shell("settings get global wifi_on") == "1"
        val mobile = shell("settings get global mobile_data") == "1"
        val old = System.currentTimeMillis() - java.util.concurrent.TimeUnit.HOURS.toMillis(10)
        try {
            if (mobile) shell("svc data disable")
            if (wifi) shell("svc wifi disable")
            ui.waitUntil(20000) { !connected() }
            check(prefs.edit().putLong("fetched_at", old).commit())
            if (mobile) shell("svc data enable")
            if (wifi) shell("svc wifi enable")
            ui.waitUntil(60000) { connected() }
            ui.waitUntil(90000) { prefs.getLong("fetched_at", 0) > old }
            val settings =
                (ctx.application as ir.metromax.MetroApp).container.baseSettings.settings.value
            assertEquals("001001109", settings.minimumRunnableVersion)
            assertEquals(1L, settings.int("chat_online", 0))
        } finally {
            if (mobile) shell("svc data enable")
            if (wifi) shell("svc wifi enable")
            if (prefs.getLong("fetched_at", 0) == old) prefs.edit().putLong("fetched_at", original)
                .commit()
        }
    }

    /** Waits for the system activity to finish opening before the back event, including OEM transitions. */
    private fun awaitLocationPrompt() {
        ui.waitUntil(20000) {
            val window =
                shell("dumpsys window").lineSequence().firstOrNull { "mCurrentFocus=" in it }
                    .orEmpty()
            "com.google.android.gms" in window || "com.android.settings" in window || "com.hihonor.settings" in window
        }
        android.os.SystemClock.sleep(500)
    }

    @Test
    fun startIsVisibleAndHandlesAirplaneAndLocationOff() {
        val ctx = ui.activity
        val vm = ui.runOnUiThread { ViewModelProvider(ctx)[MainViewModel::class.java] }
        check(!vm.tracking.value.running && vm.trip.value == null)
        val old = vm.tripPlaces.value
        val gps = shell("cmd location is-location-enabled")
        val airplane = Permissions.isAirplaneMode(ctx)
        try {
            shell("cmd location set-location-enabled false")
            shell("cmd connectivity airplane-mode enable")
            ui.waitUntil(20000) { vm.reference.value != null && Permissions.isAirplaneMode(ctx) }
            val net = vm.reference.value!!.network
            val stop = net.stationById.values.first { net.isBrtStation(it.id) }
            ui.runOnUiThread { vm.setOrigin(null); vm.setDestination(placeOfStation(stop)) }
            ui.setContent { TripScreen(vm) {} }
            val button = ui.onNodeWithText(ctx.getString(R.string.start_tracking))
            button.assertIsEnabled().performClick()
            ui.onNodeWithText(ctx.getString(R.string.trip_start_airplane)).assertExists()
            assertNull(vm.trip.value)
            shell("cmd connectivity airplane-mode disable")
            ui.waitUntil(10000) { !Permissions.isAirplaneMode(ctx) }
            button.performClick()
            awaitLocationPrompt()
            shell("input keyevent KEYCODE_BACK")
            ui.waitUntil(15000) {
                ui.onAllNodesWithText(ctx.getString(R.string.trip_start_needs_gps))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithText(ctx.getString(R.string.trip_start_needs_gps)).assertExists()
            assertNull(vm.trip.value)
            assertFalse(vm.tracking.value.trackingOn)
            button.performClick()
            awaitLocationPrompt()
            shell("cmd location set-location-enabled true")
            if (!ctx.hasWindowFocus()) shell("input keyevent KEYCODE_BACK")
            ui.waitUntil(15000) { vm.trip.value != null || vm.routeSearchStarted.value != null }
            if (vm.trip.value == null) ui.runOnUiThread { vm.cancelRouteSearch() }
            else ui.runOnUiThread { vm.cancelTrip() }
        } finally {
            shell("cmd location set-location-enabled " + gps)
            shell("cmd connectivity airplane-mode " + if (airplane) "enable" else "disable")
            ui.runOnUiThread { vm.setOrigin(old.origin); vm.setDestination(old.destination) }
        }
    }
}
