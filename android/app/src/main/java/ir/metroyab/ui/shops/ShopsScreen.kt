package ir.metroyab.ui.shops

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.ButtonDefaults
import ir.metroyab.wallet.UserCode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.data.shops.ProductEntity
import ir.metroyab.data.shops.ShopCategory
import ir.metroyab.data.shops.ShopEntity
import ir.metroyab.data.shops.ShopStatus
import ir.metroyab.data.shops.ShopSummary
import ir.metroyab.model.MetroNetwork
import ir.metroyab.schedule.TehranClock
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.Banner
import ir.metroyab.ui.components.LineBadges
import ir.metroyab.ui.components.SectionCard
import ir.metroyab.ui.components.SectionTitle
import ir.metroyab.ui.components.StationPickerField
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardAccent
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted

/** Shops inside the stations: hours, products and prices (entered by the seller), reviews. */
@Composable
fun ShopsScreen(vm: MainViewModel, initialStationId: Int?, initialShopId: Long? = null, onPay: (String) -> Unit) {
    val reference by vm.reference.collectAsStateWithLifecycle()
    val state by vm.tracking.collectAsStateWithLifecycle()
    val network = reference?.network ?: return
    var stationId by rememberSaveable(initialStationId) { mutableStateOf(initialStationId ?: state.estimate.stationId) }
    // While tracking, the list follows the station we are at, until the user picks another one.
    var picked by rememberSaveable(initialStationId) { mutableStateOf(initialStationId != null) }
    LaunchedEffect(state.running, state.estimate.stationId) {
        val here = state.estimate.stationId
        if (state.running && !picked && here != null) stationId = here
    }
    var openShop by rememberSaveable(initialShopId) { mutableStateOf(initialShopId) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<ShopEntity?>(null) }
    var submitted by remember { mutableStateOf(false) }

    val shopId = openShop
    if (shopId != null) {
        BackHandler { openShop = null }
        ShopDetail(vm, network, shopId, onBack = { openShop = null }, onEdit = { editing = it }, onPay = onPay)
    } else {
        val shops by remember(stationId) { vm.shops(stationId) }.collectAsStateWithLifecycle(emptyList())
        var vendorsTab by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
        // Shops in the stations | street vendors (people, paid by their wallet code).
        TabRow(selectedTabIndex = if (vendorsTab) 1 else 0, containerColor = MaterialTheme.colorScheme.surface) {
            Tab(selected = !vendorsTab, onClick = { vendorsTab = false }, text = { Text(stringResource(R.string.shops_tab_shops)) })
            Tab(selected = vendorsTab, onClick = { vendorsTab = true }, text = { Text(stringResource(R.string.shops_tab_vendors)) })
        }
        // Search by the business or the owner's name, for both tabs.
        OutlinedTextField(
            query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(28.dp),
            placeholder = { Text(stringResource(if (vendorsTab) R.string.vendors_search else R.string.shops_search)) },
        )
        if (vendorsTab) {
            VendorsList(vm, network, state.estimate.lineId, query, onPay)
        } else Box(Modifier.fillMaxSize()) {
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(BoardBg).padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(R.drawable.shop_store), null, Modifier.size(52.dp))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(stringResource(R.string.shops_title), style = MaterialTheme.typography.headlineSmall, color = OnBoard)
                                Text(stringResource(R.string.shops_subtitle), style = MaterialTheme.typography.bodySmall, color = OnBoardMuted)
                            }
                        }
                    }
                }
                item {
                    StationPickerField(stringResource(R.string.shops_station), network, stationId, { stationId = it; picked = true },
                        emptyText = stringResource(R.string.shops_all_stations), allowClear = true)
                }
                if (!vm.shopsShared) item { Banner(stringResource(R.string.shops_local)) }
                if (shops.isEmpty()) {
                    item { SectionCard { Text(stringResource(R.string.shops_empty), style = MaterialTheme.typography.bodyMedium) } }
                }
                val q = query.trim()
                val shown = if (q.isEmpty()) shops else shops.filter { it.name.contains(q, true) || it.ownerName.contains(q, true) }
                if (q.isNotEmpty() && shown.isEmpty()) item { Text(stringResource(R.string.shops_no_match), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(shown, key = { it.id }) { s -> ShopRow(s, network, showStation = stationId == null) { openShop = s.id } }
                // Registering your own shop lives in the profile.
                item { Text(stringResource(R.string.shops_register_in_profile), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        }
    }
    editing?.let { shop ->
        ShopForm(network, shop, onDismiss = { editing = null }, onSave = { saved ->
            vm.saveShop(saved) { id -> openShop = id }
            editing = null
            submitted = true
        })
    }
    if (submitted) {
        AlertDialog(
            onDismissRequest = { submitted = false },
            title = { Text(stringResource(R.string.shops_submitted_title)) },
            text = { Text(stringResource(R.string.shops_submitted_text)) },
            confirmButton = { TextButton(onClick = { submitted = false }) { Text(stringResource(android.R.string.ok)) } },
        )
    }
}

fun newShop(stationId: Int, owner: String) =
    ShopEntity(stationId = stationId, name = "", category = "food", opensMin = 7 * 60, closesMin = 22 * 60, ownerDevice = owner)

private fun hm(min: Int) = persianDigits("%02d:%02d".format(min / 60, min % 60))

/** "۱۲۵٬۰۰۰ تومان" */
fun toman(price: Long): String = persianDigits("%,d".format(price)).replace(',', '٬')

@Composable
private fun ShopRow(s: ShopSummary, network: MetroNetwork, showStation: Boolean, onClick: () -> Unit) {
    val open = ShopEntity(stationId = s.stationId, name = "", category = "", opensMin = s.opensMin, closesMin = s.closesMin, ownerDevice = "")
        .isOpenAt(TehranClock.at(System.currentTimeMillis()).toLocalTime())
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center) { Image(painterResource(R.drawable.shop_store), null, Modifier.size(42.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                SellerTitle(s.name, s.ownerName, s.ownerVerified, s.removed)
                Text(
                    listOfNotNull(
                        categoryLabel(s.category),
                        network.stationById[s.stationId]?.nameFa?.takeIf { showStation },
                        s.location.takeIf { it.isNotBlank() },
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NotPayableTag(s.active, s.removed)
                    OpenBadge(open)
                    Text("${hm(s.opensMin)} – ${hm(s.closesMin)}", style = MaterialTheme.typography.labelMedium)
                    s.rating?.let {
                        Icon(Icons.Default.Star, null, tint = BoardAccent, modifier = Modifier.size(16.dp))
                        Text(persianDigits("%.1f".format(it)) + " (" + persianDigits(s.reviews) + ")", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            // Only the owner sees their shop before approval.
            when (s.status) {
                ShopStatus.PENDING -> StatusTag(stringResource(R.string.shops_status_pending), Color(0xFFF9A825))
                ShopStatus.REJECTED -> StatusTag(stringResource(R.string.shops_status_rejected), Color(0xFFC62828))
            }
        }
    }
}

@Composable
private fun StatusTag(text: String, color: Color) {
    Text(text, color = Color.White, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 8.dp, vertical = 2.dp))
}

@Composable
private fun OpenBadge(open: Boolean) {
    val (text, color) = if (open) R.string.shops_open to Color(0xFF2E7D32) else R.string.shops_closed to Color(0xFFC62828)
    Text(stringResource(text), color = Color.White, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 8.dp, vertical = 2.dp))
}

@Composable
private fun categoryLabel(key: String): String = stringResource(
    when (key) {
        "food" -> R.string.shopcat_food; "cafe" -> R.string.shopcat_cafe; "bakery" -> R.string.shopcat_bakery
        "books" -> R.string.shopcat_books; "clothes" -> R.string.shopcat_clothes; "accessories" -> R.string.shopcat_accessories
        "mobile" -> R.string.shopcat_mobile; "pharmacy" -> R.string.shopcat_pharmacy; "flowers" -> R.string.shopcat_flowers
        else -> R.string.shopcat_other
    },
)

@Composable
private fun ShopDetail(
    vm: MainViewModel, network: MetroNetwork, shopId: Long, onBack: () -> Unit, onEdit: (ShopEntity) -> Unit, onPay: (String) -> Unit,
) {
    val shop by remember(shopId) { vm.shop(shopId) }.collectAsStateWithLifecycle(null)
    val products by remember(shopId) { vm.products(shopId) }.collectAsStateWithLifecycle(emptyList())
    val reviews by remember(shopId) { vm.reviews(shopId) }.collectAsStateWithLifecycle(emptyList())
    val s = shop ?: return
    val mine = s.ownerDevice == vm.deviceIdOrEmpty()
    var product by remember { mutableStateOf<ProductEntity?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(BoardBg).padding(start = 8.dp, end = 18.dp, top = 6.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = OnBoardMuted) }
                    Spacer(Modifier.weight(1f))
                    if (mine) IconButton(onClick = { onEdit(s) }) { Icon(Icons.Default.Edit, null, tint = OnBoardMuted) }
                }
                Column(Modifier.padding(start = 10.dp)) {
                    SellerTitle(s.name, s.ownerName, s.ownerVerified, s.removed, big = true, color = OnBoard)
                    Text(categoryLabel(s.category), style = MaterialTheme.typography.bodyMedium, color = BoardAccent)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LineBadges(network.linesOf(s.stationId), 22)
                        Spacer(Modifier.width(8.dp))
                        Text(listOfNotNull(network.stationById[s.stationId]?.nameFa, s.location.takeIf { it.isNotBlank() }).joinToString(" • "),
                            color = OnBoard, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OpenBadge(s.isOpenAt(TehranClock.at(System.currentTimeMillis()).toLocalTime()))
                        Text(stringResource(R.string.shops_hours, hm(s.opensMin), hm(s.closesMin)), color = OnBoard,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    if (s.phone.isNotBlank()) Text(persianDigits(s.phone), color = OnBoardMuted, style = MaterialTheme.typography.bodySmall)
                    if (s.description.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(s.description, color = OnBoard, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (mine && s.status != ShopStatus.APPROVED) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (s.status == ShopStatus.REJECTED) stringResource(R.string.shops_rejected_note, s.reviewNote.ifBlank { "—" })
                            else stringResource(R.string.shops_pending_note),
                            color = BoardAccent, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        // Pay the owner (a person's code, not the shop's) from the wallet: no card handed over.
        if (s.ownerCode.isNotEmpty() && s.status == ShopStatus.APPROVED) item {
            Button(onClick = { onPay(s.ownerCode) }, enabled = s.payable, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MetroYellow, contentColor = BoardInk)) {
                Text(stringResource(R.string.shops_pay_owner, persianDigits(UserCode.pretty(s.ownerCode))))
            }
            if (!s.payable) Row(Modifier.padding(top = 6.dp)) { NotPayableTag(s.active, s.removed) }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(stringResource(R.string.shops_products, persianDigits(products.size)), Modifier.weight(1f))
                if (mine) TextButton(onClick = { product = ProductEntity(shopId = s.id, name = "", price = 0) }) {
                    Icon(Icons.Default.Add, null); Text(stringResource(R.string.shops_add_product))
                }
            }
        }
        if (products.isEmpty()) item {
            Text(stringResource(if (mine) R.string.shops_no_products_owner else R.string.shops_no_products),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(products, key = { it.id }) { p ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().let { if (mine) it.clickable { product = p } else it },
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium,
                            color = if (p.available) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (p.description.isNotBlank()) Text(p.description, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!p.available) Text(stringResource(R.string.shops_unavailable), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error)
                    }
                    Text(stringResource(R.string.shops_price, toman(p.price)), style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        item { SectionTitle(stringResource(R.string.shops_reviews, persianDigits(reviews.size))) }
        if (!mine && s.status == ShopStatus.APPROVED) item { ReviewForm { rating, text -> vm.addReview(s.id, rating, text) } }
        items(reviews, key = { it.id }) { r ->
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.author, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Stars(r.rating, size = 16)
                }
                if (r.text.isNotBlank()) Text(r.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    product?.let { p ->
        ProductForm(p, onDismiss = { product = null },
            onSave = { vm.saveProduct(it); product = null },
            onDelete = if (p.id != 0L) ({ vm.deleteProduct(p.id); product = null }) else null)
    }
}

@Composable
private fun Stars(rating: Int, size: Int = 28, onPick: ((Int) -> Unit)? = null) {
    Row {
        (1..5).forEach { i ->
            Icon(
                if (i <= rating) Icons.Default.Star else Icons.Default.StarBorder, null,
                tint = if (i <= rating) MetroYellow else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(size.dp).let { m -> onPick?.let { m.clickable { it(i) } } ?: m },
            )
        }
    }
}

@Composable
private fun ReviewForm(onSend: (Int, String) -> Unit) {
    var rating by rememberSaveable { mutableStateOf(0) }
    var text by rememberSaveable { mutableStateOf("") }
    SectionCard {
        Text(stringResource(R.string.shops_your_review), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        Stars(rating, size = 34) { rating = it }
        OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            placeholder = { Text(stringResource(R.string.shops_review_hint)) }, maxLines = 4)
        Button(onClick = { onSend(rating, text.trim()); rating = 0; text = "" }, enabled = rating > 0,
            modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.shops_send_review)) }
    }
}

@Composable
internal fun ShopForm(network: MetroNetwork, initial: ShopEntity, onDismiss: () -> Unit, onSave: (ShopEntity) -> Unit) {
    var s by remember { mutableStateOf(initial) }
    var opens by remember { mutableStateOf(hmPlain(initial.opensMin)) }
    var closes by remember { mutableStateOf(hmPlain(initial.closesMin)) }
    val o = parseHm(opens)
    val c = parseHm(closes)
    val valid = s.name.isNotBlank() && s.stationId > 0 && o != null && c != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.id == 0L) R.string.shops_register else R.string.shops_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StationPickerField(stringResource(R.string.shops_station), network, s.stationId.takeIf { it > 0 }, { s = s.copy(stationId = it ?: 0) })
                OutlinedTextField(s.name, { s = s.copy(name = it) }, label = { Text(stringResource(R.string.shops_name)) }, singleLine = true)
                // A scrollable row keeps every category reachable in a narrow dialog.
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ShopCategory.all) { k ->
                        FilterChip(selected = s.category == k, onClick = { s = s.copy(category = k) }, label = { Text(categoryLabel(k)) })
                    }
                }
                OutlinedTextField(s.location, { s = s.copy(location = it) }, label = { Text(stringResource(R.string.shops_location)) }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(opens, { opens = it }, label = { Text(stringResource(R.string.shops_opens)) }, singleLine = true,
                        isError = o == null, modifier = Modifier.weight(1f))
                    OutlinedTextField(closes, { closes = it }, label = { Text(stringResource(R.string.shops_closes)) }, singleLine = true,
                        isError = c == null, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(s.phone, { s = s.copy(phone = it) }, label = { Text(stringResource(R.string.shops_phone)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                OutlinedTextField(s.description, { s = s.copy(description = it) }, label = { Text(stringResource(R.string.shops_description)) }, maxLines = 4)
                Text(stringResource(R.string.shops_approval_note), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(s.copy(name = s.name.trim(), opensMin = o!!, closesMin = c!!)) }, enabled = valid) {
                Text(stringResource(R.string.shops_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun ProductForm(initial: ProductEntity, onDismiss: () -> Unit, onSave: (ProductEntity) -> Unit, onDelete: (() -> Unit)?) {
    var p by remember { mutableStateOf(initial) }
    var price by remember { mutableStateOf(if (initial.price > 0) initial.price.toString() else "") }
    val parsed = latinDigits(price).replace(",", "").replace("٬", "").toLongOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.id == 0L) R.string.shops_add_product else R.string.shops_edit_product)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(p.name, { p = p.copy(name = it) }, label = { Text(stringResource(R.string.shops_product_name)) }, singleLine = true)
                OutlinedTextField(price, { price = it }, label = { Text(stringResource(R.string.shops_product_price)) }, singleLine = true,
                    isError = price.isNotEmpty() && parsed == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { parsed?.let { Text(stringResource(R.string.shops_price, toman(it))) } })
                OutlinedTextField(p.description, { p = p.copy(description = it) }, label = { Text(stringResource(R.string.shops_description)) }, maxLines = 3)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.shops_available), Modifier.weight(1f))
                    Switch(checked = p.available, onCheckedChange = { p = p.copy(available = it) })
                }
                onDelete?.let { TextButton(onClick = it) { Text(stringResource(R.string.shops_delete), color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(p.copy(name = p.name.trim(), price = parsed!!)) }, enabled = p.name.isNotBlank() && parsed != null) {
                Text(stringResource(R.string.shops_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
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
