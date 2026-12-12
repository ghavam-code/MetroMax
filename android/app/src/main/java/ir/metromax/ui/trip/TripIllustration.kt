package ir.metromax.ui.trip

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.ui.theme.LocalBoard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val BANNER_RATIO = 3f

/** Reserve the artwork's space while decoding off the UI thread so the trip fields stay still. */
@Composable
internal fun TripIllustration() {
    val resources = LocalResources.current
    val picture = if (LocalBoard.current.dark) R.drawable.trip_night else R.drawable.trip_day
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 160.dp)
            .aspectRatio(BANNER_RATIO)
            .clip(MaterialTheme.shapes.medium)
    ) {
        key(picture) {
            val artwork by produceState<ImageBitmap?>(null, resources) {
                value = withContext(Dispatchers.IO) {
                    BitmapFactory.decodeResource(resources, picture)?.asImageBitmap()
                        ?: run {
                            android.util.Log.w("TripIllustration", "Cannot decode trip artwork")
                            null
                        }
                }
            }
            artwork?.let {
                Image(
                    it,
                    null,
                    Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }
    }
}
