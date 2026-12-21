package ir.metromax.ui.shops

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.data.shops.ShopEntity
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.StationPickerField
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted

/** Shops inside the stations: hours, products and prices (entered by the seller), reviews. */
@Composable
fun ShopsScreen(
    vm: CommerceViewModel,
    initialStationId: Int?,
    initialShopId: Long? = null,
    onPay: (String) -> Unit
) {
    val reference by vm.reference.collectAsStateWithLifecycle()
    val ref = reference ?: return
    androidx.compose.runtime.key(ref.city) {
        CityShopsScreen(
            vm,
            ref,
            initialStationId,
            initialShopId,
            onPay
        )
    }
}

/** Resets the station list and its filters when the selected city changes. */
@Composable
private fun CityShopsScreen(
    vm: CommerceViewModel,
    ref: ir.metromax.data.reference.ReferenceData,
    initialStationId: Int?,
    initialShopId: Long?,
    onPay: (String) -> Unit
) {
    val state by vm.tracking.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val network = ref.network
    var stationId by rememberSaveable(initialStationId) {
        mutableStateOf(initialStationId?.takeIf { it in network.stationById }
            ?: state.estimate.stationId?.takeIf { it in network.stationById })
    }
    // While tracking, the list follows the station we are at, until the user picks another one.
    var picked by rememberSaveable(initialStationId) { mutableStateOf(initialStationId != null) }
    LaunchedEffect(state.trackingOn, state.estimate.stationId) {
        val here = state.estimate.stationId
        if (state.trackingOn && !picked && here in network.stationById) stationId = here
    }
    var openShop by rememberSaveable(initialShopId) { mutableStateOf(initialShopId) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<ShopEntity?>(null) }
    var submitted by remember { mutableStateOf(false) }

    val shopId = openShop
    if (shopId != null) {
        BackHandler { openShop = null }
        ShopDetail(
            vm,
            ref,
            shopId,
            fromProfile = shopId == initialShopId,
            onBack = { openShop = null },
            onEdit = { editing = it },
            onPay = onPay
        )
    } else {
        val shops by remember(vm, stationId, ref.city) {
            vm.shops(
                stationId,
                ref.city
            )
        }.collectAsStateWithLifecycle(emptyList())
        var vendorsTab by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            // Shops in the stations | street vendors (people, paid by their wallet code).
            TabRow(
                selectedTabIndex = if (vendorsTab) 1 else 0,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Tab(
                    selected = !vendorsTab,
                    onClick = { vendorsTab = false },
                    text = { Text(stringResource(R.string.shops_tab_shops)) })
                Tab(
                    selected = vendorsTab,
                    onClick = { vendorsTab = true },
                    text = { Text(stringResource(R.string.shops_tab_vendors)) })
            }
            // Search by the business or the owner's name, for both tabs.
            OutlinedTextField(
                query,
                { query = it },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                leadingIcon = { Icon(Icons.Default.Search, null) },
                shape = RoundedCornerShape(28.dp),
                placeholder = { Text(stringResource(if (vendorsTab) R.string.vendors_search else R.string.shops_search)) },
            )
            if (vendorsTab) {
                VendorsList(
                    vm,
                    network,
                    ref.city,
                    state.estimate.lineId?.takeIf { it in network.lineById },
                    query,
                    onPay
                )
            } else Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 16.dp,
                        bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.large)
                                .background(BoardBg)
                                .padding(18.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painterResource(R.drawable.shop_store),
                                    null,
                                    Modifier.size(52.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        stringResource(R.string.shops_title),
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = OnBoard
                                    )
                                    Text(
                                        stringResource(R.string.shops_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OnBoardMuted
                                    )
                                }
                            }
                        }
                    }
                    item {
                        StationPickerField(
                            stringResource(R.string.shops_station),
                            network,
                            stationId,
                            { stationId = it; picked = true },
                            emptyText = stringResource(R.string.shops_all_stations),
                            allowClear = true,
                            modeFilter = true
                        )
                    }
                    if (shops.isEmpty()) {
                        item {
                            SectionCard {
                                Text(
                                    stringResource(R.string.shops_empty),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                    val q = query.trim()
                    val shown = if (q.isEmpty()) shops else shops.filter {
                        it.name.contains(
                            q,
                            true
                        ) || it.ownerName.contains(q, true)
                    }
                    if (q.isNotEmpty() && shown.isEmpty()) item {
                        Text(
                            stringResource(R.string.shops_no_match),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(shown, key = { it.id }) { s ->
                        ShopRow(
                            s,
                            network,
                            showStation = stationId == null
                        ) { openShop = s.id }
                    }
                    // Registering your own shop lives in the profile.
                    item {
                        Text(
                            stringResource(R.string.shops_register_in_profile),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
    editing?.let { shop ->
        val city = ir.metromax.data.shops.CommerceCities.resolve(
            shop.cityId,
            catalog,
            listOf(shop.stationId)
        ) ?: ref.city
        val choices = if (city == ref.city) network else catalog?.cityNetwork(city) ?: return@let
        ShopForm(choices, city, shop, onDismiss = { editing = null }, onSave = { saved ->
            vm.saveShop(saved, city) { id ->
                openShop = id
                editing = null
                submitted = true
            }
        })
    }
    if (submitted) {
        AlertDialog(
            onDismissRequest = { submitted = false },
            title = { Text(stringResource(R.string.shops_submitted_title)) },
            text = { Text(stringResource(R.string.shops_submitted_text)) },
            confirmButton = {
                TextButton(onClick = {
                    submitted = false
                }) { Text(stringResource(R.string.common_ok)) }
            },
        )
    }
}

fun newShop(stationId: Int, owner: String) =
    ShopEntity(
        stationId = stationId,
        name = "",
        category = "food",
        opensMin = 7 * 60,
        closesMin = 22 * 60,
        ownerDevice = owner
    )
