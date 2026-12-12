package ir.metromax.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import kotlinx.coroutines.delay

private const val DISPLAY_MS = 1_000L

/** Shows the city artwork on a fresh main launch without delaying the independent alarm activity. */
@Composable
internal fun OpeningScreen(onFinished: () -> Unit) {
    val finished by rememberUpdatedState(onFinished)
    LaunchedEffect(Unit) { delay(DISPLAY_MS); finished() }
    Surface(Modifier
        .fillMaxSize()
        .testTag("opening_artwork")) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painterResource(R.drawable.scene_all_cities),
                null,
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f)
            )
            Logo(56)
            Text(
                stringResource(R.string.oem_app_name),
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                stringResource(R.string.opening_cities),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}
