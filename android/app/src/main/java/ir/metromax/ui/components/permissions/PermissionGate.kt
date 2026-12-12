package ir.metromax.ui.components.permissions

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import ir.metromax.R
import ir.metromax.util.Access
import ir.metromax.util.PermissionOffers
import ir.metromax.util.Permissions
import ir.metromax.util.openSafely

/** What the user is about to do; decides which accesses are asked for, right then. */
enum class PermissionNeed {
    /** Station tracking or data collection. */
    TRACKING,

    /** A trip with a destination alarm. */
    TRIP,

    /** "My location" as a trip's origin: only the position. */
    LOCATION,
}

private sealed interface Step {
    val title: Int
    val reason: Int

    /** Asking again is pointless when declined (a one-time offer). */
    val required: Boolean

    data class Runtime(
        val permissions: Array<String>,
        override val reason: Int,
        val key: String,
        override val required: Boolean,
    ) : Step {
        override val title = R.string.gate_title
    }

    data class System(
        override val reason: Int,
        override val required: Boolean,
        val key: String,
        val open: (Context) -> Intent,
    ) : Step {
        override val title = R.string.gate_title
    }

    /** The runtime permission was refused: only the phone's settings can still grant it. */
    data object Refused : Step {
        override val title = R.string.gate_title
        override val reason = R.string.gate_reason_refused
        override val required = true
    }
}

/**
 * Asks for an access at the moment it is needed, with a plain sentence on what it is for -
 * not all of them when the app opens. Returns `ask(need) { ... }`: runs the block at once when
 * everything is in place, else walks the missing steps first (each in a dialog of its own;
 * optional ones are offered once and never again).
 */
@Composable
fun rememberPermissionGate(onLocationOff: () -> Unit = {}): (PermissionNeed, () -> Unit) -> Unit {
    val context = LocalContext.current
    val offers = remember { PermissionOffers(context) }
    var need by remember { mutableStateOf(PermissionNeed.TRACKING) }
    var action by remember { mutableStateOf<(() -> Unit)?>(null) }
    var step by remember { mutableStateOf<Step?>(null) }
    var waitingForSettings by remember { mutableStateOf(false) }

    fun missing(): Step? = missingSteps(context, need, offers::wasOffered).firstOrNull()
    val turnOnLocation = rememberLocationSwitch()
    fun advance() {
        val next = missing()
        // The location switch: straight to the system's own one-tap dialog, no explanation of ours first; the
        // action goes on as soon as it is on (no second tap). Turned down: nothing happens, nothing loops.
        if (next is Step.System && next.key == "switch") {
            step = null
            turnOnLocation { on ->
                if (on) advance() else {
                    action = null; onLocationOff()
                }
            }
            return
        }
        step = next
        if (next == null) {
            action?.invoke(); action = null
        }
    }

    fun cancel() {
        step = null; action = null
    }

    var askedLocation by remember { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (askedLocation && !Permissions.hasLocation(context)) {
                askedLocation = false; step = Step.Refused
            } else advance()
        }
    // Back from a system screen: look again at what is still missing.
    LifecycleResumeEffect(Unit) {
        if (waitingForSettings) {
            waitingForSettings = false; advance()
        }
        onPauseOrDispose { }
    }

    step?.let { current ->
        AlertDialog(
            onDismissRequest = {
                if (current.required) cancel() else {
                    markOffered(offers, current); advance()
                }
            },
            title = { Text(stringResource(current.title)) },
            text = { Text(stringResource(current.reason)) },
            confirmButton = {
                TextButton(onClick = {
                    markOffered(offers, current)
                    when (current) {
                        is Step.Runtime -> {
                            step = null; askedLocation = current.key == "location"; launcher.launch(
                                current.permissions
                            )
                        }

                        is Step.System -> {
                            waitingForSettings = true; step = null
                            context.openSafely(current.open(context))
                        }

                        Step.Refused -> {
                            waitingForSettings = true; step =
                                null; context.openSafely(Permissions.appSettingsIntent(context))
                        }
                    }
                }) { Text(stringResource(if (current === Step.Refused) R.string.gate_settings else R.string.gate_continue)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    if (current.required) cancel() else {
                        markOffered(offers, current); advance()
                    }
                }) {
                    Text(stringResource(R.string.gate_later))
                }
            },
        )
    }

    return { wanted, then ->
        need = wanted
        action = then
        advance()
    }
}

private fun markOffered(offers: PermissionOffers, step: Step) {
    when {
        step is Step.System && !step.required -> offers.markOffered(step.key)
        step is Step.Runtime && !step.required -> offers.markOffered(step.key)
    }
}

/**
 * The accesses still missing for [need], in the order they are asked. What each is and how it is granted comes
 * from [Access]; this only says which are asked for what, with what reason, and which are mandatory.
 */
private fun missingSteps(
    context: Context,
    need: PermissionNeed,
    offered: (String) -> Boolean
): List<Step> = buildList {
    val trip = need != PermissionNeed.LOCATION
    fun runtime(access: Access, reason: Int, required: Boolean) {
        val missing = access.missingRuntime(context)
        if (missing.isEmpty()) return
        if (!required && offered(access.key)) return
        add(Step.Runtime(missing, reason, access.key, required))
    }

    fun screen(access: Access, reason: Int, required: Boolean) {
        if (access.granted(context)) return
        if (!required && offered(access.key)) return
        add(Step.System(reason, required, access.key) { c ->
            access.screen(c) ?: Permissions.appSettingsIntent(c)
        })
    }
    if (need == PermissionNeed.TRIP) screen(
        Access.LOCATION_SWITCH,
        R.string.gate_reason_switch,
        required = true
    )
    runtime(
        Access.LOCATION,
        if (need == PermissionNeed.LOCATION) R.string.gate_reason_location else R.string.gate_reason_position,
        required = true
    )
    if (trip) {
        runtime(Access.PHONE, R.string.gate_reason_phone, required = false)
        runtime(Access.NOTIFICATIONS, R.string.gate_reason_notifications, required = false)
    }
    if (need != PermissionNeed.TRIP) screen(
        Access.LOCATION_SWITCH,
        R.string.gate_reason_switch,
        required = true
    )
    if (!trip) return@buildList
    if (need == PermissionNeed.TRIP) screen(
        Access.FULL_SCREEN,
        R.string.gate_reason_alarm,
        required = false
    )
    screen(Access.OVERLAY, R.string.gate_reason_overlay, required = false)
    screen(Access.BATTERY, R.string.gate_reason_battery, required = false)
    // The manufacturer's background screen is not asked for here (it would pull the trip and live screens into
    // settings): it is only in the settings list, which the user opens on purpose.
}

