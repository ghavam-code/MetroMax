package ir.metromax.ui.components.permissions

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import ir.metromax.util.Permissions
import ir.metromax.util.openSafely

/**
 * Switches the phone's location on with as little as possible from the person. No app may switch it on by itself;
 * the closest is the system's own one-tap dialog ("turn on device location? - OK") from Google Play services, shown
 * at once, without an explanation of the app's own first. A phone without Google Play services gets the location
 * settings screen directly. Returns `turnOn { on -> ... }`: [on] tells whether location is on afterwards.
 */
@Composable
fun rememberLocationSwitch(): ((Boolean) -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var waitingForSettings by remember { mutableStateOf(false) }
    val done by rememberUpdatedState { on: Boolean ->
        val p = pending; pending = null; p?.invoke(on)
    }

    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            done(Permissions.isLocationEnabled(context))
        }
    // Back from the settings screen (no Google Play services): is it on now?
    LifecycleResumeEffect(Unit) {
        if (waitingForSettings) {
            waitingForSettings = false
            done(Permissions.isLocationEnabled(context))
        }
        onPauseOrDispose { }
    }

    return remember {
        { onDone ->
            if (Permissions.isLocationEnabled(context)) onDone(true)
            else {
                pending = onDone
                val openSettings = {
                    waitingForSettings = true
                    context.openSafely(Permissions.locationSettingsIntent())
                }
                if (!hasPlayServices(context)) openSettings()
                else {
                    // Low power is enough: the scans need the switch on, not Google's accuracy service (which a
                    // high-accuracy request would also ask about in the same dialog).
                    val request = LocationSettingsRequest.Builder()
                        .addLocationRequest(
                            LocationRequest.Builder(
                                Priority.PRIORITY_LOW_POWER,
                                10_000L
                            ).build()
                        )
                        .setAlwaysShow(true)
                        .build()
                    LocationServices.getSettingsClient(context).checkLocationSettings(request)
                        .addOnSuccessListener {
                            if (Permissions.isLocationEnabled(context)) done(
                                true
                            ) else openSettings()
                        }
                        .addOnFailureListener { e ->
                            val resolvable = e as? ResolvableApiException
                            if (resolvable != null) {
                                runCatching {
                                    launcher.launch(
                                        IntentSenderRequest.Builder(resolvable.resolution).build()
                                    )
                                }
                                    .onFailure { openSettings() }
                            } else openSettings()
                        }
                }
            }
        }
    }
}

private fun hasPlayServices(context: Context): Boolean = runCatching {
    GoogleApiAvailability.getInstance()
        .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
}.getOrDefault(false)

