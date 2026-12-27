package ir.metromax.notify

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.data.settings.AppSettings
import ir.metromax.tracking.alarm.AlarmSpecs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Holds a real repeating destination alarm so the host can read dumpsys vibrator_manager.
 * Not a passenger trip: sound is off, the screen is not opened, vibration is the production path.
 */
class AlarmVibrateProbeTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext

    @Test
    fun repeatingDestinationAlarmRingsThenStops() {
        val alarm = DestinationAlarm(app)
        val spec = AlarmSpecs.destination(60, quiz = false, title = "probe", text = "probe")
        val settings = AppSettings(
            alarmSound = false,
            alarmSpeak = false,
            alarmVibrate = true,
            alarmNotify = false,
            alarmFullScreen = false,
        )
        try {
            alarm.ring(spec, settings)
            assertTrue(alarm.isRinging)
            SystemClock.sleep(RING_MS)
            alarm.stop()
            assertFalse(alarm.isRinging)
            SystemClock.sleep(AFTER_STOP_MS)
        } finally {
            alarm.stop()
        }
    }

    private companion object {
        const val RING_MS = 6_000L
        const val AFTER_STOP_MS = 32_000L
    }
}
