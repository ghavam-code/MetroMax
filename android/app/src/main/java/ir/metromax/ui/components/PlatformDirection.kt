package ir.metromax.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.data.settings.shown
import ir.metromax.model.MetroNetwork

/** Keep equal station labels distinguishable by the actual headsign of each serving pattern. */
@Composable
internal fun PlatformDirection(network: MetroNetwork, id: Int) {
    val patterns = network.busPatterns[id] ?: return
    for (route in patterns) {
        val label = if (route.stationIds.lastOrNull() == id) stringResource(R.string.map_alight_only)
            else route.shown()
        if (label.isNotBlank()) Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
