package ir.metromax.ui.intro

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.City
import ir.metromax.ui.Logo
import ir.metromax.ui.components.ActionRow
import ir.metromax.ui.components.CenteredPage
import ir.metromax.ui.components.backgroundguide.BackgroundGuideAnimation
import ir.metromax.ui.components.backgroundguide.oemBackgroundText
import ir.metromax.ui.components.backgroundguide.openOemWithHint
import ir.metromax.ui.components.permissions.rememberLocationSwitch
import ir.metromax.ui.components.permissions.rememberResumeTick
import ir.metromax.util.Access
import ir.metromax.util.Permissions
import ir.metromax.util.format.persianDigits
import ir.metromax.util.openSafely

private enum class Stage { WELCOME, CITY, ACCESS, READY }

/** The manufacturer's background screen: not an [Access] (Android cannot read it), asked last. */
private const val OEM = "oem"

/**
 * The first start: a welcome, the city, then every access not given yet, one page each (given ones are
 * skipped and a page moves on by itself once its access is given), then "ready". Every access page can be left for
 * later (what is still missing is listed in the settings, which the app opens on while one is missing), except the
 * manufacturer's background screen, which waits for "done". No page says how the app finds stations (owner's rule).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IntroScreen(current: City, onCity: (City) -> Unit, onDone: () -> Unit, auditPage: Int = 0) {
    val context = LocalContext.current
    // auditPage: the layout audit opens a later page directly (2 = the access pages with the longest texts).
    var stage by rememberSaveable { mutableStateOf(Stage.entries[auditPage]) }
    // The accesses to ask, fixed when their pages begin (so the count "n of m" stays put).
    var steps by rememberSaveable { mutableStateOf(if (auditPage == 2) listOf(Access.PHONE.key, OEM) else emptyList()) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var skipped by rememberSaveable { mutableIntStateOf(0) }

    fun startAccess() {
        steps = Access.entries.filter { !it.granted(context) }.map { it.key } +
            listOfNotNull(OEM.takeIf { Permissions.oemBackgroundIntent(context) != null })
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
            // Not to the previous access: if it was given meanwhile, its page would move straight on again.
            Stage.ACCESS -> Stage.CITY
            else -> Stage.CITY
        }
    }

    Surface(color = MaterialTheme.colorScheme.surface) {
        CenteredPage {
            Logo(88)
            Spacer(Modifier.height(24.dp))
            when (stage) {
                Stage.WELCOME -> {
                    Title(stringResource(R.string.intro_welcome_title))
                    Body(stringResource(R.string.intro_welcome_text))
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = { stage = Stage.CITY }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.intro_start)) }
                }
                Stage.CITY -> {
                    Title(stringResource(R.string.intro_city_title))
                    Spacer(Modifier.height(16.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        City.entries.forEach { city ->
                            FilterChip(
                                selected = city == current, onClick = { onCity(city) }, label = { Text(city.nameFa) },
                                // A tick on the chosen one: the selected chip's tint alone is faint in the light theme.
                                leadingIcon = if (city == current) { { Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) } } else null,
                            )
                        }
                    }
                    Body(stringResource(R.string.intro_city_hint))
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = ::startAccess, Modifier.fillMaxWidth()) { Text(stringResource(R.string.intro_next)) }
                }
                Stage.ACCESS -> {
                    val key = steps.getOrNull(index)
                    Text(stringResource(R.string.intro_step, persianDigits(index + 1), persianDigits(steps.size)),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    if (key == OEM) OemPage(onDone = { next(true) })
                    else Access.entries.firstOrNull { it.key == key }?.let { access ->
                        AccessPage(access, onGiven = { next(true) }, onLater = { next(false) })
                    }
                }
                Stage.READY -> {
                    Title(stringResource(R.string.intro_ready_title))
                    Body(stringResource(R.string.intro_ready_text))
                    if (skipped > 0) Body(stringResource(R.string.intro_ready_missing, persianDigits(skipped)))
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = onDone, Modifier.fillMaxWidth()) { Text(stringResource(R.string.intro_enter)) }
                }
            }
        }
    }
}

/** One access: why it is needed and one button that gives it; moves on by itself once it is given. */
@Composable
private fun AccessPage(access: Access, onGiven: () -> Unit, onLater: () -> Unit) {
    val context = LocalContext.current
    var tick by remember(access) { mutableIntStateOf(0) }
    val resumeTick = rememberResumeTick()
    var refused by remember(access) { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        tick++
        // Refused twice: Android no longer shows its dialog, so its own app page is where it is given.
        if (result.values.any { !it } && ++refused >= 2) context.openSafely(Permissions.appSettingsIntent(context))
    }
    val turnOnLocation = rememberLocationSwitch()
    LaunchedEffect(access, tick, resumeTick) { if (access.granted(context)) onGiven() }
    // Location off: straight to the system's own one-tap dialog, no explanation of ours first.
    LaunchedEffect(access) { if (access == Access.LOCATION_SWITCH && !access.granted(context)) turnOnLocation { tick++ } }

    val runtime = access.missingRuntime(context).isNotEmpty()
    Title(stringResource(access.label))
    why(access)?.let { Body(stringResource(it)) }
    Spacer(Modifier.height(24.dp))
    ActionRow(
        { m ->
            Button(onClick = {
                when {
                    access == Access.LOCATION_SWITCH -> turnOnLocation { tick++ }
                    runtime -> launcher.launch(access.missingRuntime(context))
                    // Neither a dialog nor a screen grants it on this Android: nothing to ask, move on.
                    else -> access.screen(context)?.let(context::openSafely) ?: onGiven()
                }
            }, m) {
                Text(stringResource(when {
                    access == Access.LOCATION_SWITCH -> R.string.intro_turn_on
                    runtime -> R.string.intro_allow
                    else -> R.string.intro_open
                }))
            }
        },
        { m -> OutlinedButton(onClick = onLater, m) { Text(stringResource(R.string.intro_later)) } },
    )
}

