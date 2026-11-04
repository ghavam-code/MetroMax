package ir.metroyab.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import ir.metroyab.model.GpsFix

/**
 * The phone's own satellite receiver (no Google services: works on every phone in Iran).
 * Switched on only while it can help - on the BRT, or out of reach of the metro's cells -
 * because a searching receiver is one of the phone's hungriest parts. Underground it finds
 * nothing and the metro goes on by its cells alone.
 */
class GpsTracker(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var thread: HandlerThread? = null
    @Volatile var latest: GpsFix? = null
        private set
    var isOn = false
        private set

    private val listener = LocationListener { location -> latest = location.toFix() }

    /** Turns the receiver on or off; does nothing without the location permission. */
    fun setWanted(wanted: Boolean) { if (wanted) start() else stop() }

    @SuppressLint("MissingPermission")
    private fun start() {
        if (isOn || manager == null || !granted()) return
        if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) return
        val t = thread ?: HandlerThread("metroyab-gps").also { it.start(); thread = it }
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, INTERVAL_MS, 0f, listener, t.looper)
            isOn = true
        } catch (e: RuntimeException) {
            Log.w(TAG, "GPS unavailable", e)
        }
    }

    fun stop() {
        if (!isOn) return
        manager?.removeUpdates(listener)
        isOn = false
    }

    fun release() {
        stop()
        thread?.quitSafely()
        thread = null
        latest = null
    }

    private fun granted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun Location.toFix(): GpsFix {
        // The fix's age from the monotonic clock: GPS time and the phone's clock can differ.
        val ageMs = (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000
        return GpsFix(
            timeMillis = System.currentTimeMillis() - ageMs.coerceAtLeast(0),
            lat = latitude, lon = longitude,
            accuracyM = if (hasAccuracy()) accuracy else Float.MAX_VALUE,
            speedMps = if (hasSpeed()) speed else null,
        )
    }

    private companion object {
        const val TAG = "GpsTracker"
        /** One fix every two seconds: the scans come every three. */
        const val INTERVAL_MS = 2_000L
    }
}
