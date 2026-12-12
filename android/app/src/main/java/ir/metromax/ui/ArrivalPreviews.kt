package ir.metromax.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import ir.metromax.R
import ir.metromax.notify.OverlayBanner
import ir.metromax.notify.Speaker

private const val SAMPLE_STATION_ID = 60

/** Shows the station banner inline without requiring permission to draw over other apps. */
@Composable
internal fun FilmArrivalPreview() {
    var show by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }) { Text(stringResource(R.string.why_film_preview)) }
    if (show) AlertDialog(
        onDismissRequest = { show = false },
        title = { Text(stringResource(R.string.why_film_preview)) },
        text = {
            val title = stringResource(R.string.why_film_example)
            AndroidView(
                factory = { OverlayBanner(it).previewView(title, null) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = {
                show = false
            }) { Text(stringResource(android.R.string.ok)) }
        },
    )
}

/** Plays one sample from the real station voice clips using the current media output. */
@Composable
internal fun AudioArrivalPreview() {
    val context = LocalContext.current
    val speaker = remember(context) { Speaker(context) }
    DisposableEffect(speaker) { onDispose { speaker.release() } }
    OutlinedButton(onClick = {
        speaker.say(
            SAMPLE_STATION_ID,
            Speaker.Phrase.NEXT,
            alarmStream = false
        )
    }) {
        Text(stringResource(R.string.why_music_preview))
    }
}
