@file:OptIn(ExperimentalLayoutApi::class)

package ir.metromax.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.shops.ShopReportKind
import ir.metromax.profile.access
import ir.metromax.profile.realAccess
import ir.metromax.ui.accessText
import ir.metromax.ui.components.ChoiceRow
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.SectionTitle
import ir.metromax.ui.shops.CommerceViewModel
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

/** Admins: shops waiting for approval (nothing is public before this). */
@Composable
fun AdminScreen(vm: CommerceViewModel) {
    val admin by vm.isAdmin.collectAsStateWithLifecycle()
    val reference by vm.reference.collectAsStateWithLifecycle()
    val pending by remember { vm.pendingShops }.collectAsStateWithLifecycle(emptyList())
    val pendingVendors by remember { vm.pendingVendors }.collectAsStateWithLifecycle(emptyList())
    val pendingReports by remember { vm.pendingReports }.collectAsStateWithLifecycle(emptyList())
    var rejecting by remember { mutableStateOf<Long?>(null) }
    if (!admin) return
    val network = reference?.network

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        reference?.let { ref -> item { CommerceFixtureButton(ref) } }
        if (vm.devToolsAvailable) item {
            val me by vm.profile.collectAsStateWithLifecycle()
            SectionCard(stringResource(R.string.admin_roles_title)) {
                Text(
                    stringResource(R.string.admin_roles_text),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    stringResource(R.string.admin_roles_real, accessText(me.realAccess())),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                )
                // Pro and the verification level are apart, as in the app (owner, Dec 2026).
                val acting = me.access()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.admin_roles_pro), Modifier.weight(1f))
                    Switch(
                        checked = acting.pro,
                        onCheckedChange = { vm.devSetLevel(acting.copy(pro = it)) })
                }
                Text(
                    stringResource(R.string.admin_roles_kyc),
                    style = MaterialTheme.typography.titleSmall
                )
                ChoiceRow(
                    options = (0..3).map {
                        if (it == 0) stringResource(R.string.access_kyc_none) else stringResource(
                            R.string.access_kyc_level,
                            persianDigits(it)
                        )
                    },
                    selected = acting.kyc,
                    onSelect = { vm.devSetLevel(acting.copy(kyc = it)) },
                )
                OutlinedButton(
                    onClick = { vm.devSetLevel(null) },
                    enabled = me.devAccess != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.admin_roles_real_button))
                }
                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(onClick = vm::devInviteeJoined) { Text(stringResource(R.string.admin_dev_joined)) }
                    OutlinedButton(onClick = vm::devInviteeBought) { Text(stringResource(R.string.admin_dev_bought)) }
                }
            }
        }
        if (pending.isEmpty() && pendingVendors.isEmpty() && pendingReports.isEmpty()) item {
            Text(
                stringResource(R.string.admin_none),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            SectionTitle(
                stringResource(
                    R.string.admin_pending_vendors,
                    persianDigits(pendingVendors.size)
                )
            )
        }
        items(pendingVendors, key = { "v" + it.id }) { v ->
            SectionCard(v.name) {
                Text(v.sells)
                if (v.area.isNotBlank()) Text(v.area, style = MaterialTheme.typography.bodySmall)
                Text(
                    stringResource(R.string.vendors_code, persianDigits(v.ownerCode)),
                    style = MaterialTheme.typography.labelSmall
                )
                DocsLine(vm.docsOnThisPhone(v.ownerDevice))
                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(onClick = { vm.reviewVendor(v.id, approve = true) }) {
                        Text(
                            stringResource(R.string.admin_approve)
                        )
                    }
                    OutlinedButton(onClick = { vm.reviewVendor(v.id, approve = false) }) {
                        Text(
                            stringResource(R.string.admin_reject)
                        )
                    }
                }
            }
        }
        item { SectionTitle(stringResource(R.string.admin_pending, persianDigits(pending.size))) }
        items(pending, key = { it.id }) { s ->
            SectionCard(s.name) {
                Text(
                    listOfNotNull(
                        network?.stationById?.get(s.stationId)?.shown(),
                        s.location.takeIf { it.isNotBlank() }).joinToString(" • ")
                )
                Text(
                    pluralStringResource(R.plurals.admin_products, s.products, persianDigits(s.products)),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    stringResource(R.string.admin_owner, s.ownerDevice.take(8)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DocsLine(vm.docsOnThisPhone(s.ownerDevice))
                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(onClick = { vm.reviewShop(s.id, approve = true) }) {
                        Text(
                            stringResource(
                                R.string.admin_approve
                            )
                        )
                    }
                    OutlinedButton(onClick = {
                        rejecting = s.id
                    }) { Text(stringResource(R.string.admin_reject)) }
                }
            }
        }
        item {
            SectionTitle(
                stringResource(
                    R.string.admin_reports,
                    persianDigits(pendingReports.size)
                )
            )
        }
        items(pendingReports, key = { "r" + it.id }) { r ->
            SectionCard(r.name) {
                Text(
                    stringResource(if (r.kind == ShopReportKind.PLACE) R.string.admin_report_kind_place else R.string.admin_report_kind_shop),
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    stringResource(
                        R.string.admin_report_station,
                        network?.stationById?.get(r.stationId)?.shown().orEmpty()
                    )
                )
                if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodySmall)
                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(onClick = { vm.reviewReport(r.id, approve = true) }) {
                        Text(
                            stringResource(R.string.admin_approve)
                        )
                    }
                    OutlinedButton(onClick = { vm.reviewReport(r.id, approve = false) }) {
                        Text(
                            stringResource(R.string.admin_reject)
                        )
                    }
                }
            }
        }
    }

    // (the shops reported by users sit after the lists above)
    rejecting?.let { id ->
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejecting = null },
            title = { Text(stringResource(R.string.admin_reject)) },
            text = {
                OutlinedTextField(
                    note,
                    { note = it },
                    label = { Text(stringResource(R.string.admin_reject_reason)) })
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.reviewShop(
                        id,
                        approve = false,
                        note = note.trim()
                    ); rejecting = null
                }) { Text(stringResource(R.string.admin_reject)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    rejecting = null
                }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
}

/** Where the seller's documents are, for the admin who visits (the originals are checked in person). */
@Composable
private fun DocsLine(onThisPhone: Boolean) {
    Text(
        stringResource(if (onThisPhone) R.string.admin_docs_here else R.string.admin_docs_elsewhere),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
