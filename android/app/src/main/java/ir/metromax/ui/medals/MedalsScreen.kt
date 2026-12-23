package ir.metromax.ui.medals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.history.Collections
import ir.metromax.history.StationCollection
import ir.metromax.model.Station
import ir.metromax.profile.Feature
import ir.metromax.profile.Points
import ir.metromax.profile.can
import ir.metromax.ui.components.Banner
import ir.metromax.ui.profile.ProfileViewModel
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.util.format.persianDigits

/** The line medals and station stamps of every city, opened from the profile. */
@Composable
fun MedalsScreen(vm: ProfileViewModel) {
    val collections by vm.collections.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val standing by vm.standing.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshStats() }
    MedalsContent(
        collections,
        catalog?.network?.stationById.orEmpty(),
        ranked = profile.can(Feature.RANKED),
        confirmed = standing?.medals?.size
    )
}

/** [openLine]: a line whose stations start shown (the layout check). */
@Composable
internal fun MedalsContent(
    collections: Collections,
    stations: Map<Int, Station>,
    openLine: String? = null,
    ranked: Boolean = true,
    /** Medals the server has confirmed; null before its first answer. */
    confirmed: Int? = null,
) {
    val (stamped, all) = StationCollection.total(collections.lines)
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            stringResource(
                R.string.medals_total,
                persianDigits(collections.badges.size),
                persianDigits(collections.lines.size)
            ),
            style = MaterialTheme.typography.titleLarge, color = MetroYellow
        )
        Text(
            stringResource(R.string.collection_total, persianDigits(stamped), persianDigits(all)),
            style = MaterialTheme.typography.titleMedium
        )
        Text(confirmed?.let { pluralStringResource(R.plurals.standing_medals, it, persianDigits(it)) }
            ?: stringResource(R.string.standing_pending),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(
                R.string.collection_hint,
                persianDigits(Points.NEW_STATION),
                persianDigits(Points.LINE)
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!ranked) Banner(stringResource(R.string.competition_unverified))
        collections.cities.forEach { city ->
            CityDrawer(collections, city) {
                city.lines.forEachIndexed { i, line ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    LineMedalCard(
                        line,
                        line.line.id in collections.badges,
                        stations,
                        initiallyOpen = line.line.id == openLine
                    )
                }
            }
        }
    }
}
