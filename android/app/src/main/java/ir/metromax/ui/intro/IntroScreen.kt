package ir.metromax.ui.intro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.settings.shown
import ir.metromax.model.City
import ir.metromax.ui.Logo
import ir.metromax.ui.components.CenteredPage
import ir.metromax.util.Access
import ir.metromax.util.format.persianDigits

private enum class Stage { WELCOME, CITY, TOUR, ACCESS, READY }

/**
 * The first start: a welcome, the city, a tour of the app ([AppTour], also in «درباره ما»), then every access not given
 * yet, one page each ([AccessStep]), then "ready". What is still missing is listed in the settings, which the app opens
 * on while one is missing. No page says how the app finds stations (owner's rule).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IntroScreen(
    current: City,
    onCity: (City) -> Unit,
    onDone: () -> Unit,
    auditPage: Int = 0
) {
    val context = LocalContext.current
    // auditPage: the layout audit opens a later page directly (3 = the access pages with the longest texts).
    var stage by rememberSaveable { mutableStateOf(Stage.entries[auditPage]) }
    // The accesses to ask, fixed when their pages begin (so the count "n of m" stays put).
    var steps by rememberSaveable {
        mutableStateOf(
            if (auditPage == 3) listOf(
                Access.PHONE.key,
                AccessSteps.OEM
            ) else emptyList()
        )
    }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var skipped by rememberSaveable { mutableIntStateOf(0) }

    fun startAccess() {
        steps = AccessSteps.missing(context)
        index = 0
        stage = if (steps.isEmpty()) Stage.READY else Stage.ACCESS
    }

    fun next(given: Boolean) {
        if (!given) skipped++
        if (index + 1 < steps.size) index++ else stage = Stage.READY
    }

    BackHandler(enabled = stage != Stage.WELCOME) {
        stage = when (stage) {
            Stage.CITY -> Stage.WELCOME
            Stage.TOUR -> Stage.CITY
            // Not to the previous access: if it was given meanwhile, its page would move straight on again.
            Stage.ACCESS -> Stage.TOUR
            else -> Stage.CITY
        }
    }

    Surface(color = MaterialTheme.colorScheme.surface) {
        CenteredPage {
            // The first page always shows every city's landmarks, the city page the chosen city's, the tour its own picture
            // on every page (owner, Dec 2026); the rest the logo.
            when (stage) {
                Stage.WELCOME -> Scene(R.drawable.scene_all_cities)
                Stage.CITY -> Scene(cityScene(current))
                Stage.TOUR -> {}
                else -> Logo(88)
            }
            if (stage != Stage.TOUR) Spacer(Modifier.height(24.dp))
            when (stage) {
                Stage.WELCOME -> {
                    Title(stringResource(R.string.intro_welcome_title))
                    Body(stringResource(R.string.intro_welcome_text))
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = { stage = Stage.CITY }, Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.intro_start)
                        )
                    }
                }

                Stage.CITY -> {
                    Title(stringResource(R.string.intro_city_title))
                    Spacer(Modifier.height(16.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(
                            8.dp,
                            Alignment.CenterHorizontally
                        )
                    ) {
                        City.entries.forEach { city ->
                            FilterChip(
                                selected = city == current,
                                onClick = { onCity(city) },
                                label = { Text(city.shown()) },
                                // A tick on the chosen one: the selected chip's tint alone is faint in the light theme.
                                leadingIcon = if (city == current) {
                                    {
                                        Icon(
                                            Icons.Default.Check,
                                            null,
                                            Modifier.size(FilterChipDefaults.IconSize)
                                        )
                                    }
                                } else null,
                            )
                        }
                    }
                    Body(stringResource(R.string.intro_city_hint))
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = { stage = Stage.TOUR }, Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.intro_next)
                        )
                    }
                }

                Stage.TOUR -> AppTour(R.string.tour_to_access, onFinish = ::startAccess)
                Stage.ACCESS -> AccessStep(steps, index, ::next)
                Stage.READY -> {
                    Title(stringResource(R.string.intro_ready_title))
                    Body(stringResource(R.string.intro_ready_text))
                    if (skipped > 0) Body(
                        pluralStringResource(
                            R.plurals.intro_ready_missing,
                            skipped,
                            persianDigits(skipped)
                        )
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = onDone,
                        Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.intro_enter)) }
                }
            }
        }
    }
}
