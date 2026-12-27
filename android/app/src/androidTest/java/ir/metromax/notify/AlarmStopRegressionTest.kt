package ir.metromax.notify

import android.content.Intent
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.data.settings.AppSettings
import ir.metromax.tracking.TrackingController
import ir.metromax.tracking.TrackingService
import ir.metromax.tracking.alarm.AlarmSpecs
import ir.metromax.tracking.contract.TrackingActions
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Production alarm player: repeating vibration starts, stop is idempotent, and ACTION_STOP_ALARM
 * reaches the service. Hardware cancel is checked from the host with dumpsys.
 */
class AlarmStopRegressionTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext

    @Test
    fun destinationStopClearsRinging() = ringThenStop(
        AlarmSpecs.destination(60, quiz = false, "مقصد", "پیاده شوید"),
        vibrate = true,
        sound = false,
    )

    @Test
    fun transferStopClearsRinging() = ringThenStop(
        AlarmSpecs.transfer(94, 60, setOf(95, 60), quiz = false, "تعویض", "پیاده شوید"),
        vibrate = true,
        sound = false,
    )

    @Test
    fun wrongWayStopClearsRinging() = ringThenStop(
        AlarmSpecs.wrongWay(94, 60, setOf(93, 92), "مسیر", "برگردید"),
        vibrate = true,
        sound = false,
    )

    @Test
    fun doubleStopIsSafe() {
        val alarm = DestinationAlarm(app)
        try {
            alarm.ring(destination(), silentVibrate())
            assertTrue(alarm.isRinging)
            alarm.stop()
            alarm.stop()
            assertFalse(alarm.isRinging)
        } finally {
            alarm.stop()
        }
    }

    @Test
    fun stopImmediatelyAfterStart() {
        val alarm = DestinationAlarm(app)
        try {
            alarm.ring(destination(), silentVibrate())
            alarm.stop()
            assertFalse(alarm.isRinging)
        } finally {
            alarm.stop()
        }
    }

    @Test
    fun newAlarmAfterPreviousStop() {
        val alarm = DestinationAlarm(app)
        try {
            alarm.ring(destination(), silentVibrate())
            alarm.stop()
            alarm.ring(destination(), silentVibrate())
            assertTrue(alarm.isRinging)
            SystemClock.sleep(800)
            alarm.stop()
            assertFalse(alarm.isRinging)
        } finally {
            alarm.stop()
        }
    }

    @Test
    fun soundOnVibrateOff() = ringThenStop(destination(), vibrate = false, sound = true)

    @Test
    fun soundAndVibrateTogether() = ringThenStop(destination(), vibrate = true, sound = true)

    @Test
    fun stopAlarmActionReachesTheService() {
        val alarm = DestinationAlarm(app)
        try {
            alarm.ring(destination(), silentVibrate())
            assertTrue(alarm.isRinging)
            app.startService(
                Intent(app, TrackingService::class.java).setAction(TrackingActions.ACTION_STOP_ALARM)
            )
            SystemClock.sleep(1_500)
            // The service owns its own player. This test rings a separate instance, so the
            // shared vibrator owner is the witness. A direct alarm.stop() here would hide a miss.
            assertTrue(Haptics.currentOwner() == Haptics.Owner.NONE)
        } finally {
            alarm.stop()
        }
    }

    @Test
    fun previewLeaveDoesNotCancelALiveAlarm() {
        val live = DestinationAlarm(app)
        val preview = DestinationAlarm(app)
        try {
            live.ring(destination(), silentVibrate())
            preview.preview(silentVibrate())
            preview.stopPreview()
            preview.stopPreview()
            assertTrue(live.isRinging)
            assertTrue(Haptics.currentOwner() == Haptics.Owner.ALARM)
        } finally {
            preview.stopPreview()
            live.stop()
        }
    }

    @Test
    fun liveAlarmWinsOverPreview() {
        val live = DestinationAlarm(app)
        val preview = DestinationAlarm(app)
        try {
            preview.preview(silentVibrate())
            live.ring(destination(), silentVibrate())
            preview.stopPreview()
            assertTrue(live.isRinging)
            assertTrue(Haptics.currentOwner() == Haptics.Owner.ALARM)
            live.stop()
            assertFalse(live.isRinging)
        } finally {
            preview.stopPreview()
            live.stop()
        }
    }

    /** Host holds this so dumpsys can see the repeating waveform, then ACTION_STOP_ALARM. */
    @Test
    fun holdRepeatingAlarmForHostStop() {
        val alarm = DestinationAlarm(app)
        try {
            alarm.ring(destination(), silentVibrate())
            SystemClock.sleep(20_000)
        } finally {
            alarm.stop()
        }
    }

    /**
     * Rings, then sends ACTION_STOP_ALARM from the app process (adb cannot start the non-exported service).
     * The local player is left ringing so a host dumpsys proves the service path cancelled vibration.
     */
    @Test
    fun holdUntilServiceStopAlarm() {
        val alarm = DestinationAlarm(app)
        try {
            alarm.ring(destination(), silentVibrate())
            SystemClock.sleep(HOLD_BEFORE_STOP_MS)
            app.startService(
                Intent(app, TrackingService::class.java).setAction(TrackingActions.ACTION_STOP_ALARM)
            )
            SystemClock.sleep(AFTER_REMOTE_STOP_MS)
        } finally {
            alarm.stop()
        }
    }

    /** Same as the live page and the full-screen «متوجه شدم»: cancel now, then ACTION_STOP_ALARM. */
    @Test
    fun holdUntilControllerStopAlarm() {
        val alarm = DestinationAlarm(app)
        try {
            alarm.ring(destination(), silentVibrate())
            SystemClock.sleep(HOLD_BEFORE_STOP_MS)
            TrackingController(app).stopAlarm()
            SystemClock.sleep(AFTER_REMOTE_STOP_MS)
        } finally {
            alarm.stop()
        }
    }

    private fun ringThenStop(
        spec: ir.metromax.tracking.alarm.AlarmSpec,
        vibrate: Boolean,
        sound: Boolean,
    ) {
        val alarm = DestinationAlarm(app)
        try {
            alarm.ring(
                spec,
                AppSettings(
                    alarmSound = sound,
                    alarmSpeak = false,
                    alarmVibrate = vibrate,
                    alarmNotify = false,
                    alarmFullScreen = false,
                ),
            )
            assertTrue(alarm.isRinging)
            SystemClock.sleep(1_200)
            alarm.stop()
            assertFalse(alarm.isRinging)
            SystemClock.sleep(400)
        } finally {
            alarm.stop()
        }
    }

    private fun destination() = AlarmSpecs.destination(60, quiz = false, "مقصد", "پیاده شوید")

    private fun silentVibrate() = AppSettings(
        alarmSound = false,
        alarmSpeak = false,
        alarmVibrate = true,
        alarmNotify = false,
        alarmFullScreen = false,
    )

    private companion object {
        const val HOLD_BEFORE_STOP_MS = 4_000L
        const val AFTER_REMOTE_STOP_MS = 32_000L
    }
}
