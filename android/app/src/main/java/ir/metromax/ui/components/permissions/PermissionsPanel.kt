package ir.metromax.ui.components.permissions

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import ir.metromax.tracking.RunHealth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import ir.metromax.R
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.backgroundguide.BackgroundGuideDialog
import ir.metromax.ui.components.backgroundguide.oemBackgroundText
import ir.metromax.ui.components.backgroundguide.openOemWithHint
import ir.metromax.util.Access
import ir.metromax.util.Permissions
import ir.metromax.util.openSafely

/**
 * [ok] = null: Android cannot tell (manufacturer setting) - offer the button and let the
 * user confirm with [confirm].
 */
private data class PermissionRow(
    val label: Int, val ok: Boolean?, val essential: Boolean,
    val confirm: (() -> Unit)? = null, val fix: () -> Unit,
)

/** Re-reads permission state whenever the screen resumes (e.g. back from system settings). */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    return tick
}

/**
 * @param showAll false = only render when an essential permission is missing (Live tab);
 *                true = full list with optional ones (Settings tab).
 */
@Composable
fun PermissionsPanel(
    showAll: Boolean,
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val resumeTick = rememberResumeTick()
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            tick++
            // Permanently denied: the dialog no longer appears, so send the user to app settings.
            if (result[android.Manifest.permission.ACCESS_FINE_LOCATION] == false && !Permissions.hasLocation(context)) {
                context.openSafely(Permissions.appSettingsIntent(context))
            }
        }
    val request = { launcher.launch(Permissions.locationRuntime()) }
    val turnOnLocation = rememberLocationSwitch()
    var oemGuide by remember { mutableStateOf<Intent?>(null) }
    oemGuide?.let { intent ->
        BackgroundGuideDialog(
            onOpen = { oemGuide = null; openOemWithHint(context, intent) },
            onDismiss = { oemGuide = null })
    }

    val reviewed by RunHealth.confirmed.collectAsState()
    LaunchedEffect(showAll) { if (showAll) RunHealth.restore(context) }
    val honorGuide = android.os.Build.MANUFACTURER.lowercase() in setOf("honor", "huawei")
    val rows = remember(tick, resumeTick, reviewed) {
        // One row for every Access (util/Access.kt): its label, whether it is given, and how to grant it.
        Access.entries.map { access ->
            PermissionRow(access.label, access.granted(context), access.essential) {
                when {
                    access == Access.LOCATION_SWITCH -> turnOnLocation { tick++ }
                    access.missingRuntime(context).isNotEmpty() -> launcher.launch(
                        if (access == Access.LOCATION) Permissions.locationRuntime() else access.missingRuntime(context)
                    )
                    else -> context.openSafely(access.screen(context) ?: Permissions.appSettingsIntent(context))
                }
            }
        } + listOfNotNull(Permissions.oemBackgroundIntent(context)?.let { intent ->
            // Always listed with its set-up button: Android cannot read the manufacturer's switch, so no "done" mark.
            PermissionRow(R.string.perm_oem_background, null, false,
                confirm = if (reviewed) null else ({ RunHealth.confirm(context) })) {
                if (honorGuide) oemGuide = intent else context.openSafely(intent)
            }
        })
    }
    // An access that is given leaves the list (and returns if it is taken back); the manufacturer's
    // background screen always stays, since Android cannot tell whether it is set.
    val available =
        (if (showAll) rows else rows.filter { it.essential }).filter { it.ok != true || it.confirm != null }
    if (available.isEmpty()) return
    var help by remember { mutableStateOf(false) }
    val fixes = setOf(R.string.perm_battery, R.string.perm_oem_background)
    val visible = available.filter { it.label !in fixes || help }

    SectionCard(stringResource(R.string.perm_title)) {
        Text(stringResource(R.string.perm_explain), style = MaterialTheme.typography.bodySmall)
        if (available.any { it.label in fixes }) {
            TextButton(onClick = { help = !help }) {
                Text(stringResource(R.string.perm_troubleshooting))
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            visible.forEach { row ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        when (row.ok) {
                            true -> Icons.Default.CheckCircle
                            false -> if (row.essential) Icons.Default.ErrorOutline else Icons.Default.Info
                            null -> Icons.Default.Info
                        },
                        null,
                        tint = when (row.ok) {
                            true -> MaterialTheme.colorScheme.primary
                            false -> if (row.essential) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                            null -> MaterialTheme.colorScheme.tertiary
                        },
                    )
                    if (row.label == R.string.perm_oem_background) Text(
                        when {
                            reviewed -> androidx.compose.ui.text.AnnotatedString(stringResource(R.string.health_manual))
                            honorGuide -> oemBackgroundText()
                            else -> androidx.compose.ui.text.AnnotatedString(stringResource(R.string.perm_oem_background))
                        },
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    else Text(
                        stringResource(row.label),
                        Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    when (row.ok) {
                        false -> TextButton(onClick = row.fix) { Text(stringResource(R.string.perm_fix)) }
                        null -> Column {
                            TextButton(onClick = row.fix) { Text(stringResource(R.string.perm_setup)) }
                            row.confirm?.let { TextButton(onClick = it) { Text(stringResource(R.string.perm_done)) } }
                        }

                        true -> Unit
                    }
                }
            }
        }
        if (Permissions.isBackgroundRestricted(context)) {
            Text(
                stringResource(R.string.perm_background_restricted),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        if (!showAll) {
            Button(onClick = request, modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)) {
                Text(stringResource(R.string.perm_grant))
            }
        }
    }
}

