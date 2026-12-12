package ir.metromax.ui.intro

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.ui.components.ActionRow
import ir.metromax.ui.components.backgroundguide.BackgroundGuideAnimation
import ir.metromax.ui.components.backgroundguide.oemBackgroundText
import ir.metromax.ui.components.backgroundguide.openOemWithHint
import ir.metromax.ui.components.permissions.rememberLocationSwitch
import ir.metromax.ui.components.permissions.rememberResumeTick
import ir.metromax.util.Access
import ir.metromax.util.Permissions
import ir.metromax.util.format.persianDigits
import ir.metromax.util.openSafely

/**
 * The accesses still missing, one page each (shared by the first start and «درباره ما»): a page moves on by itself once
 * its access is given, can be left for later, except the manufacturer's background screen, which waits for "done".
 * No page says how the app finds stations (owner's rule).
 */
internal object AccessSteps {
    /** The manufacturer's background screen: not an [Access] (Android cannot read it), asked last. */
    const val OEM = "oem"

    /** The steps to ask now: every access not given, then the manufacturer's screen when the phone has one. */
    fun missing(context: Context): List<String> =
        Access.entries.filter { !it.granted(context) }.map { it.key } +
                listOfNotNull(OEM.takeIf { Permissions.oemBackgroundIntent(context) != null })
}

/** One step of [steps] ("n of m" above it); [onNext] with whether it was given. */
@Composable
internal fun AccessStep(steps: List<String>, index: Int, onNext: (given: Boolean) -> Unit) {
    val key = steps.getOrNull(index)
    Text(
        stringResource(R.string.intro_step, persianDigits(index + 1), persianDigits(steps.size)),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary
    )
    Spacer(Modifier.height(8.dp))
    if (key == AccessSteps.OEM) OemPage(onDone = { onNext(true) })
    else Access.entries.firstOrNull { it.key == key }?.let { access ->
        AccessPage(access, onGiven = { onNext(true) }, onLater = { onNext(false) })
    }
}

/** One access: why it is needed and one button that gives it; moves on by itself once it is given. */
@Composable
private fun AccessPage(access: Access, onGiven: () -> Unit, onLater: () -> Unit) {
    val context = LocalContext.current
    var tick by remember(access) { mutableIntStateOf(0) }
    val resumeTick = rememberResumeTick()
    var refused by remember(access) { mutableIntStateOf(0) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            tick++
            // Refused twice: Android no longer shows its dialog, so its own app page is where it is given.
            if (result.values.any { !it } && ++refused >= 2) context.openSafely(
                Permissions.appSettingsIntent(
                    context
                )
            )
        }
    val turnOnLocation = rememberLocationSwitch()
    LaunchedEffect(access, tick, resumeTick) { if (access.granted(context)) onGiven() }
    // Location off: straight to the system's own one-tap dialog, no explanation of ours first.
    LaunchedEffect(access) { if (access == Access.LOCATION_SWITCH && !access.granted(context)) turnOnLocation { tick++ } }

    val runtime = access.missingRuntime(context).isNotEmpty()
    Title(stringResource(access.label))
    if (access.essential) Body(stringResource(R.string.intro_access_context))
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
                Text(
                    stringResource(
                        when {
                            access == Access.LOCATION_SWITCH -> R.string.intro_turn_on
                            runtime -> R.string.intro_allow
                            else -> R.string.intro_open
                        }
                    )
                )
            }
        },
        { m ->
            OutlinedButton(
                onClick = onLater,
                m
            ) { Text(stringResource(R.string.intro_later)) }
        },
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
    Text(
        oemBackgroundText(),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding8()
    )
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
        { m ->
            OutlinedButton(
                onClick = onDone,
                m,
                enabled = opened
            ) { Text(stringResource(R.string.perm_done)) }
        },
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
internal fun Title(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
internal fun Body(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding8()
    )
}

internal fun Modifier.padding8() = this.then(Modifier.padding(top = 8.dp))
