package ir.metromax.ui.history

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import ir.metromax.R
import ir.metromax.history.TravelStats
import ir.metromax.ui.components.SectionCard
import ir.metromax.data.settings.AppLocale
import ir.metromax.model.AppLanguage
import ir.metromax.schedule.DateDisplay
import ir.metromax.util.format.persianDigits
import ir.metromax.util.openSafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The year in one picture, to keep or to share. The picture is made on the phone. */
@Composable
internal fun YearCard(year: Int, stats: TravelStats, name: (Int) -> String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val top = stats.topStations.firstOrNull()
    val topName = top?.let { name(it.stationId) }
    val lines = YearPicture.Text(
        title = stringResource(
            R.string.year_title,
            if (AppLocale.current == AppLanguage.ENGLISH)
                DateDisplay.jalaliYearRange(year, AppLocale.current)
            else persianDigits(year)
        ),
        trips = persianDigits(stats.trips),
        tripsLabel = stringResource(R.string.travel_trips),
        stations = persianDigits(stats.stationVisits),
        stationsLabel = stringResource(R.string.travel_stations),
        distinct = persianDigits(stats.distinctStations),
        distinctLabel = stringResource(R.string.travel_distinct),
        time = durationText(stats.minutes),
        timeLabel = stringResource(R.string.travel_time),
        favouriteLabel = stringResource(R.string.year_favourite),
        favourite = topName,
        app = stringResource(R.string.app_name),
    )
    // A large bitmap and its fonts: drawn off the main thread.
    val picture by produceState<Bitmap?>(null, lines) {
        value = withContext(Dispatchers.Default) { YearPicture.draw(context, lines) }
    }
    val chooser = stringResource(R.string.year_share)
    SectionCard(stringResource(R.string.year_card_title)) {
        picture?.let {
            Image(
                it.asImageBitmap(), contentDescription = lines.title,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .aspectRatio(it.width.toFloat() / it.height)
            )
        }
        Button(
            enabled = picture != null,
            onClick = {
                val drawn = picture ?: return@Button
                scope.launch {
                    val file = withContext(Dispatchers.IO) { YearPicture.save(context, drawn) }
                    share(context, file, chooser)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) { Text(chooser, textAlign = TextAlign.Center) }
    }
}

private fun share(context: Context, file: File, chooser: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    context.openSafely(Intent.createChooser(send, chooser))
}
