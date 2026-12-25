package ir.metromax.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import ir.metromax.model.GpsFix
import ir.metromax.util.Permissions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** One position, asked for now ("my location" as a trip's origin); null when there is none in 15 s. */
@SuppressLint("MissingPermission")
suspend fun currentFix(context: Context): GpsFix? {
    if (!Permissions.hasLocation(context)) return null
    val manager =
        ContextCompat.getSystemService(context, LocationManager::class.java) ?: return null
    // The satellite receiver first; a phone indoors may only have the network's idea of where it is.
    val providers = listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER
    ).filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
    for (provider in providers) {
        val fix =
            withTimeoutOrNull(if (provider == LocationManager.GPS_PROVIDER) 10_000L else 6_000L) {
                suspendCancellableCoroutine<GpsFix?> { cont ->
                    val cancel = CancellationSignal()
                    cont.invokeOnCancellation { cancel.cancel() }
                    LocationManagerCompat.getCurrentLocation(
                        manager,
                        provider,
                        cancel,
                        ContextCompat.getMainExecutor(context)
                    ) { loc ->
                        cont.resume(loc?.let {
                            GpsFix(
                                System.currentTimeMillis(),
                                it.latitude,
                                it.longitude,
                                if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE,
                                if (it.hasSpeed()) it.speed else null,
                                elapsedNanos = it.elapsedRealtimeNanos
                            )
                        })
                    }
                }
            }
        if (fix != null) return fix
    }
    return null
}
