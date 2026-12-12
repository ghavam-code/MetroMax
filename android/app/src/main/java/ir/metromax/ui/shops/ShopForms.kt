package ir.metromax.ui.shops

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.shops.ProductEntity
import ir.metromax.data.shops.ShopCategory
import ir.metromax.data.shops.ShopEntity
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.components.StationPickerField
import ir.metromax.util.format.toman

@Composable
internal fun ShopForm(
    network: MetroNetwork,
    city: ir.metromax.model.City,
    initial: ShopEntity,
    onDismiss: () -> Unit,
    onSave: (ShopEntity) -> Unit
) {
    var s by remember { mutableStateOf(initial) }
    var opens by remember { mutableStateOf(hmPlain(initial.opensMin)) }
    var closes by remember { mutableStateOf(hmPlain(initial.closesMin)) }
    val o = parseHm(opens)
    val c = parseHm(closes)
    val valid = s.name.isNotBlank() && s.stationId in network.stationById && o != null && c != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.id == 0L) R.string.shops_register else R.string.shops_edit)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CommerceCityField(city)
                StationPickerField(
                    stringResource(R.string.shops_station),
                    network,
                    s.stationId.takeIf { it > 0 },
                    { s = s.copy(stationId = it ?: 0) },
                    modeFilter = true
                )
                OutlinedTextField(
                    s.name,
                    { s = s.copy(name = it) },
                    label = { Text(stringResource(R.string.shops_name)) },
                    singleLine = true
                )
                // A scrollable row keeps every category reachable in a narrow dialog.
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ShopCategory.all) { k ->
                        FilterChip(
                            selected = s.category == k,
                            onClick = { s = s.copy(category = k) },
                            label = { Text(categoryLabel(k)) })
                    }
                }
                OutlinedTextField(
                    s.location,
                    { s = s.copy(location = it) },
                    label = { Text(stringResource(R.string.shops_location)) },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        opens,
                        { opens = it },
                        label = { Text(stringResource(R.string.shops_opens)) },
                        singleLine = true,
                        isError = o == null,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        closes,
                        { closes = it },
                        label = { Text(stringResource(R.string.shops_closes)) },
                        singleLine = true,
                        isError = c == null,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    s.phone,
                    { s = s.copy(phone = it) },
                    label = { Text(stringResource(R.string.shops_phone)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                OutlinedTextField(
                    s.description,
                    { s = s.copy(description = it) },
                    label = { Text(stringResource(R.string.shops_description)) },
                    maxLines = 4
                )
                // Who brought this shop in (they earn a mission once an admin approves it); new registrations only.
                if (initial.id == 0L) InviterField(s.invitedBy) { s = s.copy(invitedBy = it) }
                Text(
                    stringResource(R.string.shops_approval_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    s.copy(
                        name = s.name.trim(),
                        opensMin = o!!,
                        closesMin = c!!
                    )
                )
            }, enabled = valid) {
                Text(stringResource(R.string.shops_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
internal fun ProductForm(
    initial: ProductEntity,
    onDismiss: () -> Unit,
    onSave: (ProductEntity) -> Unit,
    onDelete: (() -> Unit)?
) {
    var p by remember { mutableStateOf(initial) }
    var price by remember { mutableStateOf(if (initial.price > 0) initial.price.toString() else "") }
    val parsed = latinDigits(price).replace(",", "").replace("٬", "").toLongOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.id == 0L) R.string.shops_add_product else R.string.shops_edit_product)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    p.name,
                    { p = p.copy(name = it) },
                    label = { Text(stringResource(R.string.shops_product_name)) },
                    singleLine = true
                )
                OutlinedTextField(
                    price,
                    { price = it },
                    label = { Text(stringResource(R.string.shops_product_price)) },
                    singleLine = true,
                    isError = price.isNotEmpty() && parsed == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = {
                        parsed?.let {
                            Text(
                                stringResource(
                                    R.string.shops_price,
                                    toman(it)
                                )
                            )
                        }
                    })
                OutlinedTextField(
                    p.description,
                    { p = p.copy(description = it) },
                    label = { Text(stringResource(R.string.shops_description)) },
                    maxLines = 3
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.shops_available), Modifier.weight(1f))
                    Switch(checked = p.available, onCheckedChange = { p = p.copy(available = it) })
                }
                onDelete?.let {
                    TextButton(onClick = it) {
                        Text(
                            stringResource(R.string.shops_delete),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(p.copy(name = p.name.trim(), price = parsed!!)) },
                enabled = p.name.isNotBlank() && parsed != null
            ) {
                Text(stringResource(R.string.shops_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

private fun hmPlain(min: Int) = "%02d:%02d".format(min / 60, min % 60)

private fun latinDigits(s: String) = s.map { ch ->
    when (ch) {
        in '۰'..'۹' -> '0' + (ch - '۰')
        in '٠'..'٩' -> '0' + (ch - '٠')
        else -> ch
    }
}.joinToString("")

/** "7:30" / "۰۷:۳۰" -> minutes after midnight. */
private fun parseHm(text: String): Int? {
    val parts = latinDigits(text.trim()).split(':')
    val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    return if (h in 0..24 && m in 0..59) (h * 60 + m).coerceAtMost(24 * 60 - 1) else null
}
