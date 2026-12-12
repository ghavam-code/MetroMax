package ir.metromax.ui.trip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ir.metromax.R
import ir.metromax.engine.Estimate
import ir.metromax.model.MapPlane
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.map.MapGeometry
import ir.metromax.ui.map.MetroMap
import ir.metromax.ui.map.rememberBaseMap

/** Pick a place on the Tehran map: tap it (a station or any spot), then confirm. */
@Composable
fun MapPickerDialog(
    network: MetroNetwork,
    plane: MapPlane,
    onDismiss: () -> Unit,
    onPicked: (lat: Double, lon: Double) -> Unit
) {
    val geometry = remember(network, plane) { MapGeometry(network, plane, geographic = true) }
    val baseMap by rememberBaseMap(plane.city)
    var picked by remember { mutableStateOf<Offset?>(null) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                MetroMap(
                    network = network,
                    geometry = geometry,
                    estimate = Estimate.Empty,
                    riding = false,
                    destinationId = null,
                    pathStations = emptySet(),
                    selectedStationId = null,
                    onStationTap = { id -> id?.let { picked = geometry.points[it] } },
                    onWorldTap = { picked = it },
                    modifier = Modifier.fillMaxSize(),
                    gpsPoint = picked,
                    baseMap = baseMap,
                )
                Text(
                    stringResource(R.string.map_pick_hint),
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp),
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.common_cancel)
                        )
                    }
                    Button(
                        onClick = {
                            picked?.let {
                                geometry.unproject(it).let { (la, lo) -> onPicked(la, lo) }
                            }
                        },
                        enabled = picked != null, modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.map_pick_confirm)) }
                }
            }
        }
    }
}
