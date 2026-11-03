@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ir.metroyab.ui.shops

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metroyab.data.shops.ProductEntity
import ir.metroyab.data.shops.ReviewEntity
import ir.metroyab.data.shops.ShopEntity
import ir.metroyab.data.shops.ShopStatus
import ir.metroyab.data.shops.VendorEntity
import ir.metroyab.ui.MetroViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Shops and street vendors in the stations: browsing, the user's own, and admin review. */
class CommerceViewModel(application: Application) : MetroViewModel(application) {
    private val shopRepo = container.shops
    private val vendorRepo = container.vendors

    /** Shops per station (for badges on the guide). */
    val shopCounts: StateFlow<Map<Int, Int>> = shopRepo.countsByStation()
        .map { list -> list.associate { it.station to it.n } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val shopsShared: Boolean get() = shopRepo.shared

    fun shops(stationId: Int?) = shopRepo.shops(stationId, deviceIdOrEmpty())
    fun shop(id: Long) = shopRepo.shop(id)
    fun products(shopId: Long) = shopRepo.products(shopId)
    fun reviews(shopId: Long) = shopRepo.reviews(shopId)

    /**
     * Saves the user's shop. Only a verified person may register, one shop and one stall at most; the owner's
     * real name and verification go with it.
     */
    fun saveShop(shop: ShopEntity, onSaved: (Long) -> Unit) {
        val p = profile.value
        if (!p.verified) return
        viewModelScope.launch {
            val me = deviceIdOrEmpty()
            if (shop.id == 0L && shopRepo.mine(me).first() != null) return@launch
            onSaved(shopRepo.saveShop(shop.copy(
                ownerDevice = me, ownerCode = session.userCode.value.orEmpty(),
                ownerName = p.displayName, ownerVerified = p.verified,
            )))
        }
    }

    /** The user's own shop and stall (one of each at most). */
    val myShop get() = deviceId.flatMapLatest { id -> id?.let(shopRepo::mine) ?: flowOf(null) }
    val myVendor get() = deviceId.flatMapLatest { id -> id?.let(vendorRepo::mine) ?: flowOf(null) }

    /** Temporarily closes or reopens the user's shop / stall (no delete for now). */
    fun setShopActive(id: Long, active: Boolean) { viewModelScope.launch { shopRepo.setActive(id, deviceIdOrEmpty(), active) } }
    fun setVendorActive(id: Long, active: Boolean) { viewModelScope.launch { vendorRepo.setActive(id, deviceIdOrEmpty(), active) } }

    fun deleteShop(id: Long) { viewModelScope.launch { shopRepo.deleteShop(id) } }
    fun saveProduct(product: ProductEntity) { viewModelScope.launch { shopRepo.saveProduct(product) } }
    fun deleteProduct(id: Long) { viewModelScope.launch { shopRepo.deleteProduct(id) } }

    fun addReview(shopId: Long, rating: Int, text: String) {
        val me = deviceIdOrEmpty()
        viewModelScope.launch {
            shopRepo.addReview(ReviewEntity(shopId = shopId, rating = rating, text = text,
                author = "مسافر " + me.take(4), authorDevice = me))
        }
    }

    // --- Street vendors ---

    fun vendors(lineId: String?) = vendorRepo.list(deviceIdOrEmpty()).map { list -> list.filter { it.worksOn(lineId) } }

    /** New or edited: back to the admins before it is public. */
    fun saveVendor(v: VendorEntity) {
        val code = session.userCode.value ?: return
        val p = profile.value
        if (!p.verified) return
        viewModelScope.launch {
            val me = deviceIdOrEmpty()
            if (v.id == 0L && vendorRepo.mine(me).first() != null) return@launch
            val waiting = v.copy(
                ownerDevice = me, ownerCode = code, status = ShopStatus.PENDING,
                ownerName = p.displayName, ownerVerified = p.verified,
                stations = v.stationIds.take(VendorEntity.MAX_STATIONS).joinToString(","),
            )
            if (v.id == 0L) vendorRepo.insert(waiting) else vendorRepo.update(waiting)
        }
    }

    // --- Admin review ---

    val pendingShops get() = shopRepo.pending()
    val pendingVendors get() = vendorRepo.pending()

    fun reviewShop(id: Long, approve: Boolean, note: String = "") {
        if (!isAdmin.value) return
        viewModelScope.launch { shopRepo.review(id, approve, note) }
    }

    fun reviewVendor(id: Long, approve: Boolean) {
        if (!isAdmin.value) return
        viewModelScope.launch { vendorRepo.setStatus(id, if (approve) ShopStatus.APPROVED else ShopStatus.REJECTED) }
    }
}
