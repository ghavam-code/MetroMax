@file:OptIn(ExperimentalLayoutApi::class)

package ir.metromax.ui.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.settings.shown
import ir.metromax.data.shops.CommerceCities
import ir.metromax.data.shops.ShopDiscount
import ir.metromax.data.shops.ShopEntity
import ir.metromax.data.shops.ShopStatus
import ir.metromax.data.shops.VendorEntity
import ir.metromax.profile.Feature
import ir.metromax.profile.can
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.rememberDeviceAuth
import ir.metromax.ui.shops.CommerceViewModel
import ir.metromax.ui.shops.SellerTitle
import ir.metromax.ui.shops.ShopForm
import ir.metromax.ui.shops.VendorForm
import ir.metromax.ui.shops.newShop
import ir.metromax.util.format.persianDigits
import ir.metromax.wallet.UserCode

/**
 * "My shop" / "My stall": one of each per person, registered only after identity
 * verification. Shows its review state, lets the owner edit it and pause it for a while
 * (deleting is not offered for now).
 */
@Composable
fun MyBusinessCard(vm: CommerceViewModel, onOpenShop: (Long) -> Unit) {
    val reference by vm.reference.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val shop by remember { vm.myShop }.collectAsStateWithLifecycle(null)
    val vendor by remember { vm.myVendor }.collectAsStateWithLifecycle(null)
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val ref = reference ?: return
    val network = ref.network
    var editShop by remember { mutableStateOf<ShopEntity?>(null) }
    var editVendor by remember { mutableStateOf<VendorEntity?>(null) }
    var submitted by remember { mutableStateOf(false) }
    val s = shop
    val v = vendor

    val authorize = rememberDeviceAuth()
    val confirmTitle = stringResource(R.string.mybiz_confirm_toggle)
    val discountTitle = stringResource(R.string.discount_confirm)
    // Opening or closing for customers is a money matter: confirmed with the phone's lock.
    val toggle = { on: Boolean, apply: (Boolean) -> Unit -> authorize(confirmTitle) { apply(on) } }

    if (s != null) SectionCard(stringResource(R.string.mybiz_shop)) {
        SellerTitle(s.name, s.ownerName, s.ownerVerified, s.removed)
        Text(
            catalog?.network?.stationById?.get(s.stationId)?.shown()
                .orEmpty() + if (s.location.isNotBlank()) " • ${s.location}" else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        StatusLine(s.status, s.reviewNote)
        ActiveSwitch(s.active) { on -> toggle(on) { vm.setShopActive(s.id, it) } }
        DiscountPicker(
            s.walletDiscount,
            allowed = profile.can(Feature.SHOP_DISCOUNT)
        ) { pct -> authorize(discountTitle) { vm.setShopDiscount(s.id, pct) } }
        FlowRow(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { onOpenShop(s.id) }) { Text(stringResource(R.string.mybiz_products)) }
            OutlinedButton(onClick = { editShop = s }) { Text(stringResource(R.string.mybiz_edit)) }
        }
        PayCode(s.ownerCode)
    }
    if (v != null) SectionCard(stringResource(R.string.mybiz_vendor)) {
        SellerTitle(v.name, v.ownerName, v.ownerVerified, v.removed)
        Text(
            v.sells,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        StatusLine(v.status, "")
        ActiveSwitch(v.active) { on -> toggle(on) { vm.setVendorActive(v.id, it) } }
        DiscountPicker(
            v.walletDiscount,
            allowed = profile.can(Feature.VENDOR_DISCOUNT)
        ) { pct -> authorize(discountTitle) { vm.setVendorDiscount(v.id, pct) } }
        OutlinedButton(onClick = { editVendor = v }) { Text(stringResource(R.string.mybiz_edit)) }
        PayCode(v.ownerCode)
    }
    // Whatever is not registered yet: one shop and one stall per person.
    if (s == null || v == null) SectionCard(stringResource(R.string.mybiz_title)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.shop_store), null, Modifier.size(44.dp))
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.mybiz_desc), style = MaterialTheme.typography.bodyMedium)
        }
        if (!profile.verified) {
            Banner(stringResource(R.string.mybiz_needs_verify))
        } else {
            // A shop needs access level 3 (national card and licence), a stall level 2 (national card).
            val canShop = profile.can(Feature.REGISTER_SHOP)
            val canVendor = profile.can(Feature.REGISTER_VENDOR)
            FlowRow(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp)
            ) {
                if (s == null) Button(
                    onClick = { editShop = newShop(0, vm.deviceIdOrEmpty()) },
                    enabled = canShop
                ) { Text(stringResource(R.string.shops_register)) }
                if (v == null) OutlinedButton(onClick = {
                    editVendor = VendorEntity(
                        name = "",
                        sells = "",
                        ownerDevice = vm.deviceIdOrEmpty(),
                        ownerCode = ""
                    )
                }, enabled = canVendor) {
                    Text(stringResource(R.string.vendors_register))
                }
            }
            if (s == null && !canShop) Banner(stringResource(R.string.kyc_needs_shop))
            if (v == null && !canVendor) Banner(stringResource(R.string.kyc_needs_vendor))
            Text(
                stringResource(R.string.mybiz_one_only),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    editShop?.let { e ->
        val city = CommerceCities.resolve(e.cityId, catalog, listOf(e.stationId)) ?: ref.city
        val choices = if (city == ref.city) network else catalog?.cityNetwork(city) ?: return@let
        key(city, e.id) {
            ShopForm(choices, city, e, onDismiss = { editShop = null }, onSave = { saved ->
                vm.saveShop(saved, city) { editShop = null; submitted = true }
            })
        }
    }
    editVendor?.let { e ->
        val city = CommerceCities.resolve(e.cityId, catalog, e.stationIds, e.lineIds) ?: ref.city
        val choices = if (city == ref.city) network else catalog?.cityNetwork(city) ?: return@let
        key(city, e.id) {
            VendorForm(choices, city, e, onDismiss = { editVendor = null }, onSave = { saved ->
                vm.saveVendor(saved, city) { editVendor = null; submitted = true }
            })
        }
    }
    if (submitted) {
        AlertDialog(
            onDismissRequest = { submitted = false },
            title = { Text(stringResource(R.string.shops_submitted_title)) },
            text = { Text(stringResource(R.string.mybiz_submitted)) },
            confirmButton = {
                TextButton(onClick = {
                    submitted = false
                }) { Text(stringResource(R.string.common_ok)) }
            },
        )
    }
}

