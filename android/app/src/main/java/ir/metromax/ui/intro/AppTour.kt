package ir.metromax.ui.intro

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Museum
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.City
import ir.metromax.ui.components.ActionRow
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.util.format.persianDigits

/** One page of the tour: what a part of the app gives the person (never how stations are found: owner's rule). */
internal data class TourPage(
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val body: Int,
    @DrawableRes val scene: Int
)

/** A city's landmarks without the train (the owner's pictures: tools/tour_scenes_build.py), 2:1 with round corners. */
@Composable
internal fun Scene(@DrawableRes picture: Int, modifier: Modifier = Modifier) {
    Image(
        painterResource(picture),
        null,
        modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .aspectRatio(2f)
            .clip(MaterialTheme.shapes.large),
        contentScale = ContentScale.Crop
    )
}

/** The city page's picture: a landmark of the chosen city (the tour uses the others, so none repeats). */
internal fun cityScene(city: City): Int = when (city) {
    City.TEHRAN -> R.drawable.scene_tehran_azadi
    City.MASHHAD -> R.drawable.scene_mashhad_shrine
    City.ISFAHAN -> R.drawable.scene_isfahan_siosepol
    City.SHIRAZ -> R.drawable.scene_shiraz_hafezieh
    City.TABRIZ -> R.drawable.scene_tabriz_elgoli
}

/** The app in a few pages (owner, Dec 2026): shown at the first start and again in «درباره ما». */
internal val TourPages = listOf(
    TourPage(
        Icons.Default.DirectionsSubway,
        R.string.tour_ride_title,
        R.string.tour_ride_text,
        R.drawable.scene_all_cities
    ),
    TourPage(
        Icons.Default.AltRoute,
        R.string.tour_route_title,
        R.string.tour_route_text,
        R.drawable.scene_karaj_bridge
    ),
    TourPage(
        Icons.Default.Map,
        R.string.tour_map_title,
        R.string.tour_map_text,
        R.drawable.scene_hashtgerd_mehestan
    ),
    TourPage(
        Icons.Default.Museum,
        R.string.tour_guide_title,
        R.string.tour_guide_text,
        R.drawable.scene_isfahan_naqsh
    ),
    TourPage(
        Icons.Default.Storefront,
        R.string.tour_shops_title,
        R.string.tour_shops_text,
        R.drawable.scene_tabriz_kabud
    ),
    TourPage(
        Icons.Default.Forum,
        R.string.tour_chat_title,
        R.string.tour_chat_text,
        R.drawable.scene_shiraz_arg
    ),
    TourPage(
        Icons.Default.EmojiEvents,
        R.string.tour_medals_title,
        R.string.tour_medals_text,
        R.drawable.scene_mashhad_koohsangi
    ),
    TourPage(
        Icons.Default.CardGiftcard,
        R.string.tour_pro_title,
        R.string.tour_pro_text,
        R.drawable.scene_tehran_tabiat
    ),
)

/**
 * The tour, one page at a time with "previous / next" (and a way to skip it); [onFinish] after the last page or the
 * skip. Still pages only: nothing moves by itself (the app stays light).
 */
@Composable
internal fun AppTour(@StringRes finishLabel: Int, onFinish: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    androidx.activity.compose.BackHandler(page > 0) { page-- }
    val p = TourPages[page]
    val last = page == TourPages.lastIndex
    // A city's landmarks (the disc keeps its size at any font: grown, it covered the picture) (the owner's pictures, without the train), the part's icon on its lower edge.
    Box(Modifier
        .widthIn(max = 520.dp)
        .fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        Scene(p.scene, Modifier.padding(bottom = 26.dp))
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(MetroYellow),
            contentAlignment = Alignment.Center,
        ) { Icon(p.icon, null, tint = BoardInk, modifier = Modifier.size(30.dp)) }
    }
    Spacer(Modifier.height(14.dp))
    Title(stringResource(p.title))
    Body(stringResource(p.body))
    Spacer(Modifier.height(20.dp))
    val position = stringResource(
        R.string.tour_position,
        persianDigits(page + 1),
        persianDigits(TourPages.size)
    )
    Row(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = position },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        TourPages.indices.forEach { i ->
            Box(
                Modifier
                    .size(if (i == page) 10.dp else 7.dp)
                    .clip(CircleShape)
                    .background(if (i == page) MetroYellow else MaterialTheme.colorScheme.outlineVariant)
            )
        }
    }
    Spacer(Modifier.height(20.dp))
    ActionRow(
        { m ->
            OutlinedButton(
                onClick = { page-- },
                m,
                enabled = page > 0
            ) { Text(stringResource(R.string.tour_previous)) }
        },
        { m ->
            Button(
                onClick = { if (last) onFinish() else page++ },
                m
            ) { Text(stringResource(if (last) finishLabel else R.string.intro_next)) }
        },
    )
    if (!last) TextButton(onClick = onFinish) { Text(stringResource(R.string.tour_skip)) }
}
