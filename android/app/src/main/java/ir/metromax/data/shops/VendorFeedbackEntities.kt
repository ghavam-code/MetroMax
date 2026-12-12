package ir.metromax.data.shops

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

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
    /** Percent off for customers who pay with the wallet ([ShopDiscount.OPTIONS]); the seller sets it, apart from the admin's review. */
    @ColumnInfo(name = "wallet_discount", defaultValue = "0") val walletDiscount: Int = 0,
    /** Invite code of the user who brought this seller in. */
    @ColumnInfo(name = "invited_by", defaultValue = "") val invitedBy: String = "",
    @ColumnInfo(name = "city_id", defaultValue = "") val cityId: String = "",
) {
    val lineIds: List<String>
        get() = (lines.split(',') + listOfNotNull(lineId)).filter { it.isNotBlank() }.distinct()
    val stationIds: List<Int> get() = stations.split(',').mapNotNull { it.trim().toIntOrNull() }
    val payable: Boolean get() = active && !removed && status == ShopStatus.APPROVED && ownerCode.isNotEmpty()

    /** Works on [line] (no lines given = everywhere). */
    fun worksOn(line: String?) = line == null || lineIds.isEmpty() || line in lineIds

    companion object {
        const val MAX_STATIONS = 10
    }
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
