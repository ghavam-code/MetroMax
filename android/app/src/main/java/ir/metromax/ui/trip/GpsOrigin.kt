package ir.metromax.ui.trip

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import ir.metromax.model.RecentFix
import ir.metromax.planner.LinkResult
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.rememberPhoneFix

/**
 * A destination chosen with the origin left to be found: where the phone has a recent position in this city, that
 * is the origin. Filled once per destination, so an origin the person clears stays cleared. No question is asked:
 * without the access or a position nothing happens and the origin is found on the way, as before.
 */
@Composable
internal fun GpsOrigin(vm: MainViewModel, ref: ReferenceData, enabled: Boolean) {
    val places by vm.tripPlaces.collectAsStateWithLifecycle()
    val destination = places.destination
    val wanted = enabled && destination != null && places.origin == null
    val fix = rememberPhoneFix(enabled = wanted, maxAgeMs = RecentFix.MAX_AGE_MS)
    var filledFor by rememberSaveable { mutableStateOf<String?>(null) }
    val here = stringResource(R.string.place_here)
    val near = stringResource(R.string.place_near)
    LaunchedEffect(wanted, fix, destination) {
        if (destination == null) {
            filledFor = null
            return@LaunchedEffect
        }
        val key = "${destination.lat},${destination.lon}"
        if (!wanted || filledFor == key || !RecentFix.isUsableIn(fix, ref.city.map, System.currentTimeMillis())) return@LaunchedEffect
        filledFor = key
        vm.setOrigin(pointPlace(ref.network, LinkResult.Found(fix!!.lat, fix.lon, here), here, near))
    }
}
