package ir.metromax.ui.trip

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.model.City
import ir.metromax.ui.MainViewModel
import ir.metromax.data.settings.shown

/** Lets the passenger resolve a map mismatch even after leaving the screen where the trip started. */
@Composable
internal fun TripCityDialog(vm: MainViewModel, onSwitch: () -> Unit, onTrip: () -> Unit) {
    val state by vm.tripCityDecision.collectAsStateWithLifecycle()
    val outside by vm.tripOutsideMaps.collectAsStateWithLifecycle()
    if (outside) {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            title = { Text(stringResource(R.string.trip_city_outside)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.trip_city_choose))
                    City.entries.forEach { city ->
                        TextButton(onClick = { vm.chooseOutsideTripCity(city); onTrip() }) {
                            Text(
                                city.shown()
                            )
                        }
                    }
                }
            },
            confirmButton = {},
        )
        return
    }
    val decision = state ?: return
    val stay = { vm.answerTripCity(decision, switch = false); onTrip() }
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.trip_city_title, decision.found.shown())) },
        text = {
            Text(
                if (decision.from == null) stringResource(
                    R.string.trip_city_manual,
                    decision.found.shown()
                )
                else stringResource(R.string.trip_city_message, decision.current.shown())
            )
        },
        confirmButton = {
            TextButton(onClick = { vm.answerTripCity(decision, switch = true); onSwitch() }) {
                Text(stringResource(R.string.trip_city_yes))
            }
        },
        dismissButton = { TextButton(onClick = stay) { Text(stringResource(R.string.trip_city_no)) } },
    )
}
