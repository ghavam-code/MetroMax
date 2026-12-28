package ir.metromax

import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.diagnostics.ResourceDiagnostics
import ir.metromax.online.AppAccount
import ir.metromax.security.SecretBox
import ir.metromax.sensors.GpsTracker
import ir.metromax.tracking.contract.TrackingMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only the explicitly selected disposable emulator may stage a synthetic credential. */
class UpgradeReplayTest {
    @Test fun isolatedUpgrade() {
        val stage = InstrumentationRegistry.getArguments().getString("metroStage")
        assumeTrue(stage != null && android.os.Build.MODEL.contains("sdk"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("account", 0)
        val account = AppAccount(context) { error("Offline fixture must never register") }
        runBlocking {
            if (stage == "seed") {
                check(!prefs.contains("token") && !prefs.contains("user_id"))
                check(prefs.edit().putString("token", SecretBox.seal("fixture-guest")).commit())
                check(account.accept("fixture-guest", 42L, "fixture-member") {})
            }
            check(account.userId == 42L && account.token() == "fixture-member")
            account.forgetRejected("fixture-guest")
            check(account.token() == "fixture-member")
        }
        if (stage == "replay") replay(context)
        if (stage == "service" && BuildConfig.ADMIN_EDITION) service(context)
    }

    /** Exercise the real Android service without an itinerary, while the emulator is offline. */
    private fun service(context: android.content.Context) = runBlocking {
        val intent = android.content.Intent(context, ir.metromax.ui.MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = InstrumentationRegistry.getInstrumentation().startActivitySync(intent)
        val controller = (context.applicationContext as MetroApp).container.tracking
        suspend fun expect(trip: Boolean, survey: Boolean) {
            android.util.Log.i("MetroReplay", "expect trip=$trip survey=$survey")
            val state = kotlinx.coroutines.withTimeoutOrNull(45000L) {
                controller.state.first { it.trackingOn == trip && it.surveyOn == survey && it.running == (trip || survey) }
            }
            check(state != null) {
                val actual = controller.state.value
                "Expected $trip/$survey, saw ${actual.trackingOn}/${actual.surveyOn}, running=${actual.running}"
            }
            check(("survey" in ResourceDiagnostics.snapshot().gpsClients) == survey)
        }
        try {
            for (surveyFirst in listOf(false, true)) {
                val first = if (surveyFirst) TrackingMode.SURVEY else TrackingMode.TRIP
                val second = if (surveyFirst) TrackingMode.TRIP else TrackingMode.SURVEY
                controller.start(first)
                expect(!surveyFirst, surveyFirst)
                controller.start(second)
                expect(true, true)
                controller.stop(first)
                expect(surveyFirst, !surveyFirst)
                controller.stop(second)
                expect(false, false)
            }
        } finally {
            controller.stop()
            activity.runOnUiThread { activity.finish() }
        }
    }

    /** Exercise real receiver ownership in both stop orders without writing a ride. */
    private fun replay(context: android.content.Context) {
        val gps = GpsTracker(context)
        val trip = GpsTracker.Client()
        val survey = GpsTracker.Client()
        try {
            for (surveyFirst in listOf(false, true)) {
                val first = if (surveyFirst) survey else trip
                val second = if (surveyFirst) trip else survey
                gps.setWanted(first, true)
                gps.setWanted(second, true)
                gps.release(first)
                check(gps.isOn)
                gps.release(second)
                check(!gps.isOn)
            }
            if (BuildConfig.ADMIN_EDITION) {
                val d = ResourceDiagnostics
                d.setEnabled(context, false)
                d.onCellScan(listOf(0))
                check(d.snapshot().cellScans == 0)
                d.setEnabled(context, true)
                d.beginRide(true, false)
                d.onCellScan(listOf(0))
                d.beginRide(true, true)
                d.onCellScan(listOf(1))
                check(d.snapshot().meanCellGapMs != null && d.snapshot().cellScans == 2)
                d.endRide()
                check(d.lastSnapshot()?.surveyOn == true && d.snapshot().cellScans == 0)
            }
        } finally {
            gps.release(trip)
            gps.release(survey)
        }
    }
}
