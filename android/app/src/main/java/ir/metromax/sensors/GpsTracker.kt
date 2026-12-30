package ir.metromax.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import ir.metromax.BuildConfig
import ir.metromax.diagnostics.ResourceDiagnostics
import ir.metromax.model.GpsFix

/**
 * The phone's own satellite receiver (no Google services: works on every phone in Iran).
 * Switched on only while it can help - on the BRT, or out of reach of the metro's cells -
 * because a searching receiver is one of the phone's hungriest parts. Underground it finds
 * nothing and the metro goes on by its cells alone.
 */
class GpsTracker(private val context: Context) {
    private val manager = ContextCompat.getSystemService(context, LocationManager::class.java)
    private var thread: HandlerThread? = null
    /** Each lifecycle owns a distinct request, even when two screens use the same feature. */
    class Client
    private val clients = mutableMapOf<Client, String>()
    @Volatile
    var latest: GpsFix? = null
        private set
    @Volatile
    var isOn = false
        private set

    // Every method spelled out: before Android 11 the other three have no default body, and Android 5-10 call
    // onStatusChanged/onProviderEnabled/onProviderDisabled too - a lambda listener crashed the app there (Nov 2026).
    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            latest = location.toFix()
            if (BuildConfig.ADMIN_EDITION) ResourceDiagnostics.onFix(latest)
        }

        @Deprecated("Deprecated in Android")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) { latest = null }
    }

    /** Turns the receiver on or off; does nothing without the location permission. */
    fun setWanted(wanted: Boolean) {
        setWanted(CLIENT_LEGACY, wanted, why = "legacy")
    }

    /** One process-wide receiver: the last client that still needs a fix keeps it on. */
    @Synchronized
    fun setWanted(client: Client, wanted: Boolean, why: String = "app") {
        if (wanted) clients[client] = why else clients.remove(client)
        if (BuildConfig.ADMIN_EDITION) ResourceDiagnostics.onClients(clients.values.toList(), isOn)
        if (clients.isEmpty()) stop() else start()
    }

    @SuppressLint("MissingPermission")
    private fun start() {
        if (manager == null) return
        if (!granted()) {
            stop()
            latest = null
            return
        }
        // Android resumes registered listeners when the provider is re-enabled.
        if (isOn) return
        val t = thread ?: HandlerThread("metromax-gps").also { it.start(); thread = it }
        try {
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                INTERVAL_MS,
                0f,
                listener,
                t.looper
            )
            isOn = true
            if (BuildConfig.ADMIN_EDITION) ResourceDiagnostics.onReceiver(true, clients.values.toList())
            // A restarted receiver may take long for its first fix: start from the last one it had (callers check its age).
            if (latest == null) manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?.let { latest = it.toFix() }
        } catch (e: RuntimeException) {
            Log.w(TAG, "GPS unavailable", e)
        }
    }

    fun stop() {
        if (!isOn) return
        manager?.removeUpdates(listener)
        isOn = false
        if (BuildConfig.ADMIN_EDITION) ResourceDiagnostics.onReceiver(false, clients.values.toList())
    }

    fun release() {
        release(CLIENT_LEGACY)
    }

    @Synchronized
    fun release(client: Client) {
        clients.remove(client)
        if (BuildConfig.ADMIN_EDITION) ResourceDiagnostics.onClients(clients.values.toList(), isOn)
        if (clients.isNotEmpty()) return
        stop()
        thread?.quitSafely()
        thread = null
        latest = null
    }

    /** A recent Android location may seed a route while the satellite receiver obtains its own fix. */
    @SuppressLint("MissingPermission")
    fun lastKnownOrigins(): List<GpsFix> {
        if (!granted()) return emptyList()
        return manager?.getProviders(true).orEmpty().mapNotNull { provider ->
            try {
                manager?.getLastKnownLocation(provider)?.toFix()
            } catch (error: RuntimeException) {
                Log.w(TAG, "Cached location unavailable for ${provider}", error)
                null
            }
        }
    }

    private fun granted() =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    /** Independent cross-check only while the live map is visible. Never feeds station detection. */
    @SuppressLint("MissingPermission")
    internal suspend fun watchNetwork(update: (GpsFix) -> Unit) {
        val service = manager ?: return
        if (!granted()) return
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = update(location.toFix())
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Legacy Android callback")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        try {
            if (LocationManager.NETWORK_PROVIDER !in service.allProviders) return
            service.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, NETWORK_MS, 0f,
                listener, android.os.Looper.getMainLooper())
            service.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let { update(it.toFix()) }
            kotlinx.coroutines.awaitCancellation()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            Log.w(TAG, "Network location unavailable: " + e.javaClass.simpleName)
        } finally {
            runCatching { service.removeUpdates(listener) }
                .onFailure { Log.w(TAG, "Could not release network location", it) }
        }
    }

    private fun Location.toFix(): GpsFix {
        // The fix's age from the monotonic clock: GPS time and the phone's clock can differ.
        val ageMs = (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000
        return GpsFix(
            timeMillis = System.currentTimeMillis() - ageMs.coerceAtLeast(0),
            lat = latitude, lon = longitude,
            accuracyM = if (hasAccuracy()) accuracy else Float.MAX_VALUE,
            speedMps = if (hasSpeed()) speed else null,
            bearing = if (hasBearing()) bearing else null,
            elapsedNanos = elapsedRealtimeNanos,
        )
    }

    companion object {
        private val CLIENT_LEGACY = Client()
        private const val TAG = "GpsTracker"
        private const val NETWORK_MS = 15_000L

        /** One fix every two seconds: the scans come every three. */
        const val INTERVAL_MS = 2_000L

        @Volatile
        private var shared: GpsTracker? = null

        fun shared(context: Context): GpsTracker =
            shared ?: synchronized(this) {
                shared ?: GpsTracker(context.applicationContext).also { shared = it }
            }
    }
}
