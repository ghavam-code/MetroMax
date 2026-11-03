package ir.metroyab.data.shops

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalTime

/*
 * Shops inside metro stations. Sellers register their shop and products themselves;
 * passengers leave ratings. How a seller proves they own the shop is decided later, so
 * every shop starts unverified; and nothing is shown to passengers before an admin approved
 * it ([ShopStatus]). No server yet: the data lives on this phone, behind
 * [ShopRepository] so a shared backend can replace it without touching the screens.
 */

/** Review state of a registered shop: only approved shops are public. */
object ShopStatus {
    const val PENDING = "pending"
    const val APPROVED = "approved"
    const val REJECTED = "rejected"
}

object ShopCategory {
    val all = listOf("food", "cafe", "bakery", "books", "clothes", "accessories", "mobile", "pharmacy", "flowers", "other")
}

@Entity(tableName = "shop", indices = [Index("station_id")])
data class ShopEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "station_id") val stationId: Int,
    val name: String,
    val category: String,
    val description: String = "",
    /** Opening time, minutes after midnight (Tehran). */
    @ColumnInfo(name = "opens_min") val opensMin: Int,
    @ColumnInfo(name = "closes_min") val closesMin: Int,
    /** Where in the station: "سالن ورودی شمالی", "سکوی خط ۳" ... */
    val location: String = "",
    val phone: String = "",
    /** The install that registered the shop (the seller's phone). */
    @ColumnInfo(name = "owner_device") val ownerDevice: String,
    /** Seller identity checked (process to be defined). */
    val verified: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    /** [ShopStatus]; a new or edited shop waits for an admin. */
    @ColumnInfo(defaultValue = ShopStatus.PENDING) val status: String = ShopStatus.PENDING,
    /** Why an admin rejected it (shown to the owner). */
    @ColumnInfo(name = "review_note", defaultValue = "") val reviewNote: String = "",
    /** The owner's personal wallet code (user id): pay this shop by it. */
    @ColumnInfo(name = "owner_code", defaultValue = "") val ownerCode: String = "",
    /** The owner's real name (from the verified profile), shown beside the shop's name. */
    @ColumnInfo(name = "owner_name", defaultValue = "") val ownerName: String = "",
    /** The owner had verified their identity when saving (green star). */
    @ColumnInfo(name = "owner_verified", defaultValue = "0") val ownerVerified: Boolean = false,
    /** False while the owner paused it (holidays...): shown, but not payable. */
    @ColumnInfo(defaultValue = "1") val active: Boolean = true,
    /** Closed for good: the information stays, marked with a no-entry sign; never payable. */
    @ColumnInfo(defaultValue = "0") val removed: Boolean = false,
) {
    val payable: Boolean get() = active && !removed && status == ShopStatus.APPROVED && ownerCode.isNotEmpty()
    fun isOpenAt(time: LocalTime): Boolean {
        val m = time.hour * 60 + time.minute
        return if (opensMin <= closesMin) m in opensMin until closesMin else m >= opensMin || m < closesMin
    }
}

