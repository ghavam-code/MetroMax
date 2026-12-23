package ir.metromax.ui


import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.MetroNetwork
import ir.metromax.tracking.alarm.AlarmKind
import ir.metromax.tracking.contract.MissedStops
import ir.metromax.ui.components.ActionRow
import ir.metromax.util.format.bidiIsolate
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

@Composable
internal fun MissedScreen(
    missed: MissedStops, network: MetroNetwork?, stopsBefore: Int,
    onApplyAdvice: (Int) -> Unit, onAnswer: (Boolean) -> Unit,
) {
    fun name(id: Int?) = bidiIsolate(id?.let { network?.stationById?.get(it)?.shown() }.orEmpty())
    // The trip screen offers 0 to 2 stops before, so the advice stays within that.
    val advice = (stopsBefore + missed.passed.size).coerceIn(1, 2)
    var applied by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            val wrongWay = missed.kind == AlarmKind.WRONG_WAY
            Text(
                stringResource(if (wrongWay) R.string.missed_title_wrong_way else R.string.missed_title),
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold
            )
            val passedNames = missed.passed.joinToString(stringResource(R.string.list_comma_join)) { name(it) }
            Text(
                when {
                    wrongWay && missed.passed.isEmpty() -> stringResource(
                        R.string.missed_text_wrong_way_none,
                        name(missed.alarmStationId)
                    )

                    wrongWay -> pluralStringResource(
                        R.plurals.missed_text_wrong_way,
                        missed.passed.size,
                        name(missed.alarmStationId),
                        persianDigits(missed.passed.size),
                        passedNames
                    )

                    missed.atDestination -> pluralStringResource(
                        R.plurals.missed_text_destination,
                        missed.passed.size,
                        name(missed.alarmStationId),
                        persianDigits(missed.passed.size),
                        passedNames
                    )

                    else -> pluralStringResource(
                        R.plurals.missed_text_transfer,
                        missed.passed.size,
                        name(missed.alarmStationId),
                        persianDigits(missed.passed.size),
                        passedNames
                    )
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            if (missed.atDestination) {
                Text(
                    pluralStringResource(R.plurals.missed_advice, advice, persianDigits(advice)),
                    style = MaterialTheme.typography.bodyLarge
                )
                OutlinedButton(
                    onClick = { onApplyAdvice(advice); applied = true },
                    enabled = !applied,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (applied) stringResource(R.string.missed_advice_done)
                        else pluralStringResource(
                            R.plurals.missed_advice_apply,
                            advice,
                            persianDigits(advice)
                        )
                    )
                }
            }
            Text(
                stringResource(
                    R.string.missed_reroute_question,
                    name(missed.hereId),
                    name(missed.destinationId)
                ),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            ActionRow(
                { m ->
                    Button(
                        onClick = { onAnswer(true) },
                        modifier = m.heightIn(min = 56.dp)
                    ) { Text(stringResource(R.string.missed_yes), textAlign = TextAlign.Center) }
                },
                { m ->
                    OutlinedButton(
                        onClick = { onAnswer(false) },
                        modifier = m.heightIn(min = 56.dp)
                    ) { Text(stringResource(R.string.missed_no), textAlign = TextAlign.Center) }
                },
                spacing = 12.dp,
            )
        }
    }
}
