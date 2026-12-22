package ir.metromax.ui.shops

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.reference.ReferenceData
import ir.metromax.data.shops.CommerceCities
import ir.metromax.data.shops.ProductEntity
import ir.metromax.data.shops.ShopEntity
import ir.metromax.data.shops.ShopStatus
import ir.metromax.schedule.TehranClock
import ir.metromax.ui.components.LineBadges
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.SectionTitle
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.persianDigits
import ir.metromax.util.format.toman
import ir.metromax.wallet.UserCode
import ir.metromax.data.settings.shown

@Composable
internal fun ShopDetail(
    vm: CommerceViewModel, ref: ReferenceData, shopId: Long, fromProfile: Boolean,
    onBack: () -> Unit, onEdit: (ShopEntity) -> Unit, onPay: (String) -> Unit,
) {
    val shop by remember(shopId) { vm.shop(shopId) }.collectAsStateWithLifecycle(null)
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val device by vm.deviceId.collectAsStateWithLifecycle()
    val s = shop ?: return
    val mine = s.ownerDevice == device
    val city = CommerceCities.resolve(s.cityId, catalog, listOf(s.stationId))
    if (city != ref.city && !(fromProfile && mine)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.shops_empty)) }
        return
    }
    val network =
        if (city == null || city == ref.city) ref.network else catalog?.cityNetwork(city) ?: return
    val products by remember(shopId) { vm.products(shopId) }.collectAsStateWithLifecycle(emptyList())
    val reviews by remember(shopId) { vm.reviews(shopId) }.collectAsStateWithLifecycle(emptyList())
    var product by remember { mutableStateOf<ProductEntity?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(BoardBg)
                    .padding(start = 8.dp, end = 18.dp, top = 6.dp, bottom = 18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            null,
                            tint = OnBoardMuted
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (mine) IconButton(onClick = { onEdit(s) }) {
                        Icon(
                            Icons.Default.Edit,
                            null,
                            tint = OnBoardMuted
                        )
                    }
                }
                Column(Modifier.padding(start = 10.dp)) {
                    SellerTitle(
                        s.name,
                        s.ownerName,
                        s.ownerVerified,
                        s.removed,
                        big = true,
                        color = OnBoard
                    )
                    Text(
                        categoryLabel(s.category),
                        style = MaterialTheme.typography.bodyMedium,
                        color = BoardAccent
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LineBadges(network.linesOf(s.stationId), 22)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            listOfNotNull(
                                network.stationById[s.stationId]?.shown(),
                                s.location.takeIf { it.isNotBlank() }).joinToString(" • "),
                            color = OnBoard, style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OpenBadge(
                            s.isOpenAt(
                                TehranClock.at(System.currentTimeMillis()).toLocalTime()
                            )
                        )
                        DiscountBadge(s.walletDiscount)
                        Text(
                            stringResource(R.string.shops_hours, hm(s.opensMin), hm(s.closesMin)),
                            color = OnBoard,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (s.phone.isNotBlank()) Text(
                        persianDigits(s.phone),
                        color = OnBoardMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (s.description.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            s.description,
                            color = OnBoard,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (mine && s.status != ShopStatus.APPROVED) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (s.status == ShopStatus.REJECTED) stringResource(
                                R.string.shops_rejected_note,
                                s.reviewNote.ifBlank { "—" })
                            else stringResource(R.string.shops_pending_note),
                            color = BoardAccent, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        // Pay the owner (a person's code, not the shop's) from the wallet: no card handed over.
        if (s.ownerCode.isNotEmpty() && s.status == ShopStatus.APPROVED) item {
            Button(
                onClick = { onPay(s.ownerCode) },
                enabled = s.payable,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MetroYellow,
                    contentColor = BoardInk
                )
            ) {
                Text(
                    stringResource(
                        R.string.shops_pay_owner,
                        persianDigits(UserCode.pretty(s.ownerCode))
                    )
                )
            }
            if (!s.payable) Row(Modifier.padding(top = 6.dp)) { NotPayableTag(s.active, s.removed) }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(
                    stringResource(R.string.shops_products, persianDigits(products.size)),
                    Modifier.weight(1f)
                )
                if (mine) TextButton(onClick = {
                    product = ProductEntity(shopId = s.id, name = "", price = 0)
                }) {
                    Icon(Icons.Default.Add, null); Text(stringResource(R.string.shops_add_product))
                }
            }
        }
        if (products.isEmpty()) item {
            Text(
                stringResource(if (mine) R.string.shops_no_products_owner else R.string.shops_no_products),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(products, key = { it.id }) { p ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
                    .let { if (mine) it.clickable { product = p } else it },
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            p.name, style = MaterialTheme.typography.titleMedium,
                            color = if (p.available) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (p.description.isNotBlank()) Text(
                            p.description, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!p.available) Text(
                            stringResource(R.string.shops_unavailable),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        stringResource(R.string.shops_price, toman(p.price)),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }

        item { SectionTitle(stringResource(R.string.shops_reviews, persianDigits(reviews.size))) }
        if (!mine && s.status == ShopStatus.APPROVED) item {
            ReviewForm { rating, text ->
                vm.addReview(
                    s.id,
                    rating,
                    text
                )
            }
        }
        items(reviews, key = { it.id }) { r ->
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        r.author,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    Stars(r.rating, size = 16)
                }
                if (r.text.isNotBlank()) Text(r.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    product?.let { p ->
        ProductForm(
            p, onDismiss = { product = null },
            onSave = { vm.saveProduct(it); product = null },
            onDelete = if (p.id != 0L) ({ vm.deleteProduct(p.id); product = null }) else null
        )
    }
}

@Composable
private fun Stars(rating: Int, size: Int = 28, onPick: ((Int) -> Unit)? = null) {
    Row {
        (1..5).forEach { i ->
            Icon(
                if (i <= rating) Icons.Default.Star else Icons.Default.StarBorder, null,
                tint = if (i <= rating) MetroYellow else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(size.dp)
                    .let { m -> onPick?.let { m.clickable { it(i) } } ?: m },
            )
        }
    }
}

@Composable
private fun ReviewForm(onSend: (Int, String) -> Unit) {
    var rating by rememberSaveable { mutableStateOf(0) }
    var text by rememberSaveable { mutableStateOf("") }
    SectionCard {
        Text(
            stringResource(R.string.shops_your_review),
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.height(6.dp))
        Stars(rating, size = 34) { rating = it }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            placeholder = { Text(stringResource(R.string.shops_review_hint)) },
            maxLines = 4
        )
        Button(
            onClick = { onSend(rating, text.trim()); rating = 0; text = "" }, enabled = rating > 0,
            modifier = Modifier.padding(top = 8.dp)
        ) { Text(stringResource(R.string.shops_send_review)) }
    }
}
