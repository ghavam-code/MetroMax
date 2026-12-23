package ir.metromax.ui.trip

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.ChoiceRow
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.util.format.persianDigits

/** The big button that starts a ride. */
@Composable
internal fun StartButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(containerColor = MetroYellow, contentColor = BoardInk),
    ) {
        Icon(Icons.Default.DirectionsSubway, null, Modifier.padding(end = 8.dp))
        Text(label, textAlign = TextAlign.Center)
    }
}

/** Places the same alarm setting under the trip ends in each planning mode. */
@Composable
internal fun TripAlarmSettings(vm: MainViewModel, selected: Int) {
    AlarmBeforeCard(selected) { n -> vm.updateSettings { it.copy(alarmStopsBefore = n) } }
}

/** How many stops before the destination to be warned; one before is advised (owner, Dec 2026). */
@Composable
internal fun AlarmBeforeCard(selected: Int, onSelect: (Int) -> Unit) {
    SectionCard(stringResource(R.string.trip_alarm_before)) {
        // The chosen warning is yellow, so it reads at a glance; one under the other when they do not fit side by side.
        ChoiceRow(
            options = (0..2).map { n ->
                if (n == 0) stringResource(R.string.trip_alarm_at_destination) else pluralStringResource(
                    R.plurals.trip_alarm_n_before,
                    n,
                    persianDigits(n)
                )
            },
            selected = selected,
            onSelect = onSelect,
            activeColor = MetroYellow, activeContent = BoardInk,
        )
        Text(
            stringResource(R.string.trip_alarm_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
