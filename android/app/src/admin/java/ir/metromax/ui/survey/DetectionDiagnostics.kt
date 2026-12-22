package ir.metromax.ui.survey

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.engine.detection.GpsQuality
import ir.metromax.model.MetroNetwork
import ir.metromax.model.TransitMode
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.data.settings.shown

/** Survey-only view of the same decision written to the recording. */
@Composable
internal fun DetectionDiagnostics(state: TrackingState, network: MetroNetwork) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) { Text(stringResource(R.string.trip_detection_title)) }
    if (!expanded) return
    val d = state.detection ?: return
    val missing = stringResource(R.string.trip_detection_missing)
    val fix = state.gps?.takeIf { state.gpsOn && it.accuracyM < Float.MAX_VALUE }
    val age = state.snapshot?.timeMillis?.let { time -> fix?.let { (time - it.timeMillis) / SECOND_MS } }
    val previous = when (d.previous) {
        TransitMode.METRO -> stringResource(R.string.trip_choice_metro)
        TransitMode.BRT -> stringResource(R.string.trip_choice_bus)
        null -> missing
    }
    val quality = when (d.quality) {
        GpsQuality.EXCELLENT -> R.string.trip_fix_excellent
        GpsQuality.GOOD -> R.string.trip_fix_good
        GpsQuality.FAIR -> R.string.trip_fix_fair
        GpsQuality.WEAK -> R.string.trip_fix_weak
        GpsQuality.POOR -> R.string.trip_fix_poor
        GpsQuality.STALE -> R.string.trip_fix_stale
        GpsQuality.REJECTED -> R.string.trip_fix_rejected
        GpsQuality.MISSING -> R.string.trip_detection_missing
    }
    Text(network.stationById[d.station]?.shown() ?: missing)
    Text(stringResource(R.string.trip_last_mode, previous, stringResource(quality)))
    Text(stringResource(if (d.confirmed) R.string.trip_detection_confirmed else R.string.trip_detection_wait))
    val reason = when {
        d.surface -> R.string.trip_detection_platform
        d.mode == TransitMode.METRO -> R.string.trip_detection_radio
        d.mode == TransitMode.BRT && d.confirmed -> R.string.trip_detection_road
        d.mode == TransitMode.BRT -> R.string.trip_detection_near_bus
        else -> null
    }
    reason?.let { Text(stringResource(it)) }
    Text(stringResource(R.string.trip_detection_specific, d.specific, d.slots))
    Text(stringResource(R.string.trip_detection_stats, d.metroScore, d.busScore,
        state.snapshot?.cells?.size ?: 0, d.known, d.strongest?.toString() ?: missing,
        fix?.accuracyM?.toInt()?.toString() ?: missing, age?.toString() ?: missing))
}

private const val SECOND_MS = 1_000L
