@file:OptIn(ExperimentalLayoutApi::class)

package ir.metromax.ui.online

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.online.OnlineCell
import ir.metromax.online.OnlineColumn
import ir.metromax.online.OnlineDataDisplay
import ir.metromax.online.OnlineDataProtocol
import ir.metromax.ui.components.SectionCard

/** Shows schema even for empty tables and composes only the visible grid rows of the requested page. */
@Composable
internal fun OnlineRows(
    state: OnlineDataState.Rows,
    onBack: () -> Unit,
    onPage: (Long) -> Unit,
    onReload: () -> Unit
) {
    val horizontalScroll = rememberScrollState()
    var columnsExpanded by rememberSaveable(state.table.name) { mutableStateOf(false) }
    var selectedCell by remember(
        state.table.name,
        state.page
    ) { mutableStateOf<Pair<String, String>?>(null) }
    val listState = key(state.table.name, state.page) { rememberLazyListState() }
    val names = remember(state.gridColumns) { state.gridColumns.map { it.name } }
    LazyColumn(state = listState) {
        item {
            SectionCard {
                TextButton(onClick = onBack) { Text(stringResource(R.string.online_data_back)) }
                Text(state.table.description?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.online_data_no_description),
                    fontWeight = FontWeight.Bold)
                Text(state.table.name, style = MaterialTheme.typography.bodySmall)
                Text(
                    stringResource(
                        R.string.online_data_count,
                        OnlineDataDisplay.count(state.total)
                    )
                )
                Button(
                    onClick = onReload,
                    enabled = !state.loading
                ) { Text(stringResource(R.string.online_data_reload)) }
                OnlineError(state.error)
                if (state.loading) Text(stringResource(R.string.online_data_loading))
            }
        }
        item {
            OnlineColumns(state.columns, columnsExpanded) { columnsExpanded = !columnsExpanded }
        }
        item {
            OnlinePages(state, onPage)
            if (!state.loading && state.error == null && state.rows.isEmpty()) Text(stringResource(R.string.online_data_empty))
        }
        if (state.gridColumns.isNotEmpty()) {
            item {
                GridRow(
                    names, stringResource(R.string.online_data_row_number),
                    names.map { OnlineCell(it, it) }, horizontalScroll, header = true,
                    onCell = { name, value -> selectedCell = name to value })
            }
            itemsIndexed(state.rows) { index, row ->
                val number = state.page * OnlineDataProtocol.PAGE_SIZE + index + 1
                val nullText = stringResource(R.string.online_data_null)
                GridRow(
                    names,
                    OnlineDataDisplay.count(number),
                    names.map { row[it] ?: OnlineCell(nullText, nullText) },
                    horizontalScroll,
                    alternate = index % 2 != 0,
                    onCell = { name, value -> selectedCell = name to value })
            }
            if (state.rows.isNotEmpty()) item { OnlinePages(state, onPage) }
        }
    }
    selectedCell?.let { (column, value) -> CellDialog(column, value) { selectedCell = null } }
}

/** Keeps schema details behind one compact toggle so the grid is immediately reachable on table entry. */
@Composable
private fun OnlineColumns(columns: List<OnlineColumn>, expanded: Boolean, onToggle: () -> Unit) {
    val action =
        stringResource(if (expanded) R.string.online_data_columns_collapse else R.string.online_data_columns_expand)
    SectionCard(
        modifier = Modifier.clickable(
            onClickLabel = action,
            role = Role.Button,
            onClick = onToggle
        )
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                stringResource(
                    R.string.online_data_columns_title,
                    OnlineDataDisplay.count(columns.size.toLong())
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                action,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (expanded) {
            val typeStyle = MaterialTheme.typography.bodySmall.toSpanStyle()
                .copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
            columns.forEach { column ->
                val type = stringResource(R.string.online_data_column_type, column.dataType)
                val meaning = column.description?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.online_data_no_description)
                val description = stringResource(R.string.online_data_column_description, meaning)
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(column.name) }
                    withStyle(typeStyle) { append(type) }
                    append(description)
                }, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Uses exact totals for all four controls, including the one empty page of an empty table. */
@Composable
private fun OnlinePages(state: OnlineDataState.Rows, onPage: (Long) -> Unit) {
    if (state.table.sortColumns.isNullOrEmpty()) {
        Text(stringResource(R.string.online_data_preview_only))
        return
    }
    Text(stringResource(R.string.online_data_refresh_hint))
    val pages = OnlineDataProtocol.pageCount(state.total)
    val offset = state.page * OnlineDataProtocol.PAGE_SIZE
    val start = if (state.rows.isEmpty()) 0L else offset + 1
    val end = if (state.rows.isEmpty()) 0L else offset + state.rows.size
    Text(
        stringResource(
            R.string.online_data_page,
            OnlineDataDisplay.count(state.page + 1),
            OnlineDataDisplay.count(pages)
        )
    )
    Text(
        stringResource(
            R.string.online_data_range,
            OnlineDataDisplay.count(start),
            OnlineDataDisplay.count(end),
            OnlineDataDisplay.count(state.total)
        )
    )
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TextButton(onClick = { onPage(0) }, enabled = !state.loading && state.page > 0) {
            Text(
                stringResource(R.string.online_data_first)
            )
        }
        TextButton(
            onClick = { onPage(state.page - 1) },
            enabled = !state.loading && state.page > 0
        ) { Text(stringResource(R.string.online_data_previous)) }
        TextButton(
            onClick = { onPage(state.page + 1) },
            enabled = !state.loading && state.page < pages - 1
        ) { Text(stringResource(R.string.online_data_next)) }
        TextButton(
            onClick = { onPage(pages - 1) },
            enabled = !state.loading && state.page < pages - 1
        ) { Text(stringResource(R.string.online_data_last)) }
    }
}
