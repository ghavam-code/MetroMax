package ir.metromax.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.ui.trip.TripIllustration

/** The same day/night metro artwork as the journey planner follows the in-app theme. */
@Composable
internal fun LoginHeader() {
    TripIllustration()
    Text(stringResource(R.string.profile_choice), style = MaterialTheme.typography.headlineSmall)
}

/** The server independently checks which of these entry paths is allowed. */
internal enum class Entry(val label: Int, val purpose: String) {
    REGISTER(R.string.profile_register, "register"),
    PASSWORD(R.string.profile_password_mode, "password"),
    RECOVER(R.string.profile_reset, "recover"),
    CHANGE(R.string.profile_change_mobile, "change")
}

@Composable
internal fun LoginChoices(choose: (Entry) -> Unit) {
    Text(stringResource(R.string.profile_welcome_rule), style = MaterialTheme.typography.bodyLarge)
    val size = Modifier.fillMaxWidth().heightIn(min = 54.dp)
    Button(onClick = { choose(Entry.REGISTER) }, modifier = size) {
        Text(stringResource(R.string.profile_register), style = MaterialTheme.typography.titleMedium)
    }
    OutlinedButton(onClick = { choose(Entry.PASSWORD) }, modifier = size) {
        Text(stringResource(R.string.profile_enter), style = MaterialTheme.typography.titleMedium)
    }
    Text(stringResource(R.string.profile_single), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
