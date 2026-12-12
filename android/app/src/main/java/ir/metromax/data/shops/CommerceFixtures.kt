package ir.metromax.data.shops

import androidx.room.withTransaction
import ir.metromax.data.reference.ReferenceData
import kotlinx.coroutines.flow.first

/** Seeds a disposable, nonpayable catalog on the QA phone using real station IDs. */
internal object CommerceFixtures {
    private const val OWNER = "metromax-commerce-fixtures-v1"
    private const val MINUTES_PER_HOUR = 60
    private val offerings = listOf(
        Offering("bakery", 6, 14, 35_000, 55_000, true, true, 0),
        Offering("cafe", 8, 22, 65_000, 85_000, false, true, 5),
        Offering("books", 9, 18, 110_000, 48_000, true, false, 10),
        Offering("accessories", 10, 21, 95_000, 220_000, false, true, 0),
        Offering("food", 19, 1, 150_000, 75_000, true, true, 5),
    )

    /** Marks the conditions the shop and vendor cards should exercise on the test phone. */
    private data class Offering(
        val category: String,
        val opens: Int,
        val closes: Int,
        val price: Long,
        val secondPrice: Long,
        val secondAvailable: Boolean,
        val active: Boolean,
        val discount: Int,
    )

    /** Updates only fixtures owned by this seed and leaves other listings, products and reviews intact. */
    suspend fun seed(
        db: ShopDatabase, ref: ReferenceData, shopPrefix: String, vendorPrefix: String,
        products: List<String>, areas: List<String>,
    ): Pair<List<Long>, List<Long>> =
        db.withTransaction {
            val shops = db.dao()
            val vendors = db.vendors()
            val network = ref.network
            val city = ref.city.id
            require(products.size == offerings.size * 2 && areas.size == offerings.size)
            val stations = network.stations.filter {
                network.linesOf(it.id).isNotEmpty() && !network.isBrtStation(it.id)
            }
                .sortedBy { it.id }.take(offerings.size)
            require(stations.size == offerings.size)
            val existingShops = shops.summaries(null, OWNER).first().filter {
                it.ownerDevice == OWNER && (it.cityId == city || it.cityId.isEmpty() && it.stationId in network.stationById)
            }.associateBy { it.name }
            val existingVendors = vendors.list(OWNER).first().filter {
                it.ownerDevice == OWNER && (it.cityId == city ||
                        it.cityId.isEmpty() && it.stationIds.isNotEmpty() && it.stationIds.all(
                    network.stationById::containsKey
                ))
            }.associateBy { it.name }
            val shopIds = mutableListOf<Long>()
            val vendorIds = mutableListOf<Long>()
            stations.forEachIndexed { index, station ->
                val offering = offerings[index]
                val firstProduct = products[index * 2]
                val secondProduct = products[index * 2 + 1]
                val shopName = "$shopPrefix ${index + 1} test"
                val vendorName = "$vendorPrefix ${index + 1} test"
                val previous = existingShops[shopName]?.let { shops.shop(it.id).first() }
                val shop = (previous ?: ShopEntity(
                    stationId = station.id, name = shopName, category = offering.category,
                    opensMin = 0, closesMin = 0, ownerDevice = OWNER
                )).copy(
                    cityId = city,
                    category = offering.category,
                    opensMin = offering.opens * MINUTES_PER_HOUR,
                    closesMin = offering.closes * MINUTES_PER_HOUR,
                    active = offering.active,
                    walletDiscount = offering.discount,
                    location = areas[index],
                    status = ShopStatus.APPROVED,
                    ownerCode = "",
                )
                val shopId = if (previous == null) shops.insertShop(shop) else shop.id.also {
                    shops.updateShop(shop)
                }
                shopIds += shopId
                val existingProducts = shops.products(shopId).first().associateBy { it.name }
                listOf(
                    ProductEntity(shopId = shopId, name = firstProduct, price = offering.price),
                    ProductEntity(
                        shopId = shopId,
                        name = secondProduct,
                        price = offering.secondPrice,
                        available = offering.secondAvailable
                    ),
                ).forEach { product ->
                    val old = existingProducts[product.name]
                    if (old == null) shops.insertProduct(product) else shops.updateProduct(
                        old.copy(
                            price = product.price,
                            available = product.available
                        )
                    )
                }

                val oldVendor = existingVendors[vendorName]
                val vendor = (oldVendor ?: VendorEntity(
                    name = vendorName,
                    sells = "",
                    ownerDevice = OWNER,
                    ownerCode = ""
                )).copy(
                    cityId = city,
                    sells = "$firstProduct، $secondProduct",
                    area = areas[offerings.lastIndex - index],
                    stations = if (index == 0) "" else station.id.toString(),
                    lines = if (index == 0) "" else network.linesOf(station.id)
                        .joinToString(",") { it.id },
                    status = ShopStatus.APPROVED,
                    active = offering.active,
                    walletDiscount = offering.discount,
                    ownerCode = "",
                )
                vendorIds += if (oldVendor == null) vendors.insert(vendor) else vendor.id.also {
                    vendors.update(
                        vendor
                    )
                }
            }
            shopIds to vendorIds
        }
}
