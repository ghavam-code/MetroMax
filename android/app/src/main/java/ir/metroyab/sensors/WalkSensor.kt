package ir.metroyab.sensors

import android.Manifest
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import ir.metroyab.util.Permissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/** Where the steps come from. */
enum class StepSource {
    /** The phone's step-detector chip: nearly free on battery (newer phones). */
    HARDWARE,
    /** Step pattern found in the accelerometer by the app (phones without the chip). */
    ACCELEROMETER,
    NONE,
}

data class WalkReading(
    val walking: Boolean,
    /** Steps per minute over the last few seconds (0 when not walking). */
    val cadence: Int,
    val source: StepSource,
    /** When [walking] last changed (elapsed-realtime clock). */
    val sinceElapsed: Long = 0,
) {
    companion object {
        val None = WalkReading(false, 0, StepSource.NONE)
    }
}

/**
 * Is the user walking? Only meant for stations (getting on, changing lines, getting off):
 * the train's own movement comes from the radio, never from this sensor.
 *
 * Uses the hardware step detector when the phone has one and activity recognition is
 * allowed; otherwise finds steps in the accelerometer, which runs only while [armed]
 * (at a station), so the battery is spared during the ride.
 */
class WalkSensor(private val context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val stepDetector: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _reading = MutableStateFlow(WalkReading.None)
    val reading: StateFlow<WalkReading> = _reading.asStateFlow()

    private val steps = StepWindow()
    private val finder = StepFinder()
    /**
     * Samples arrive on their own thread: at 25-50 Hz they used to wake the main thread for
     * every one of them (2 % of a core, Nov 2026 profile). [steps] and [finder] are only
     * touched there.
     */
    private val thread = HandlerThread("metroyab-steps").apply { start() }
    private val handler = Handler(thread.looper)
    private var source = StepSource.NONE
    private var running = false
    private var accelOn = false

    /** The phone has a step-detector chip (it still needs the activity permission). */
    val hasHardware: Boolean get() = stepDetector != null

    fun start() {
        if (running) return
        running = true
        source = when {
            stepDetector != null && Permissions.granted(context, Manifest.permission.ACTIVITY_RECOGNITION) -> StepSource.HARDWARE
            accelerometer != null -> StepSource.ACCELEROMETER
            else -> StepSource.NONE
        }
        if (source == StepSource.HARDWARE) sensorManager.registerListener(this, stepDetector, SensorManager.SENSOR_DELAY_NORMAL, handler)
        _reading.value = WalkReading(false, 0, source)
    }

    /** At a station: the accelerometer fallback listens; on the train it is switched off. */
    fun setArmed(armed: Boolean) {
        if (!running || source != StepSource.ACCELEROMETER || armed == accelOn) return
        accelOn = armed
        if (armed) {
            // 25 Hz is plenty for a 2 Hz walking rhythm, and half the wake-ups of "GAME".
            sensorManager.registerListener(this, accelerometer, ACCEL_PERIOD_US, handler)
        } else {
            sensorManager.unregisterListener(this, accelerometer)
            handler.post {
                finder.reset()
                steps.clear()
                publish(SystemClock.elapsedRealtime())
            }
        }
    }

    fun stop() {
        running = false
        accelOn = false
        sensorManager.unregisterListener(this)
        handler.post {
            steps.clear()
            finder.reset()
            _reading.value = WalkReading.None
        }
    }

    /** Ends the sensor thread (the service is going away). */
    fun release() {
        stop()
        thread.quitSafely()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = SystemClock.elapsedRealtime()
        val step = when (event.sensor.type) {
            Sensor.TYPE_STEP_DETECTOR -> true
            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]; val y = event.values[1]; val z = event.values[2]
                finder.add(now, sqrt(x * x + y * y + z * z))
            }
            else -> false
        }
        // Only a step can change the reading; plain samples cost nothing more.
        if (step) {
            steps.add(now)
            publish(now)
        }
    }

    /** Re-evaluates without a new sample (a step detector is silent while the user stands). */
    fun refresh() { handler.post { publish(SystemClock.elapsedRealtime()) } }

    private fun publish(now: Long) {
        val old0 = _reading.value
        // A rhythm starts walking; it ends only [HOLD_MS] after the last step, so a pause at
        // a gate or a stair does not flip it (it flipped every 5 s on the Nov 2026 rides).
        val walking = steps.isWalking(now) || (old0.walking && steps.lastStepAt()?.let { now - it < HOLD_MS } == true)
        val old = _reading.value
        val next = WalkReading(walking, if (walking) steps.cadence(now) else 0, source,
            if (walking != old.walking) now else old.sinceElapsed)
        if (next != old) _reading.value = next
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val HOLD_MS = 10_000L
        const val ACCEL_PERIOD_US = 40_000
    }
}

/** Recent step times; walking = enough steps, evenly spaced, in the last few seconds. */
class StepWindow(private val windowMillis: Long = 6_000, private val minSteps: Int = 6) {
    private val times = ArrayDeque<Long>()

    fun add(t: Long) {
        times.addLast(t)
        trim(t)
    }

    fun clear() = times.clear()

    fun lastStepAt(): Long? = times.lastOrNull()

    fun isWalking(now: Long): Boolean {
        trim(now)
        if (times.size < minSteps) return false
        val gaps = times.zipWithNext { a, b -> (b - a).toDouble() }
        val mean = gaps.average()
        if (mean !in MIN_GAP_MS..MAX_GAP_MS) return false
        val sd = sqrt(gaps.sumOf { (it - mean) * (it - mean) } / gaps.size)
        // Walking is a rhythm; shaking on a train or in a hand is not.
        return sd / mean <= MAX_IRREGULARITY
    }

    fun cadence(now: Long): Int {
        trim(now)
        if (times.size < 2) return 0
        return ((times.size - 1) * 60_000.0 / (times.last() - times.first()).coerceAtLeast(1)).toInt()
    }

    private fun trim(now: Long) {
        while (times.isNotEmpty() && now - times.first() > windowMillis) times.removeFirst()
    }

    private companion object {
        const val MIN_GAP_MS = 300.0     // 200 steps/min: running
        const val MAX_GAP_MS = 1_000.0   // 60 steps/min: very slow walk
        const val MAX_IRREGULARITY = 0.35
    }
}

/**
 * Finds steps in raw accelerometer magnitudes: each step is one bump of the smoothed
 * magnitude above its running mean, at least [minGapMillis] after the previous one.
 */
class StepFinder(
    private val threshold: Float = 1.2f,
    private val minGapMillis: Long = 300,
) {
    private var mean = 0f
    private var smooth = 0f
    private var ready = false
    private var above = false
    private var lastStep = 0L

    /** Returns true when this sample completes a step. */
    fun add(t: Long, magnitude: Float): Boolean {
        if (!ready) {
            mean = magnitude
            smooth = magnitude
            ready = true
            return false
        }
        mean += (magnitude - mean) * 0.02f      // gravity + posture, slow
        smooth += (magnitude - smooth) * 0.3f   // removes sensor noise, keeps the step bump
        val d = smooth - mean
        if (!above && d > threshold) {
            above = true
            if (t - lastStep >= minGapMillis) {
                lastStep = t
                return true
            }
        } else if (above && d < threshold * 0.3f) {
            above = false
        }
        return false
    }

    fun reset() {
        ready = false
        above = false
        lastStep = 0L
    }
}
