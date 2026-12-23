package ir.metromax.ui.shops

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.shops.ShopStatus
import ir.metromax.data.shops.VendorEntity
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.LineBadge
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.StationSearchDialog
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.persianDigits
import ir.metromax.wallet.UserCode
import ir.metromax.data.settings.shown

/**
 * Street vendors in trains and stations. Each is a person with their own wallet code:
 * buying from them needs no bank card, just the code and the wallet. Registering is done
 * in the profile.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VendorsList(
    vm: CommerceViewModel,
    network: MetroNetwork,
    city: ir.metromax.model.City,
    lineId: String?,
    query: String,
    onPay: (String) -> Unit
) {
    var line by rememberSaveable(lineId) { mutableStateOf(lineId) }
    val vendors by remember(line, city) { vm.vendors(line, city) }.collectAsStateWithLifecycle(
        emptyList()
    )
    val me = vm.deviceIdOrEmpty()
    val q = query.trim()
    val shown = if (q.isEmpty()) vendors else vendors.filter {
        it.name.contains(
            q,
            true
        ) || it.ownerName.contains(q, true) || it.sells.contains(q, true)
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = line == null,
                        onClick = { line = null },
                        label = { Text(stringResource(R.string.vendors_all_lines)) })
                }
                items(network.lines) { l ->
                    FilterChip(
                        selected = line == l.id,
                        onClick = { line = l.id },
                        label = { Text(l.shown()) },
                        leadingIcon = {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .background(lineColor(l.color), RoundedCornerShape(5.dp))
                            )
                        })
                }
            }
        }
        item { Banner(stringResource(R.string.vendors_intro)) }
        if (shown.isEmpty()) item { SectionCard { Text(stringResource(if (q.isEmpty()) R.string.vendors_empty else R.string.shops_no_match)) } }
        items(shown, key = { it.id }) { v ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) { Image(painterResource(R.drawable.wl_vendor), null, Modifier.size(40.dp)) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        SellerTitle(v.name, v.ownerName, v.ownerVerified, v.removed)
                        Text(v.sells, style = MaterialTheme.typography.bodyMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            v.lineIds.mapNotNull { network.lineById[it] }
                                .forEach { LineBadge(it, 20) }
                            v.stationIds.mapNotNull { network.stationById[it]?.shown() }.forEach {
                                Text(
                                    it, style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (v.area.isNotBlank()) Text(
                            v.area,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            stringResource(
                                R.string.vendors_code,
                                persianDigits(UserCode.pretty(v.ownerCode))
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        NotPayableTag(v.active, v.removed)
                        DiscountBadge(v.walletDiscount)
                        if (v.ownerDevice == me && v.status != ShopStatus.APPROVED) {
                            Text(
                                stringResource(if (v.status == ShopStatus.REJECTED) R.string.shops_status_rejected else R.string.shops_status_pending),
                                color = Color(0xFFF9A825),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Button(
                        onClick = { onPay(v.ownerCode) }, enabled = v.payable,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MetroYellow,
                            contentColor = BoardInk
                        )
                    ) { Text(stringResource(R.string.wallet_pay)) }
                }
            }
        }
    }
}

/**
 * Registering or editing a stall: what they sell, the lines they work on (any number; none
 * = all lines) and up to [VendorEntity.MAX_STATIONS] stations where they have a fixed spot.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VendorForm(
    network: MetroNetwork,
    city: ir.metromax.model.City,
    initial: VendorEntity,
    onDismiss: () -> Unit,
    onSave: (VendorEntity) -> Unit
) {
    var v by remember { mutableStateOf(initial) }
    var lines by remember {
        mutableStateOf(initial.lineIds.filter { it in network.lineById }.toSet())
    }
    var stations by remember { mutableStateOf(initial.stationIds.filter { it in network.stationById }) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.id == 0L) R.string.vendors_register else R.string.vendors_edit)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CommerceCityField(city)
                OutlinedTextField(
                    v.name,
                    { v = v.copy(name = it.take(40)) },
                    label = { Text(stringResource(R.string.vendors_name)) },
                    singleLine = true
                )
                OutlinedTextField(
                    v.sells,
                    { v = v.copy(sells = it.take(80)) },
                    label = { Text(stringResource(R.string.vendors_sells)) },
                    singleLine = true
                )
                Text(
                    stringResource(R.string.vendors_lines),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    network.lines.forEach { l ->
                        FilterChip(
                            selected = l.id in lines,
                            onClick = { lines = if (l.id in lines) lines - l.id else lines + l.id },
                            label = { Text(l.shown()) },
                            border = androidx.compose.material3.FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = l.id in lines,
                                selectedBorderColor = MetroYellow,
                            ),
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .background(lineColor(l.color), RoundedCornerShape(5.dp))
                                )
                            })
                    }
                }
                Text(
                    pluralStringResource(
                        R.plurals.vendors_stations,
                        VendorEntity.MAX_STATIONS,
                        persianDigits(VendorEntity.MAX_STATIONS),
                    ), style = MaterialTheme.typography.labelLarge
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    stations.forEach { id ->
                        InputChip(
                            selected = false, onClick = { stations = stations - id },
                            label = { Text(network.stationById[id]?.shown().orEmpty()) },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    null,
                                    Modifier.size(16.dp)
                                )
                            })
                    }
                    if (stations.size < VendorEntity.MAX_STATIONS) {
                        TextButton(onClick = {
                            picking = true
                        }) { Text(stringResource(R.string.vendors_add_station)) }
                    }
                }
                OutlinedTextField(
                    v.area,
                    { v = v.copy(area = it.take(80)) },
                    label = { Text(stringResource(R.string.vendors_area)) },
                    singleLine = true
                )
                if (initial.id == 0L) InviterField(v.invitedBy) { v = v.copy(invitedBy = it) }
                Text(
                    stringResource(R.string.vendors_code_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        v.copy(
                            name = v.name.trim(), sells = v.sells.trim(), lineId = null,
                            lines = lines.joinToString(","), stations = stations.joinToString(",")
                        )
                    )
                },
                enabled = v.name.isNotBlank() && v.sells.isNotBlank()
            ) { Text(stringResource(R.string.shops_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
    if (picking) {
        StationSearchDialog(network, onDismiss = { picking = false }, onSelect = { st ->
            if (st.id !in stations && stations.size < VendorEntity.MAX_STATIONS) stations =
                stations + st.id
            picking = false
        }, modeFilter = true)
    }
}
