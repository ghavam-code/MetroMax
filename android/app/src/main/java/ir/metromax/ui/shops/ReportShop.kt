package ir.metromax.ui.shops

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.shops.ShopReportKind
import ir.metromax.model.MetroNetwork
import ir.metromax.profile.Feature
import ir.metromax.profile.can
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.StationPickerField

/**
 * "Discover a shop": a shop that stands in a station but is not in the app. An admin goes and checks it;
 * once approved, the reporter earns the mission, and the owner can register it.
 */
@Composable
internal fun ReportDiscoveryCard(
    vm: CommerceViewModel,
    network: MetroNetwork,
    place: Boolean = false
) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val allowed = profile.can(Feature.MISSION_REPORT_SHOP)
    SectionCard(stringResource(if (place) R.string.report_place_title else R.string.report_title)) {
        Text(
            stringResource(if (place) R.string.report_place_text else R.string.report_text),
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { open = true },
            enabled = allowed
        ) { Text(stringResource(if (place) R.string.report_place_button else R.string.report_button)) }
        if (!allowed) Text(
            stringResource(R.string.report_locked),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (open) {
        var station by remember { mutableStateOf<Int?>(null) }
        var name by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(if (place) R.string.report_place_title else R.string.report_title)) },
            text = {
                Column {
                    StationPickerField(
                        stringResource(R.string.shops_station),
                        network,
                        station,
                        { station = it },
                        emptyText = stringResource(R.string.report_pick_station)
                    )
                    OutlinedTextField(
                        name,
                        { name = it.take(60) },
                        label = { Text(stringResource(if (place) R.string.report_place_name else R.string.shops_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        note,
                        { note = it.take(200) },
                        label = { Text(stringResource(if (place) R.string.report_place_note else R.string.report_note)) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.reportShop(
                            name,
                            station ?: return@TextButton,
                            note,
                            if (place) ShopReportKind.PLACE else ShopReportKind.SHOP
                        ); open = false; sent = true
                    },
                    enabled = name.isNotBlank() && station != null,
                ) { Text(stringResource(R.string.report_send)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    open = false
                }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
    if (sent) {
        AlertDialog(
            onDismissRequest = { sent = false },
            title = { Text(stringResource(R.string.report_sent_title)) },
            text = { Text(stringResource(R.string.report_sent_text)) },
            confirmButton = {
                TextButton(onClick = {
                    sent = false
                }) { Text(stringResource(R.string.common_ok)) }
            },
        )
    }
}
