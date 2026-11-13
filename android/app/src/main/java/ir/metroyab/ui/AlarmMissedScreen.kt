package ir.metroyab.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue


import ir.metroyab.tracking.contract.MissedStops
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.metroyab.R
import ir.metroyab.model.MetroNetwork
import ir.metroyab.util.format.persianDigits

@Composable
internal fun MissedScreen(
    missed: MissedStops, network: MetroNetwork?, stopsBefore: Int,
    onApplyAdvice: (Int) -> Unit, onAnswer: (Boolean) -> Unit,
) {
    fun name(id: Int?) = id?.let { network?.stationById?.get(it)?.nameFa }.orEmpty()
    // The trip screen offers 0 to 2 stops before, so the advice stays within that.
    val advice = (stopsBefore + missed.passed.size).coerceIn(1, 2)
    var applied by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            val wrongWay = missed.kind == ir.metroyab.tracking.alarm.AlarmKind.WRONG_WAY
            Text(stringResource(if (wrongWay) R.string.missed_title_wrong_way else R.string.missed_title),
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            val passedNames = missed.passed.joinToString("، ") { name(it) }
            Text(
                when {
                    wrongWay && missed.passed.isEmpty() -> stringResource(R.string.missed_text_wrong_way_none, name(missed.alarmStationId))
                    wrongWay -> stringResource(R.string.missed_text_wrong_way, name(missed.alarmStationId), persianDigits(missed.passed.size), passedNames)
                    missed.atDestination -> stringResource(R.string.missed_text_destination, name(missed.alarmStationId), persianDigits(missed.passed.size), passedNames)
                    else -> stringResource(R.string.missed_text_transfer, name(missed.alarmStationId), persianDigits(missed.passed.size), passedNames)
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            if (missed.atDestination) {
                Text(stringResource(R.string.missed_advice, persianDigits(advice)), style = MaterialTheme.typography.bodyLarge)
                OutlinedButton(onClick = { onApplyAdvice(advice); applied = true }, enabled = !applied, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (applied) R.string.missed_advice_done else R.string.missed_advice_apply, persianDigits(advice)))
                }
            }
            Text(
                stringResource(R.string.missed_reroute_question, name(missed.hereId), name(missed.destinationId)),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onAnswer(true) }, modifier = Modifier.weight(1f).height(56.dp)) { Text(stringResource(R.string.missed_yes)) }
                OutlinedButton(onClick = { onAnswer(false) }, modifier = Modifier.weight(1f).height(56.dp)) { Text(stringResource(R.string.missed_no)) }
            }
        }
    }
}
