package ir.metromax.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.ui.components.SectionCard

/** Explains each passenger benefit alongside the setting or access it depends on. */
@Composable
internal fun WhyMetroMax() {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.scene_all_cities), null,
            Modifier.fillMaxWidth().height(160.dp), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        for ((title, body) in listOf(R.string.why_sleep to R.string.why_sleep_body, R.string.why_film to R.string.why_film_body,
            R.string.why_music to R.string.why_music_body, R.string.why_city to R.string.why_city_body,
            R.string.why_guide to R.string.why_guide_body)) {
            SectionCard(stringResource(title)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val picture = when (title) {
                        R.string.why_sleep -> R.drawable.poi_hotel
                        R.string.why_film -> R.drawable.poi_media
                        R.string.why_music -> R.drawable.poi_music
                        R.string.why_city -> R.drawable.poi_tower
                        else -> R.drawable.poi_museum
                    }
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(picture), null, Modifier.size(58.dp))
                    Text(stringResource(body), Modifier.weight(1f))
                }
                val example = when (title) {
                    R.string.why_sleep -> R.string.why_sleep_example
                    R.string.why_film -> R.string.why_film_example
                    R.string.why_music -> R.string.why_music_example
                    else -> null
                }
                example?.let {
                    androidx.compose.material3.Surface(shape = androidx.compose.material3.MaterialTheme.shapes.medium,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.secondaryContainer) {
                        Text(stringResource(it), Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}
