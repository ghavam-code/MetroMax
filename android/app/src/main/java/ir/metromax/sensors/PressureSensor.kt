package ir.metromax.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.core.content.ContextCompat

/**
 * Barometer, if the phone has one. Recorded with every scan: going down to an
 * underground platform raises pressure by roughly 1-3 hPa, which the PC side can use
 * as extra evidence that a report really came from the metro.
 */
class PressureSensor(context: Context) : SensorEventListener {
    private val sensorManager = ContextCompat.getSystemService(context, SensorManager::class.java)
    private val sensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_PRESSURE)

    @Volatile
    var latestHpa: Float? = null
        private set

    val isAvailable: Boolean get() = sensor != null

    fun start() {
        sensor?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
        latestHpa = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val value = event.values[0]
        val prev = latestHpa
        latestHpa = if (prev == null) value else prev * 0.8f + value * 0.2f
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
