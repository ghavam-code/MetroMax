package ir.metromax.ui.online

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import ir.metromax.R
import ir.metromax.online.OnlineDataDisplay
import ir.metromax.online.OnlineTable
import ir.metromax.online.RideInReview
import ir.metromax.ui.components.ActionRow
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.persianDigits

/** Separates recorded and public data using the RPC's permissions metadata rather than table-name guesses. */
internal fun LazyListScope.onlineTables(
    state: OnlineDataState.Tables,
    onOpen: (OnlineTable) -> Unit,
    onReload: () -> Unit,
    onDecide: (RideInReview, Boolean) -> Unit,
) {
    item {
        Button(
            onClick = onReload,
            enabled = !state.loading
        ) { Text(stringResource(R.string.online_data_reload)) }
        OnlineError(state.error)
        if (state.loading) Text(stringResource(R.string.online_data_loading))
        if (!state.loading && state.error == null && state.list.isEmpty()) Text(stringResource(R.string.online_data_empty))
    }
    // Odd rides earn nothing until decided here (owner, Dec 2026).
    item {
        Text(
            pluralStringResource(
                R.plurals.review_title,
                state.review.size,
                persianDigits(state.review.size),
            ),
            style = MaterialTheme.typography.titleMedium
        )
        if (state.review.isEmpty()) Text(
            stringResource(R.string.review_none),
            style = MaterialTheme.typography.bodySmall
        )
    }
    items(state.review, key = { it.rideId }) { ride ->
        SectionCard {
            Text(
                pluralStringResource(
                    R.plurals.review_ride,
                    ride.visits,
                    persianDigits(ride.userId.toString()),
                    ride.startedAt,
                    persianDigits(ride.visits)
                ), fontWeight = FontWeight.Bold
            )
            Text(ride.doubt, color = MaterialTheme.colorScheme.error)
            Text(ride.stations, style = MaterialTheme.typography.bodySmall)
            ActionRow(
                { m ->
                    Button(onClick = { onDecide(ride, true) }, modifier = m) {
                        Text(
                            stringResource(R.string.review_approve)
                        )
                    }
                },
                { m ->
                    OutlinedButton(onClick = { onDecide(ride, false) }, modifier = m) {
                        Text(
                            stringResource(R.string.review_reject)
                        )
                    }
                },
            )
        }
    }
    listOf(true, false).forEach { adminOnly ->
        item {
            Text(
                stringResource(if (adminOnly) R.string.online_data_recorded else R.string.online_data_metro),
                style = MaterialTheme.typography.titleMedium
            )
        }
        items(
            state.list.filter { it.onlyAdministrators == adminOnly },
            key = { it.name }) { table ->
            SectionCard(modifier = Modifier.clickable { onOpen(table) }) {
                Text(table.description?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.online_data_no_description),
                    fontWeight = FontWeight.Bold)
                Text(table.name, style = MaterialTheme.typography.bodySmall)
                Text(
                    stringResource(
                        R.string.online_data_count,
                        OnlineDataDisplay.count(table.rowCount)
                    )
                )
            }
        }
    }
}