/**
 * The manufacturer's background screen. Android cannot tell whether it is set, so the guide plays right on the page
 * and the app opens only after the person says it is done (owner: this one matters, no "later").
 */
@Composable
private fun OemPage(onDone: () -> Unit) {
    val context = LocalContext.current
    var opened by rememberSaveable { mutableStateOf(false) }
    var replay by remember { mutableIntStateOf(0) }
    Title(stringResource(R.string.intro_oem_title))
    Body(stringResource(R.string.intro_oem_important))
    Text(oemBackgroundText(), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding8())
    Spacer(Modifier.height(16.dp))
    BackgroundGuideAnimation(replay)
    TextButton(onClick = { replay++ }) { Text(stringResource(R.string.oem_guide_replay)) }
    Spacer(Modifier.height(8.dp))
    ActionRow(
        { m ->
            Button(onClick = {
                opened = true
                Permissions.oemBackgroundIntent(context)?.let { openOemWithHint(context, it) }
            }, m) { Text(stringResource(R.string.intro_open)) }
        },
        { m -> OutlinedButton(onClick = onDone, m, enabled = opened) { Text(stringResource(R.string.perm_done)) } },
    )
}

/** A line under the title, only where it says what the person gets; never why the app needs it to find stations. */
private fun why(access: Access): Int? = when (access) {
    Access.LOCATION, Access.LOCATION_SWITCH, Access.PHONE -> null
    Access.NOTIFICATIONS -> R.string.intro_why_notifications
    Access.FULL_SCREEN -> R.string.intro_why_full_screen
    Access.OVERLAY -> R.string.intro_why_overlay
    Access.BATTERY -> R.string.intro_why_battery
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding8())
}

private fun Modifier.padding8() = this.then(Modifier.padding(top = 8.dp))