@Entity(
    tableName = "product",
    foreignKeys = [ForeignKey(ShopEntity::class, ["id"], ["shop_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("shop_id")],
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "shop_id") val shopId: Long,
    val name: String,
    /** Toman. */
    val price: Long,
    val description: String = "",
    val available: Boolean = true,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "review",
    foreignKeys = [ForeignKey(ShopEntity::class, ["id"], ["shop_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("shop_id")],
)
data class ReviewEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "shop_id") val shopId: Long,
    /** 1..5 */
    val rating: Int,
    val text: String,
    val author: String,
    @ColumnInfo(name = "author_device") val authorDevice: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)

/** A shop with what the list shows about it. */
data class ShopSummary(
    val id: Long,
    @ColumnInfo(name = "station_id") val stationId: Int,
    val name: String,
    val category: String,
    @ColumnInfo(name = "opens_min") val opensMin: Int,
    @ColumnInfo(name = "closes_min") val closesMin: Int,
    val location: String,
    val verified: Boolean,
    @ColumnInfo(name = "owner_device") val ownerDevice: String,
    val status: String,
    @ColumnInfo(name = "owner_code") val ownerCode: String,
    @ColumnInfo(name = "owner_name") val ownerName: String,
    @ColumnInfo(name = "owner_verified") val ownerVerified: Boolean,
    val active: Boolean,
    val removed: Boolean,
    val rating: Double?,
    val reviews: Int,
    val products: Int,
)

@Dao
interface ShopDao {
    /** Approved shops, plus the viewer's own in any state. */
    @Query("""SELECT s.id, s.station_id, s.name, s.category, s.opens_min, s.closes_min, s.location, s.verified, s.owner_device, s.status, s.owner_code,
              s.owner_name, s.owner_verified, s.active, s.removed,
              (SELECT AVG(rating) FROM review r WHERE r.shop_id = s.id) AS rating,
              (SELECT COUNT(*) FROM review r WHERE r.shop_id = s.id) AS reviews,
              (SELECT COUNT(*) FROM product p WHERE p.shop_id = s.id) AS products
              FROM shop s WHERE (:stationId IS NULL OR s.station_id = :stationId)
              AND (s.status = 'approved' OR s.owner_device = :me) ORDER BY s.name""")
    fun summaries(stationId: Int?, me: String): Flow<List<ShopSummary>>

    @Query("""SELECT s.id, s.station_id, s.name, s.category, s.opens_min, s.closes_min, s.location, s.verified, s.owner_device, s.status, s.owner_code,
              s.owner_name, s.owner_verified, s.active, s.removed,
              NULL AS rating, 0 AS reviews, (SELECT COUNT(*) FROM product p WHERE p.shop_id = s.id) AS products
              FROM shop s WHERE s.status = 'pending' ORDER BY s.created_at""")
    fun pending(): Flow<List<ShopSummary>>

    @Query("UPDATE shop SET status = :status, review_note = :note WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, note: String)

    @Query("SELECT station_id AS station, COUNT(*) AS n FROM shop WHERE status = 'approved' GROUP BY station_id")
    fun countsByStation(): Flow<List<StationCount>>

    @Query("SELECT COUNT(*) FROM review WHERE author_device = :me") suspend fun reviewsBy(me: String): Int
    @Query("SELECT COUNT(*) FROM shop WHERE owner_device = :me AND status = 'approved'") suspend fun approvedShopsOf(me: String): Int

    @Query("SELECT * FROM shop WHERE id = :id") fun shop(id: Long): Flow<ShopEntity?>
    /** The one shop a person may register. */
    @Query("SELECT * FROM shop WHERE owner_device = :me ORDER BY id LIMIT 1") fun mine(me: String): Flow<ShopEntity?>
    @Query("UPDATE shop SET active = :active WHERE id = :id AND owner_device = :me") suspend fun setActive(id: Long, me: String, active: Boolean)
    @Query("SELECT * FROM product WHERE shop_id = :shopId ORDER BY available DESC, name") fun products(shopId: Long): Flow<List<ProductEntity>>
    @Query("SELECT * FROM review WHERE shop_id = :shopId ORDER BY created_at DESC") fun reviews(shopId: Long): Flow<List<ReviewEntity>>

    @Insert suspend fun insertShop(shop: ShopEntity): Long
    @Update suspend fun updateShop(shop: ShopEntity)
    @Query("DELETE FROM shop WHERE id = :id") suspend fun deleteShop(id: Long)
    @Insert suspend fun insertProduct(product: ProductEntity): Long
    @Update suspend fun updateProduct(product: ProductEntity)
    @Query("DELETE FROM product WHERE id = :id") suspend fun deleteProduct(id: Long)
    @Insert suspend fun insertReview(review: ReviewEntity): Long
}

data class StationCount(val station: Int, val n: Int)

/**
 * A street vendor (in trains and stations): a person, not a shop, paid through the wallet
 * by their personal code. Public after an admin approved them, like shops.
 */
@Entity(tableName = "vendor")
data class VendorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** What they sell: "شارژر، هندزفری"... */
    val sells: String,
    /** Old single line (kept for the migration; see [lines]). */
    @ColumnInfo(name = "line_id") val lineId: String? = null,
    /** Lines they work on, comma-separated ids ("" = all lines). */
    @ColumnInfo(defaultValue = "") val lines: String = "",
    /** Up to [MAX_STATIONS] stations where they have a fixed spot, comma-separated ids. */
    @ColumnInfo(defaultValue = "") val stations: String = "",
    /** Where to find them: "واگن‌های خط ۴، صبح‌ها". */
    val area: String = "",
    @ColumnInfo(name = "owner_device") val ownerDevice: String,
    @ColumnInfo(name = "owner_code") val ownerCode: String,
    val status: String = ShopStatus.PENDING,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "owner_name", defaultValue = "") val ownerName: String = "",
    @ColumnInfo(name = "owner_verified", defaultValue = "0") val ownerVerified: Boolean = false,
    @ColumnInfo(defaultValue = "1") val active: Boolean = true,
    @ColumnInfo(defaultValue = "0") val removed: Boolean = false,
) {
    val lineIds: List<String> get() = (lines.split(',') + listOfNotNull(lineId)).filter { it.isNotBlank() }.distinct()
    val stationIds: List<Int> get() = stations.split(',').mapNotNull { it.trim().toIntOrNull() }
    val payable: Boolean get() = active && !removed && status == ShopStatus.APPROVED && ownerCode.isNotEmpty()

    /** Works on [line] (no lines given = everywhere). */
    fun worksOn(line: String?) = line == null || lineIds.isEmpty() || line in lineIds

    companion object {
        const val MAX_STATIONS = 10
    }
}

@Dao
interface VendorDao {
    /** Approved vendors, plus the viewer's own in any state. */
    @Query("SELECT * FROM vendor WHERE status = 'approved' OR owner_device = :me ORDER BY name")
    fun list(me: String): Flow<List<VendorEntity>>
    @Query("SELECT * FROM vendor WHERE owner_device = :me ORDER BY id LIMIT 1") fun mine(me: String): Flow<VendorEntity?>
    @Query("UPDATE vendor SET active = :active WHERE id = :id AND owner_device = :me") suspend fun setActive(id: Long, me: String, active: Boolean)
    @Query("SELECT * FROM vendor WHERE status = 'pending' ORDER BY created_at") fun pending(): Flow<List<VendorEntity>>
    @Insert suspend fun insert(v: VendorEntity): Long
    @Update suspend fun update(v: VendorEntity)
    @Query("DELETE FROM vendor WHERE id = :id") suspend fun delete(id: Long)
    @Query("UPDATE vendor SET status = :status WHERE id = :id") suspend fun setStatus(id: Long, status: String)
}

/** Suggestions, complaints and bug reports sent from the app (kept here as the user's history). */
@Entity(tableName = "feedback")
data class FeedbackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** suggestion | complaint | bug | other */
    val kind: String,
    val text: String,
    /** Optional way to reach the user back. */
    val contact: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    /** Delivered to the team (server later; for now through the share sheet). */
    val sent: Boolean = false,
)

@Dao
interface FeedbackDao {
    @Insert suspend fun insert(item: FeedbackEntity): Long
    @Query("UPDATE feedback SET sent = 1 WHERE id = :id") suspend fun markSent(id: Long)
    @Query("SELECT * FROM feedback ORDER BY created_at DESC") fun all(): Flow<List<FeedbackEntity>>
}

@Database(
    entities = [ShopEntity::class, ProductEntity::class, ReviewEntity::class, FeedbackEntity::class, VendorEntity::class],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
    ],
)
abstract class ShopDatabase : RoomDatabase() {
    abstract fun dao(): ShopDao
    abstract fun feedback(): FeedbackDao
    abstract fun vendors(): VendorDao

    companion object {
        fun open(context: Context): ShopDatabase =
            Room.databaseBuilder(context, ShopDatabase::class.java, "shops.db").build()
    }
}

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
    override suspend fun setActive(id: Long, me: String, active: Boolean) = dao().setActive(id, me, active)
    override fun products(shopId: Long) = dao().products(shopId)
    override fun reviews(shopId: Long) = dao().reviews(shopId)
    /** Every save (new or edited) goes back to the admins before it is public again. */
    override suspend fun saveShop(shop: ShopEntity): Long {
        val waiting = shop.copy(status = ShopStatus.PENDING, reviewNote = "")
        return if (shop.id == 0L) dao().insertShop(waiting) else shop.id.also { dao().updateShop(waiting) }
    }
    override suspend fun deleteShop(id: Long) = dao().deleteShop(id)
    override suspend fun saveProduct(product: ProductEntity) {
        if (product.id == 0L) dao().insertProduct(product) else dao().updateProduct(product.copy(updatedAt = System.currentTimeMillis()))
    }
    override suspend fun deleteProduct(id: Long) = dao().deleteProduct(id)
    override suspend fun addReview(review: ReviewEntity) {
        require(review.rating in 1..5)
        dao().insertReview(review)
    }
}
