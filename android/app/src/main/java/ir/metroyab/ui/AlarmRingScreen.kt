package ir.metroyab.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue


import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metroyab.R
import ir.metroyab.model.MetroNetwork
import ir.metroyab.util.format.persianDigits

@Composable
internal fun RingScreen(
    title: String, text: String, quiz: Boolean, overshoot: List<Int>, network: MetroNetwork?, onDismiss: () -> Unit,
    /** The trip's destination: once it is behind, the screen says where the person is now and how far past it. */
    destinationId: Int? = null,
    /** Why it rings: the words for stations passed follow it (a line change has no "destination behind"). */
    kind: ir.metroyab.tracking.alarm.AlarmKind? = null,
) {
    val here = overshoot.lastOrNull()?.let { network?.stationById?.get(it)?.nameFa }
    val destination = destinationId?.let { network?.stationById?.get(it)?.nameFa }
    val passedIt = here != null && destination != null && kind == ir.metroyab.tracking.alarm.AlarmKind.DESTINATION
    // Off the way (wrong train, or the old line after a change): where the person is, and how far off.
    val away = here != null && !passedIt

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.errorContainer) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Default.Alarm, null, Modifier.size(96.dp))
            Spacer(Modifier.height(20.dp))
            Text(if (passedIt || away) stringResource(R.string.alarm_passed_title, here.orEmpty()) else title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(when {
                passedIt -> stringResource(R.string.alarm_passed_text, destination.orEmpty(), persianDigits(overshoot.size))
                away -> stringResource(R.string.alarm_away_text, persianDigits(overshoot.size))
                else -> text
            },
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(36.dp))
            if (quiz) Quiz(onSolved = onDismiss)
            else Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text(stringResource(R.string.alarm_dismiss), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}
