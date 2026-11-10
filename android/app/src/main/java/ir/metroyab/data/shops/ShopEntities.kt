package ir.metroyab.data.shops

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalTime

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

data class StationCount(val station: Int, val n: Int)
