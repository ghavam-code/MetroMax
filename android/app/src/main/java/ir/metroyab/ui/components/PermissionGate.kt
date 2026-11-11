package ir.metroyab.ui.components

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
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
import ir.metroyab.R
import ir.metroyab.util.Permissions
import android.Manifest
import android.content.SharedPreferences
import android.os.Build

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
        val permissions: Array<String>, override val reason: Int, val key: String, override val required: Boolean,
    ) : Step {
        override val title = R.string.gate_title
    }

    data class System(
        override val reason: Int, override val required: Boolean, val key: String, val open: (Context) -> Intent,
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
fun rememberPermissionGate(): (PermissionNeed, () -> Unit) -> Unit {
    val context = LocalContext.current
    val asked = remember { context.getSharedPreferences("permission_offers", Context.MODE_PRIVATE) }
    var need by remember { mutableStateOf(PermissionNeed.TRACKING) }
    var action by remember { mutableStateOf<(() -> Unit)?>(null) }
    var step by remember { mutableStateOf<Step?>(null) }
    var waitingForSettings by remember { mutableStateOf(false) }

    fun missing(): Step? = missingSteps(context, need, asked::getBoolean).firstOrNull()
    fun advance() {
        val next = missing()
        step = next
        if (next == null) { action?.invoke(); action = null }
    }
    fun cancel() { step = null; action = null }

    var askedLocation by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (askedLocation && !Permissions.hasLocation(context)) { askedLocation = false; step = Step.Refused } else advance()
    }
    // Back from a system screen: look again at what is still missing.
    LifecycleResumeEffect(Unit) {
        if (waitingForSettings) { waitingForSettings = false; advance() }
        onPauseOrDispose { }
    }

    step?.let { current ->
        AlertDialog(
            onDismissRequest = { if (current.required) cancel() else { markOffered(asked, current); advance() } },
            title = { Text(stringResource(current.title)) },
            text = { Text(stringResource(current.reason)) },
            confirmButton = {
                TextButton(onClick = {
                    markOffered(asked, current)
                    when (current) {
                        is Step.Runtime -> { step = null; askedLocation = current.key == "location"; launcher.launch(current.permissions) }
                        is Step.System -> { waitingForSettings = true; step = null; context.open(current.open(context)) }
                        Step.Refused -> { waitingForSettings = true; step = null; context.open(Permissions.appSettingsIntent(context)) }
                    }
                }) { Text(stringResource(if (current === Step.Refused) R.string.gate_settings else R.string.gate_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { if (current.required) cancel() else { markOffered(asked, current); advance() } }) {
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

private fun markOffered(prefs: SharedPreferences, step: Step) {
    when {
        step is Step.System && !step.required -> prefs.edit().putBoolean(step.key, true).apply()
        step is Step.Runtime && !step.required -> prefs.edit().putBoolean(step.key, true).apply()
    }
}

/** The accesses still missing for [need], in the order they are asked. */
private fun missingSteps(context: Context, need: PermissionNeed, offered: (String, Boolean) -> Boolean): List<Step> = buildList {
    fun missingOf(vararg permissions: String) = permissions.filter { !Permissions.granted(context, it) }.toTypedArray()
    val position = missingOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    if (position.isNotEmpty()) {
        add(Step.Runtime(position, if (need == PermissionNeed.LOCATION) R.string.gate_reason_location else R.string.gate_reason_position, "location", true))
    }
    if (need != PermissionNeed.LOCATION) {
        val phone = missingOf(Manifest.permission.READ_PHONE_STATE)
        if (phone.isNotEmpty() && !offered("phone", false)) add(Step.Runtime(phone, R.string.gate_reason_phone, "phone", false))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notes = missingOf(Manifest.permission.POST_NOTIFICATIONS)
            if (notes.isNotEmpty() && !offered("notifications", false)) add(Step.Runtime(notes, R.string.gate_reason_notifications, "notifications", false))
        }
    }
    if (!Permissions.isLocationEnabled(context)) {
        add(Step.System(R.string.gate_reason_switch, required = true, key = "switch") { Permissions.locationSettingsIntent() })
    }
    if (need == PermissionNeed.LOCATION) return@buildList
    if (need == PermissionNeed.TRIP && !Permissions.canUseFullScreenIntent(context) && !offered("full_screen", false)) {
        add(Step.System(R.string.gate_reason_alarm, required = false, key = "full_screen", open = Permissions::fullScreenIntentSettings))
    }
    if (!Permissions.canDrawOverlays(context) && !offered("overlay", false)) {
        add(Step.System(R.string.gate_reason_overlay, required = false, key = "overlay", open = Permissions::overlayIntent))
    }
    val oem = Permissions.oemBackgroundIntent(context)
    if (!Permissions.isIgnoringBatteryOptimizations(context) && !offered("battery", false)) {
        add(Step.System(R.string.gate_reason_battery, required = false, key = "battery", open = Permissions::batteryOptimizationIntent))
    }
    if (oem != null && !offered("oem", false)) {
        add(Step.System(R.string.gate_reason_oem, required = false, key = "oem", open = { oem }))
    }
}

private fun Context.open(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
