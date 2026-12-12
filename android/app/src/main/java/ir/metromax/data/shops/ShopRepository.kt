package ir.metromax.data.shops

import kotlinx.coroutines.flow.Flow

/** What the screens use; local today, a shared server later. */
interface ShopRepository {
    /** False while shops and reviews exist only on this phone. */
    val shared: Boolean

    /** Public list: approved shops, plus [me]'s own (pending or rejected) ones. */
    fun shops(stationId: Int?, me: String): Flow<List<ShopSummary>>

    /** Waiting for an admin. */
    fun pending(): Flow<List<ShopSummary>>
    suspend fun review(id: Long, approve: Boolean, note: String = "")
    suspend fun reviewsBy(me: String): Int
    suspend fun approvedShopsOf(me: String): Int
    fun countsByStation(): Flow<List<StationCount>>
    fun shop(id: Long): Flow<ShopEntity?>
    fun mine(me: String): Flow<ShopEntity?>
    suspend fun setActive(id: Long, me: String, active: Boolean)

    /** The seller's own wallet discount (percent from [ShopDiscount.OPTIONS]); false when refused. */
    suspend fun setDiscount(id: Long, me: String, percent: Int): Boolean
    suspend fun discountOfCode(code: String): Int?
    fun products(shopId: Long): Flow<List<ProductEntity>>
    fun reviews(shopId: Long): Flow<List<ReviewEntity>>
    suspend fun saveShop(shop: ShopEntity): Long
    suspend fun deleteShop(id: Long)
    suspend fun saveProduct(product: ProductEntity)
    suspend fun deleteProduct(id: Long)
    suspend fun addReview(review: ReviewEntity)
}

class LocalShopRepository(private val dao: () -> ShopDao) : ShopRepository {
    override val shared = false
    override fun shops(stationId: Int?, me: String) = dao().summaries(stationId, me)
    override fun pending() = dao().pending()
    override suspend fun review(id: Long, approve: Boolean, note: String) =
        dao().setStatus(id, if (approve) ShopStatus.APPROVED else ShopStatus.REJECTED, note)

    override suspend fun reviewsBy(me: String) = dao().reviewsBy(me)
    override suspend fun approvedShopsOf(me: String) = dao().approvedShopsOf(me)
    override fun countsByStation() = dao().countsByStation()
    override fun shop(id: Long) = dao().shop(id)
    override fun mine(me: String) = dao().mine(me)
    override suspend fun setActive(id: Long, me: String, active: Boolean) =
        dao().setActive(id, me, active)

    override suspend fun setDiscount(id: Long, me: String, percent: Int): Boolean {
        if (!ShopDiscount.valid(percent)) return false
        dao().setDiscount(id, me, percent)
        return true
    }

    override suspend fun discountOfCode(code: String) = dao().discountOfCode(code)
    override fun products(shopId: Long) = dao().products(shopId)
    override fun reviews(shopId: Long) = dao().reviews(shopId)

    /** Every save (new or edited) goes back to the admins before it is public again. */
    override suspend fun saveShop(shop: ShopEntity): Long {
        val waiting = shop.copy(status = ShopStatus.PENDING, reviewNote = "")
        return if (shop.id == 0L) dao().insertShop(waiting) else shop.id.also {
            dao().updateShop(
                waiting
            )
        }
    }

    override suspend fun deleteShop(id: Long) = dao().deleteShop(id)
    override suspend fun saveProduct(product: ProductEntity) {
        if (product.id == 0L) dao().insertProduct(product) else dao().updateProduct(
            product.copy(
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    override suspend fun deleteProduct(id: Long) = dao().deleteProduct(id)
    override suspend fun addReview(review: ReviewEntity) {
        require(review.rating in 1..5)
        dao().insertReview(review)
    }
}
