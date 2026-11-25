package ir.metromax.ui.online

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import ir.metromax.R
import ir.metromax.online.OnlineDataDisplay
import ir.metromax.online.OnlineTable
import ir.metromax.ui.components.SectionCard

/** Separates recorded and public data using the RPC's permissions metadata rather than table-name guesses. */
internal fun LazyListScope.onlineTables(state: OnlineDataState.Tables, onOpen: (OnlineTable) -> Unit, onReload: () -> Unit) {
    item {
        Button(onClick = onReload, enabled = !state.loading) { Text(stringResource(R.string.online_data_reload)) }
        OnlineError(state.error)
        if (state.loading) Text(stringResource(R.string.online_data_loading))
        if (!state.loading && state.error == null && state.list.isEmpty()) Text(stringResource(R.string.online_data_empty))
    }
    listOf(true, false).forEach { adminOnly ->
        item { Text(stringResource(if (adminOnly) R.string.online_data_recorded else R.string.online_data_metro), style = MaterialTheme.typography.titleMedium) }
        items(state.list.filter { it.onlyAdministrators == adminOnly }, key = { it.name }) { table ->
            SectionCard(modifier = Modifier.clickable { onOpen(table) }) {
                Text(table.description?.takeIf { it.isNotBlank() } ?: stringResource(R.string.online_data_no_description), fontWeight = FontWeight.Bold)
                Text(table.name, style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.online_data_count, OnlineDataDisplay.count(table.rowCount)))
            }
        }
    }
}