@Composable
private fun StatusLine(status: String, note: String) {
    val (text, color) = when (status) {
        ShopStatus.APPROVED -> stringResource(R.string.mybiz_approved) to Color(0xFF2E7D32)
        ShopStatus.REJECTED -> stringResource(
            R.string.shops_rejected_note,
            note.ifBlank { "—" }) to Color(0xFFC62828)

        else -> stringResource(R.string.shops_pending_note) to Color(0xFFF9A825)
    }
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

/** Temporarily closed: still listed, but customers cannot pay until it is switched back on. */
@Composable
private fun ActiveSwitch(active: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(if (active) R.string.mybiz_active else R.string.seller_paused),
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                stringResource(R.string.mybiz_pause_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = active, onCheckedChange = onChange)
    }
}

/** The seller's own wallet discount: none, 5 % or 10 %. A money matter, so confirmed with the phone's lock. */
@Composable
private fun DiscountPicker(current: Int, allowed: Boolean, onPick: (Int) -> Unit) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(stringResource(R.string.discount_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.discount_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 6.dp)
        ) {
            ShopDiscount.OPTIONS.forEach { pct ->
                FilterChip(
                    selected = current == pct,
                    enabled = allowed,
                    onClick = { if (current != pct) onPick(pct) },
                    label = {
                        Text(
                            if (pct == 0) stringResource(R.string.discount_none) else stringResource(
                                R.string.discount_option,
                                persianDigits(pct)
                            )
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun PayCode(code: String) {
    if (code.isEmpty()) return
    Text(
        stringResource(R.string.vendors_code, persianDigits(UserCode.pretty(code))),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp)
    )
}
