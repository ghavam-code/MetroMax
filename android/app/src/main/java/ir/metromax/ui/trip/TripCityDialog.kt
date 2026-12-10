package ir.metromax.ui.trip

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.ui.MainViewModel

/** Lets the passenger resolve a map mismatch even after leaving the screen where the trip started. */
@Composable
internal fun TripCityDialog(vm: MainViewModel, onSwitch: () -> Unit) {
    val state by vm.tripCityDecision.collectAsStateWithLifecycle()
    val decision = state ?: return
    val stay = { vm.answerTripCity(decision, switch = false) }
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.trip_city_title, decision.found.nameFa)) },
        text = { Text(stringResource(R.string.trip_city_message, decision.current.nameFa)) },
        confirmButton = {
            TextButton(onClick = { vm.answerTripCity(decision, switch = true); onSwitch() }) {
                Text(stringResource(R.string.trip_city_yes))
            }
        },
        dismissButton = { TextButton(onClick = stay) { Text(stringResource(R.string.trip_city_no)) } },
    )
}
