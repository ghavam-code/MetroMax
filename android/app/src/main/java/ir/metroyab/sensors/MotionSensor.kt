package ir.metroyab.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import ir.metroyab.model.MotionReading
import ir.metroyab.model.MotionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/**
 * Thresholds are first guesses; every scan records the raw [MotionReading.level] so they
 * can be calibrated from real rides (see the scan.motion_level column on the PC).
 */
data class MotionConfig(
    /** Below this RMS linear acceleration (m/s^2) the phone counts as still. */
    val stillBelow: Float = 0.12f,
    /** Above this it counts as moving; in between the previous state is kept (hysteresis). */
    val movingAbove: Float = 0.25f,
    /** A new state must hold this long before it is reported. */
    val holdMillis: Long = 2_500,
    /** RMS window. */
    val windowMillis: Long = 2_000,
)

/** Classifies the phone as STILL or MOVING from the accelerometer. */
class MotionSensor(context: Context, private val config: MotionConfig = MotionConfig()) : SensorEventListener {
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _reading = MutableStateFlow(MotionReading.Unknown)
    val reading: StateFlow<MotionReading> = _reading.asStateFlow()

    val isAvailable: Boolean get() = accelerometer != null

    private val gravity = FloatArray(3)
    private var gravityReady = false
    private val samples = ArrayDeque<Pair<Long, Float>>()
    private var sumSquares = 0.0
    private var pendingState: MotionState? = null
    private var pendingSince = 0L
    private var lastEmit = 0L

    fun start() {
        val sensor = accelerometer ?: return
        sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        samples.clear()
        sumSquares = 0.0
        gravityReady = false
        _reading.value = MotionReading.Unknown
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = SystemClock.elapsedRealtime()
        // Low-pass filter isolates gravity; the remainder is the phone's own acceleration.
        if (!gravityReady) {
            event.values.copyInto(gravity, endIndex = 3)
            gravityReady = true
            return
        }
        var sq = 0f
        for (i in 0..2) {
            gravity[i] = ALPHA * gravity[i] + (1 - ALPHA) * event.values[i]
            val linear = event.values[i] - gravity[i]
            sq += linear * linear
        }
        samples.addLast(now to sq)
        sumSquares += sq
        while (samples.isNotEmpty() && now - samples.first().first > config.windowMillis) {
            sumSquares -= samples.removeFirst().second
        }
        if (now - lastEmit < EMIT_EVERY_MS || samples.size < MIN_SAMPLES) return
        lastEmit = now
        classify(sqrt((sumSquares / samples.size).coerceAtLeast(0.0)).toFloat())
    }

    private fun classify(level: Float) {
        val current = _reading.value
        val target = when {
            level < config.stillBelow -> MotionState.STILL
            level > config.movingAbove -> MotionState.MOVING
            else -> current.state.takeIf { it != MotionState.UNKNOWN } ?: MotionState.MOVING
        }
        val wall = System.currentTimeMillis()
        if (target == current.state) {
            pendingState = null
            _reading.value = current.copy(level = level)
            return
        }
        if (pendingState != target) {
            pendingState = target
            pendingSince = wall
        }
        val held = wall - pendingSince >= config.holdMillis || current.state == MotionState.UNKNOWN
        _reading.value = if (held) MotionReading(target, level, wall) else current.copy(level = level)
        if (held) pendingState = null
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val ALPHA = 0.9f
        const val EMIT_EVERY_MS = 500L
        const val MIN_SAMPLES = 20
    }
}
