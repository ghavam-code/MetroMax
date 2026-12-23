package ir.metromax.ui.live

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.engine.TransferInstruction
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.TextDisc
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.bidiIsolate
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.delay
import ir.metromax.data.settings.shown

/**
 * The next line change spelled out: where to get off, which line to walk to, which
 * platform (by the direction's terminus, as signed in the station) and when the train leaves.
 * [here] = the user is at the transfer station now (shown louder).
 */
@Composable
fun TransferCard(
    t: TransferInstruction, network: MetroNetwork, here: Boolean, stopsUntil: Int?,
    walking: Boolean = false,
    summary: Boolean = false,
) {
    val station = bidiIsolate(network.stationById[t.stationId]?.shown() ?: return)
    // Keep the transfer warning on the folded board without covering the map with later steps.
    if (summary) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.transfer_title, station), style = MaterialTheme.typography.titleSmall)
                if (stopsUntil != null && stopsUntil > 0) Text(
                    pluralStringResource(
                        R.plurals.transfer_stops_until,
                        stopsUntil,
                        persianDigits(stopsUntil),
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        return
    }
    val from = t.fromLineId?.let { network.lineById[it] }
    val to = network.lineById[t.toLineId] ?: return
    val towards = t.towardsStationId?.let { network.stationById[it]?.shown() }?.let(::bidiIsolate)
    val nextStop = t.nextStopId?.let { network.stationById[it]?.shown() }?.let(::bidiIsolate)
    val toColor = lineColor(to.color)
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (here) toColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (here) stringResource(R.string.transfer_here_title, station)
                else stringResource(R.string.transfer_title, station),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium,
            )
            if (!here && stopsUntil != null && stopsUntil > 0) {
                Text(
                    pluralStringResource(
                        R.plurals.transfer_stops_until,
                        stopsUntil,
                        persianDigits(stopsUntil),
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (here && walking) {
                Text(
                    stringResource(R.string.walk_transfer, to.shown()),
                    style = MaterialTheme.typography.titleMedium,
                    color = toColor
                )
            }
            from?.let {
                Step(
                    persianDigits(1),
                    stringResource(R.string.transfer_step_off, it.shown(), station),
                    lineColor(it.color)
                )
            }
            Step(
                persianDigits(2),
                if (towards != null) stringResource(
                    R.string.ride_board_line_towards,
                    to.shown(),
                    towards
                )
                else stringResource(R.string.transfer_step_walk, to.shown()),
                toColor
            )
            nextStop?.let {
                Step(persianDigits(3), stringResource(R.string.transfer_step_next, it), toColor)
            }
        }
    }
}

@Composable
private fun Step(number: String, text: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TextDisc(number, color)
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
    }
}

/** Stations the train ran through on this ride (it does that to catch up a delay). */
@Composable
fun PassedCard(passed: List<Int>, network: MetroNetwork) {
    val names = passed.mapNotNull { network.stationById[it]?.shown() }
    if (names.isEmpty()) return
    SectionCard {
        Text(stringResource(R.string.passed_title), style = MaterialTheme.typography.titleSmall)
        Text(
            names.joinToString(stringResource(R.string.list_comma_join)),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/**
 * Live notes: anything the user wants to tell (operator announcements, real arrival times,
 * crowding...). Logged with time, station and line, and exported with the ride.
 */
@Composable
fun NotesCard(count: Int, onSend: (String) -> Boolean, waitSeconds: () -> Int) {
    var text by rememberSaveable { mutableStateOf("") }
    // One note every 30 s: a countdown instead of silently dropping the text.
    var wait by remember { mutableStateOf(0) }
    LaunchedEffect(wait > 0) {
        while (wait > 0) {
            delay(1_000); wait = waitSeconds()
        }
    }
    val send = {
        if (text.isNotBlank()) {
            if (onSend(text)) text = ""
            wait = waitSeconds()
        }
    }
    val quick = { note: String -> onSend(note); wait = waitSeconds() }
    SectionCard(stringResource(R.string.notes_title)) {
        Text(
            stringResource(R.string.notes_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            QUICK_NOTES.forEach { id ->
                val label = stringResource(id)
                AssistChip(onClick = { quick(label) }, enabled = wait == 0, label = { Text(label) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.notes_placeholder)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                maxLines = 4,
            )
            IconButton(onClick = send, enabled = text.isNotBlank() && wait == 0) {
                Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.notes_send))
            }
        }
        if (wait > 0) {
            Text(
                pluralStringResource(R.plurals.chat_wait, wait, persianDigits(wait)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (count > 0) {
            Text(
                pluralStringResource(R.plurals.notes_count, count, persianDigits(count)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private val QUICK_NOTES = listOf(
    R.string.note_doors_open,
    R.string.note_departed,
    R.string.note_no_stop,
    R.string.note_announcement_skip,
    R.string.note_waiting_tunnel,
    R.string.note_got_off,
    R.string.note_wrong,
)
