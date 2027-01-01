package ir.metromax.ui.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.BuildConfig
import ir.metromax.R
import ir.metromax.ui.Logo
import ir.metromax.ui.components.CenteredPage
import ir.metromax.ui.intro.AccessStep
import ir.metromax.ui.intro.AccessSteps
import ir.metromax.ui.intro.AppTour
import ir.metromax.ui.intro.Body
import ir.metromax.ui.intro.Title
import ir.metromax.util.format.persianDigits

/** Open the product details directly from Why MetroMax and keep the tour optional. */
@Composable
fun AboutScreen(onEnter: () -> Unit) = AboutContent(true, onEnter)

/** Separate the final information page from the introductory tour for isolated layout tests. */
@Composable
internal fun AboutContent(showDetails: Boolean, onEnter: () -> Unit) {
    val context = LocalContext.current
    var stage by rememberSaveable { mutableIntStateOf(if (showDetails) END else TOUR) }
    var steps by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    androidx.activity.compose.BackHandler(stage == ACCESS || (stage == TOUR && showDetails) || (stage == END && !showDetails)) {
        stage = if (stage == END) TOUR else END
    }
    CenteredPage {
        when (stage) {
            TOUR -> AppTour(R.string.tour_done) { stage = END }

            ACCESS -> AccessStep(steps, index) {
                if (index + 1 < steps.size) index++ else stage = END
            }

            else -> {
                Image(
                    painterResource(R.drawable.scene_all_cities),
                    null,
                    Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .aspectRatio(2f)
                        .clip(MaterialTheme.shapes.large),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.height(16.dp))
                Logo(72)
                Spacer(Modifier.height(12.dp))
                Title(stringResource(R.string.app_name))
                Body(stringResource(R.string.about_text))
                ir.metromax.ui.OfficialSite()
                OutlinedButton(onClick = { stage = TOUR }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.about_tour))
                }
                Body(
                    stringResource(
                        R.string.about_version,
                        persianDigits(BuildConfig.VERSION_NAME)
                    )
                )
                val missing = AccessSteps.missing(context).size
                Body(
                    if (missing == 0) stringResource(R.string.about_access_all)
                    else pluralStringResource(
                        R.plurals.about_access_missing,
                        missing,
                        persianDigits(missing)
                    )
                )
                Spacer(Modifier.height(20.dp))
                if (missing > 0) Button(onClick = {
                    steps = AccessSteps.missing(context)
                    index = 0
                    stage = ACCESS
                }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.about_give_access)) }
                // Into the app (owner, Dec 2026); the tour starts again the next time «درباره ما» is opened.
                val enter = @Composable { m: Modifier ->
                    Text(
                        stringResource(R.string.about_enter_app),
                        modifier = m
                    )
                }
                if (missing > 0) OutlinedButton(
                    onClick = { stage = TOUR; onEnter() },
                    Modifier.fillMaxWidth()
                ) { enter(Modifier) }
                else Button(onClick = { stage = TOUR; onEnter() }, Modifier.fillMaxWidth()) {
                    enter(
                        Modifier
                    )
                }
            }
        }
    }
}

private const val TOUR = 0
private const val ACCESS = 1
private const val END = 2
