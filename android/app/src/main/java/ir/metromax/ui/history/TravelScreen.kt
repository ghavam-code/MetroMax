package ir.metromax.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.history.Period
import ir.metromax.history.TravelPage
import ir.metromax.model.Line
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.ChoiceRow
import ir.metromax.ui.components.rememberConfirm

/** "My trips": what the person's own rides add up to, for this month, this year or all of them. */
@Composable
fun TravelScreen(vm: TravelViewModel) {
    val page by vm.page.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    val all = catalog ?: return
    page?.let {
        TravelContent(
            it,
            all::stationName,
            { id -> all.network.lineById[id] },
            onDelete = vm::deleteAll
        )
    }
}

/** [page] drawn; [name] and [line] give a station's name and a line (null: no longer in the data). */
@Composable
internal fun TravelContent(
    page: TravelPage,
    name: (Int) -> String?,
    line: (String) -> Line?,
    onDelete: () -> Unit
) {
    var period by rememberSaveable { mutableStateOf(Period.YEAR) }
    val view = page.of(period)
    val year = page.of(Period.YEAR).stats
    val ask = rememberConfirm(
        R.string.travel_delete_title,
        R.string.travel_delete_text,
        R.string.travel_delete_confirm
    )

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!page.hasRides) {
            Banner(stringResource(R.string.travel_empty))
        } else {
            ChoiceRow(
                options = listOf(
                    stringResource(R.string.travel_month),
                    stringResource(R.string.travel_year),
                    stringResource(R.string.travel_all)
                ),
                selected = period.ordinal,
                onSelect = { period = Period.entries[it] },
            )
            if (view.stats.isEmpty) {
                Banner(stringResource(R.string.travel_empty_period))
            } else {
                HeroCard(view, period)
                TrendCard(view.trend)
                LinesCard(view.stats, line)
                HabitCards(view.stats)
                FavouritePlacesCards(view.stats, name)
                RecordsCard(view.stats)
                RecentCard(view.stats.recent, name)
            }
            if (!year.isEmpty) YearCard(page.year, year, name)
            OutlinedButton(onClick = { ask(onDelete) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.travel_delete), textAlign = TextAlign.Center)
            }
        }
        Text(
            stringResource(R.string.travel_kept_here),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
