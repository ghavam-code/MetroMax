package ir.metromax.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.MetroYellow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R

/** Explains each passenger benefit alongside the setting or access it depends on. */
@Composable
internal fun WhyMetroMax(onAbout: () -> Unit) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(192.dp).clip(MaterialTheme.shapes.extraLarge)) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(R.drawable.scene_all_cities), null,
                Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop
            )
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                listOf(Color.Transparent, BoardBg.copy(alpha = 0.96f)))))
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.why_title), Modifier.weight(1f),
                    color = Color.White, style = MaterialTheme.typography.titleLarge)
                Button(onClick = onAbout, colors = ButtonDefaults.buttonColors(
                    containerColor = MetroYellow, contentColor = BoardBg)) {
                    Icon(Icons.Default.Info, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.tab_about))
                }
            }
        }
        for ((title, body, icon) in listOf(
            Triple(R.string.why_sleep, R.string.why_sleep_body, Icons.Default.Alarm),
            Triple(R.string.why_film, R.string.why_film_body, Icons.Default.Movie),
            Triple(R.string.why_music, R.string.why_music_body, Icons.Default.Headphones),
            Triple(R.string.why_city, R.string.why_city_body, Icons.Default.LocationCity),
            Triple(R.string.why_guide, R.string.why_guide_body, Icons.Default.Explore)
        )) {
            Surface(shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, Modifier.background(MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.shapes.medium).padding(10.dp).size(24.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                    }
                    Text(stringResource(body), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium)
                    when (title) {
                        R.string.why_sleep -> AlarmPreviewButton()
                        R.string.why_film -> FilmArrivalPreview()
                        R.string.why_music -> AudioArrivalPreview()
                    }
                }
            }
        }
    }
}
