package ir.metromax.ui.trip

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.engine.detection.GpsQuality
import ir.metromax.data.reference.ReferenceData
import ir.metromax.model.GpsFix
import ir.metromax.model.RecentFix
import ir.metromax.planner.Place
import ir.metromax.ui.components.rememberPhoneFix

/** Resolves the automatic choice for this plan without writing a coordinate into the user's origin field. */
@Composable
internal fun gpsOrigin(ref: ReferenceData, enabled: Boolean, trackingFix: GpsFix?): Place? {
    if (!enabled || !ir.metromax.util.Permissions.hasLocation(androidx.compose.ui.platform.LocalContext.current)) return null
    val now = System.currentTimeMillis()
    val tracked = trackingFix?.takeIf { GpsQuality.of(it, now) >= GpsQuality.POOR }
    val fix = rememberPhoneFix(enabled = tracked == null, maxAgeMs = RecentFix.MAX_AGE_MS)
    val accurate = listOfNotNull(tracked, fix).firstOrNull {
        GpsQuality.of(it, now) >= GpsQuality.POOR && RecentFix.usableOrigin(it, ref.city.map, now)
    }
    return accurate?.let { Place(stringResource(R.string.place_here), it.lat, it.lon) }
}
