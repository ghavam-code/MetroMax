package ir.metromax.data.shops

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import ir.metromax.data.crypto.EncryptedDatabases.encrypted
import kotlinx.coroutines.flow.Flow

@Dao
interface ShopDao {
    /** Approved shops, plus the viewer's own in any state. */
    @Query(
        """SELECT s.id, s.station_id, s.name, s.category, s.opens_min, s.closes_min, s.location, s.verified, s.owner_device, s.status, s.owner_code,
              s.owner_name, s.owner_verified, s.active, s.removed, s.wallet_discount, s.city_id,
              (SELECT AVG(rating) FROM review r WHERE r.shop_id = s.id) AS rating,
              (SELECT COUNT(*) FROM review r WHERE r.shop_id = s.id) AS reviews,
              (SELECT COUNT(*) FROM product p WHERE p.shop_id = s.id) AS products
              FROM shop s WHERE (:stationId IS NULL OR s.station_id = :stationId)
              AND (s.status = 'approved' OR s.owner_device = :me) ORDER BY s.name"""
    )
    fun summaries(stationId: Int?, me: String): Flow<List<ShopSummary>>

    @Query(
        """SELECT s.id, s.station_id, s.name, s.category, s.opens_min, s.closes_min, s.location, s.verified, s.owner_device, s.status, s.owner_code,
              s.owner_name, s.owner_verified, s.active, s.removed, s.wallet_discount, s.city_id,
              NULL AS rating, 0 AS reviews, (SELECT COUNT(*) FROM product p WHERE p.shop_id = s.id) AS products
              FROM shop s WHERE s.status = 'pending' ORDER BY s.created_at"""
    )
    fun pending(): Flow<List<ShopSummary>>

    @Query("UPDATE shop SET status = :status, review_note = :note WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, note: String)

    @Query("SELECT station_id AS station, COUNT(*) AS n FROM shop WHERE status = 'approved' GROUP BY station_id")
    fun countsByStation(): Flow<List<StationCount>>

    @Query("SELECT COUNT(*) FROM review WHERE author_device = :me")
    suspend fun reviewsBy(me: String): Int
    @Query("SELECT COUNT(*) FROM shop WHERE owner_device = :me AND status = 'approved'")
    suspend fun approvedShopsOf(me: String): Int

    @Query("SELECT * FROM shop WHERE id = :id")
    fun shop(id: Long): Flow<ShopEntity?>

    /** The one shop a person may register. */
    @Query("SELECT * FROM shop WHERE owner_device = :me ORDER BY id LIMIT 1")
    fun mine(me: String): Flow<ShopEntity?>
    @Query("UPDATE shop SET active = :active WHERE id = :id AND owner_device = :me")
    suspend fun setActive(id: Long, me: String, active: Boolean)

    /** Only the owner changes it, and it is not a new submission: an approved shop stays approved. */
    @Query("UPDATE shop SET wallet_discount = :percent WHERE id = :id AND owner_device = :me")
    suspend fun setDiscount(id: Long, me: String, percent: Int)

    /** The wallet discount of the approved, open shop whose owner has this wallet code (null: none). */
    @Query("SELECT wallet_discount FROM shop WHERE owner_code = :code AND status = 'approved' AND active = 1 AND removed = 0 LIMIT 1")
    suspend fun discountOfCode(code: String): Int?
    @Query("SELECT * FROM product WHERE shop_id = :shopId ORDER BY available DESC, name")
    fun products(shopId: Long): Flow<List<ProductEntity>>
    @Query("SELECT * FROM review WHERE shop_id = :shopId ORDER BY created_at DESC")
    fun reviews(shopId: Long): Flow<List<ReviewEntity>>

    @Insert
    suspend fun insertShop(shop: ShopEntity): Long
    @Update
    suspend fun updateShop(shop: ShopEntity)
    @Query("DELETE FROM shop WHERE id = :id")
    suspend fun deleteShop(id: Long)
    @Insert
    suspend fun insertProduct(product: ProductEntity): Long
    @Update
    suspend fun updateProduct(product: ProductEntity)
    @Query("DELETE FROM product WHERE id = :id")
    suspend fun deleteProduct(id: Long)
    @Insert
    suspend fun insertReview(review: ReviewEntity): Long
}

@Dao
interface VendorDao {
    /** Approved vendors, plus the viewer's own in any state. */
    @Query("SELECT * FROM vendor WHERE status = 'approved' OR owner_device = :me ORDER BY name")
    fun list(me: String): Flow<List<VendorEntity>>
    @Query("SELECT * FROM vendor WHERE owner_device = :me ORDER BY id LIMIT 1")
    fun mine(me: String): Flow<VendorEntity?>
    @Query("SELECT * FROM vendor WHERE id = :id")
    suspend fun byId(id: Long): VendorEntity?
    @Query("UPDATE vendor SET active = :active WHERE id = :id AND owner_device = :me")
    suspend fun setActive(id: Long, me: String, active: Boolean)
    @Query("UPDATE vendor SET wallet_discount = :percent WHERE id = :id AND owner_device = :me")
    suspend fun setDiscount(id: Long, me: String, percent: Int)
    @Query("SELECT wallet_discount FROM vendor WHERE owner_code = :code AND status = 'approved' AND active = 1 AND removed = 0 LIMIT 1")
    suspend fun discountOfCode(code: String): Int?
    @Query("SELECT * FROM vendor WHERE status = 'pending' ORDER BY created_at")
    fun pending(): Flow<List<VendorEntity>>
    @Insert
    suspend fun insert(v: VendorEntity): Long
    @Update
    suspend fun update(v: VendorEntity)
    @Query("DELETE FROM vendor WHERE id = :id")
    suspend fun delete(id: Long)
    @Query("UPDATE vendor SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)
}

@Dao
interface ShopReportDao {
    @Insert
    suspend fun insert(r: ShopReportEntity): Long
    @Query("SELECT * FROM shop_report WHERE status = 'pending' ORDER BY created_at")
    fun pending(): Flow<List<ShopReportEntity>>
    @Query("SELECT * FROM shop_report WHERE reporter_device = :me ORDER BY created_at DESC")
    fun mine(me: String): Flow<List<ShopReportEntity>>
    @Query("SELECT * FROM shop_report WHERE id = :id")
    suspend fun get(id: Long): ShopReportEntity?
    @Query("UPDATE shop_report SET status = :status, review_note = :note WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, note: String)
}

@Dao
interface FeedbackDao {
    @Insert
    suspend fun insert(item: FeedbackEntity): Long
    @Query("UPDATE feedback SET sent = 1 WHERE id = :id")
    suspend fun markSent(id: Long)
    @Query("SELECT * FROM feedback ORDER BY created_at DESC")
    fun all(): Flow<List<FeedbackEntity>>
}

@Database(
    entities = [ShopEntity::class, ProductEntity::class, ReviewEntity::class, FeedbackEntity::class, VendorEntity::class, ShopReportEntity::class],
    version = 8,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(
            from = 3,
            to = 4
        ), AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(
            from = 7,
            to = 8
        ),
    ],
)
abstract class ShopDatabase : RoomDatabase() {
    abstract fun dao(): ShopDao
    abstract fun feedback(): FeedbackDao
    abstract fun vendors(): VendorDao
    abstract fun reports(): ShopReportDao

    companion object {
        fun open(context: Context): ShopDatabase =
            Room.databaseBuilder(context, ShopDatabase::class.java, "shops.db").encrypted(context)
                .build()
    }
}
