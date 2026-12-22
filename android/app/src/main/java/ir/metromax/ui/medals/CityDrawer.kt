package ir.metromax.ui.medals

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.history.CityCollection
import ir.metromax.history.Collections
import ir.metromax.history.LineCollection
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

/** A line's medal picture: lit when [earned], locked until then. */
@Composable
fun MedalImage(line: LineCollection, earned: Boolean, size: Dp, modifier: Modifier = Modifier) {
    val description = stringResource(
        if (earned) R.string.medal_earned_of else R.string.medal_locked_of,
        line.line.shown()
    )
    val medal = LineMedals.of(line.line.id)
    if (medal != null) {
        Image(
            painterResource(if (earned) medal.unlocked else medal.locked),
            description,
            modifier.size(size)
        )
    } else {
        Icon(
            if (earned) Icons.Default.WorkspacePremium else Icons.Default.Lock,
            description,
            modifier.size(size)
        )
    }
}

/**
 * One city as a drawer: shut it shows how many medals are held and the lit ones; open, [content]. The chosen city's
 * drawer starts open, the others shut.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CityDrawer(collections: Collections, city: CityCollection, content: @Composable () -> Unit) {
    var open by rememberSaveable(
        city.city.id,
        collections.current.id
    ) { mutableStateOf(city.city == collections.current) }
    val earned = collections.earned(city)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { open = !open }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(city.city.shown(), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(
                            R.string.medals_city_count,
                            persianDigits(earned.size),
                            persianDigits(city.lines.size)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // The medals won stay in sight with the drawer shut.
            if (!open && earned.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    earned.forEach {
                        MedalImage(
                            it,
                            true,
                            40.dp
                        )
                    }
                }
            }
            if (open) content()
        }
    }
}
