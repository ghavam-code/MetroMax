package ir.metromax.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.City
import ir.metromax.data.settings.shown
import ir.metromax.ui.components.ChoiceChip
import ir.metromax.ui.components.SectionCard

/**
 * Whose metro the app shows. Choosing another city asks once (a running trip and its alarm end), then
 * the map, stations, trip planning and tracking all switch to that city's lines.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CityPicker(current: City, rideOn: Boolean, onChoose: (City) -> Unit) {
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    SectionCard(stringResource(R.string.settings_city)) {
        Text(
            stringResource(R.string.settings_city_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            City.entries.forEach { city ->
                ChoiceChip(
                    selected = city == current,
                    onClick = { if (city != current) asked = city.id },
                    label = city.shown()
                )
            }
        }
        if (current != City.TEHRAN) {
            Text(
                stringResource(R.string.settings_city_new),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    asked?.let { id ->
        val city = City.of(id)
        // A ride under way: ask whether it is to be cancelled; "no" keeps the ride and the city.
        AlertDialog(
            onDismissRequest = { asked = null },
            title = {
                Text(
                    stringResource(
                        if (rideOn) R.string.settings_city_ride_title else R.string.settings_city_confirm_title,
                        city.shown()
                    )
                )
            },
            text = {
                Text(
                    stringResource(
                        if (rideOn) R.string.settings_city_ride else R.string.settings_city_confirm,
                        city.shown()
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { asked = null; onChoose(city) }) {
                    Text(stringResource(if (rideOn) R.string.settings_city_ride_cancel else R.string.settings_city_switch))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    asked = null
                }) { Text(stringResource(if (rideOn) R.string.settings_city_ride_keep else R.string.common_cancel)) }
            },
        )
    }
}
