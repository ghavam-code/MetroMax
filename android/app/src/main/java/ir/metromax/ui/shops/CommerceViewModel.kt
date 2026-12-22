@file:OptIn(ExperimentalCoroutinesApi::class)

package ir.metromax.ui.shops

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metromax.BuildConfig
import ir.metromax.data.shops.CommerceCities
import ir.metromax.data.shops.ProductEntity
import ir.metromax.data.shops.ReviewEntity
import ir.metromax.data.shops.ShopDiscount
import ir.metromax.data.shops.ShopEntity
import ir.metromax.data.shops.ShopReportEntity
import ir.metromax.data.shops.ShopReportKind
import ir.metromax.data.shops.ShopStatus
import ir.metromax.data.shops.VendorEntity
import ir.metromax.kyc.KycDoc
import ir.metromax.missions.MissionKind
import ir.metromax.model.City
import ir.metromax.profile.Access
import ir.metromax.profile.Feature
import ir.metromax.profile.Invites
import ir.metromax.profile.can
import ir.metromax.ui.MetroViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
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

    /** Holds public results inside the requested city, including older records without a stored city. */
    fun shops(stationId: Int?, city: City) = combine(
        deviceId.flatMapLatest { shopRepo.shops(stationId, it.orEmpty()) }, catalog,
    ) { list, known ->
        list.filter {
            CommerceCities.resolve(
                it.cityId,
                known,
                listOf(it.stationId)
            ) == city
        }
    }.flowOn(Dispatchers.Default)

    fun shop(id: Long) = shopRepo.shop(id)
    fun products(shopId: Long) = shopRepo.products(shopId)
    fun reviews(shopId: Long) = shopRepo.reviews(shopId)

    /**
     * Saves the user's shop. Only a verified person may register, one shop and one stall at most; the owner's
     * real name and verification go with it.
     */
    fun saveShop(shop: ShopEntity, city: City, onSaved: (Long) -> Unit) {
        val p = profile.value
        // A shop is registered by access level 3: Pro, verified, national card and business licence handed in.
        if (!p.can(Feature.REGISTER_SHOP)) return
        viewModelScope.launch {
            val me = deviceIdOrEmpty()
            val existing = shopRepo.mine(me).first()
            val savedCity = existing?.let {
                CommerceCities.resolve(
                    it.cityId,
                    catalog.value,
                    listOf(it.stationId)
                )
            }
            if (!maySave(
                    shop.id,
                    existing?.id,
                    savedCity,
                    city,
                    listOf(shop.stationId)
                )
            ) return@launch
            onSaved(
                shopRepo.saveShop(
                    shop.copy(
                        ownerDevice = me, ownerCode = session.userCode.value.orEmpty(),
                        ownerName = p.displayName, ownerVerified = p.verified, cityId = city.id,
                    )
                )
            )
        }
    }

    /** The user's own shop and stall (one of each at most). */
    val myShop get() = deviceId.flatMapLatest { id -> id?.let(shopRepo::mine) ?: flowOf(null) }
    val myVendor get() = deviceId.flatMapLatest { id -> id?.let(vendorRepo::mine) ?: flowOf(null) }

    /** Temporarily closes or reopens the user's shop / stall (no delete for now). */
    fun setShopActive(id: Long, active: Boolean) {
        viewModelScope.launch { shopRepo.setActive(id, deviceIdOrEmpty(), active) }
    }

    fun setVendorActive(id: Long, active: Boolean) {
        viewModelScope.launch { vendorRepo.setActive(id, deviceIdOrEmpty(), active) }
    }

    /** Only a role that may register a shop (or a stall) sets its wallet discount; it is not a new submission, so nothing goes back to review. */
    fun setShopDiscount(id: Long, percent: Int) {
        if (!profile.value.can(Feature.SHOP_DISCOUNT)) return
        viewModelScope.launch { shopRepo.setDiscount(id, deviceIdOrEmpty(), percent) }
    }

    fun setVendorDiscount(id: Long, percent: Int) {
        if (!profile.value.can(Feature.VENDOR_DISCOUNT) || !ShopDiscount.valid(percent)) return
        viewModelScope.launch { vendorRepo.setDiscount(id, deviceIdOrEmpty(), percent) }
    }

    fun deleteShop(id: Long) {
        viewModelScope.launch { shopRepo.deleteShop(id) }
    }

    fun saveProduct(product: ProductEntity) {
        viewModelScope.launch { shopRepo.saveProduct(product) }
    }

    fun deleteProduct(id: Long) {
        viewModelScope.launch { shopRepo.deleteProduct(id) }
    }

    fun addReview(shopId: Long, rating: Int, text: String) {
        val me = deviceIdOrEmpty()
        viewModelScope.launch {
            shopRepo.addReview(
                ReviewEntity(
                    shopId = shopId, rating = rating, text = text,
                    author = ir.metromax.data.settings.AppLocale.localized(getApplication())
                        .getString(ir.metromax.R.string.chat_guest_name, me.take(4)),
                    authorDevice = me
                )
            )
        }
    }

    // --- Street vendors ---

    /** A vendor with no specific line still belongs to just the city of registration. */
    fun vendors(lineId: String?, city: City) = combine(
        deviceId.flatMapLatest { vendorRepo.list(it.orEmpty()) }, catalog,
    ) { list, known ->
        list.filter {
            it.worksOn(lineId) && CommerceCities.resolve(
                it.cityId,
                known,
                it.stationIds,
                it.lineIds
            ) == city
        }
    }

    /** New or edited: back to the admins before it is public. */
    fun saveVendor(v: VendorEntity, city: City, onSaved: () -> Unit) {
        val code = session.userCode.value ?: return
        val p = profile.value
        // A stall is registered by access level 2: Pro, verified and the national card handed in.
        if (!p.can(Feature.REGISTER_VENDOR)) return
        viewModelScope.launch {
            val me = deviceIdOrEmpty()
            val existing = vendorRepo.mine(me).first()
            val savedCity = existing?.let {
                CommerceCities.resolve(
                    it.cityId,
                    catalog.value,
                    it.stationIds,
                    it.lineIds
                )
            }
            if (!maySave(
                    v.id,
                    existing?.id,
                    savedCity,
                    city,
                    v.stationIds,
                    v.lineIds
                )
            ) return@launch
            val waiting = v.copy(
                ownerDevice = me, ownerCode = code, status = ShopStatus.PENDING,
                ownerName = p.displayName, ownerVerified = p.verified, cityId = city.id,
                stations = v.stationIds.take(VendorEntity.MAX_STATIONS).joinToString(","),
            )
            if (v.id == 0L) vendorRepo.insert(waiting) else vendorRepo.update(waiting)
            onSaved()
        }
    }

    /** Rejects a stale form or a city change on an existing listing before touching Room. */
    private fun maySave(
        id: Long,
        existing: Long?,
        savedCity: City?,
        city: City,
        stations: List<Int>,
        lines: List<String> = emptyList()
    ): Boolean {
        val current = reference.value ?: return false
        if ((id == 0L && existing != null) || (id != 0L && id != existing)) return false
        if (city != (savedCity ?: current.city)) return false
        val network =
            if (current.city == city) current.network else catalog.value?.cityNetwork(city)
                ?: return false
        return CommerceCities.accepts(network, stations, lines)
    }

    // --- Admin review ---

    val pendingShops get() = shopRepo.pending()
    val pendingVendors get() = vendorRepo.pending()

    fun reviewShop(id: Long, approve: Boolean, note: String = "") {
        if (!isAdmin.value) return
        viewModelScope.launch {
            val shop = shopRepo.shop(id).first()
            shopRepo.review(id, approve, note)
            if (approve && shop != null) creditInviter(shop.invitedBy, shop.ownerDevice, "shop:$id")
        }
    }

    fun reviewVendor(id: Long, approve: Boolean) {
        if (!isAdmin.value) return
        viewModelScope.launch {
            val vendor = vendorRepo.byId(id)
            vendorRepo.setStatus(id, if (approve) ShopStatus.APPROVED else ShopStatus.REJECTED)
            if (approve && vendor != null) creditInviter(
                vendor.invitedBy,
                vendor.ownerDevice,
                "vendor:$id"
            )
        }
    }

    /**
     * The seller was approved: whoever brought them in earns the "invite a seller" mission. Today that counts only
     * when the inviter is this phone's user (an admin and an inviter on one phone); with the server it reaches any phone.
     */
    private fun creditInviter(invitedBy: String, ownerDevice: String, eventId: String) {
        val me = deviceIdOrEmpty()
        if (invitedBy.isBlank() || ownerDevice == me || invitedBy != Invites.codeFor(me)) return
        container.missions.record(MissionKind.SELLER_INVITE_APPROVED, eventId)
    }

    /** The seller's documents are on this phone (an admin who is also the seller, in development); else they come with the server. */
    fun docsOnThisPhone(ownerDevice: String): Boolean =
        ownerDevice == deviceIdOrEmpty() && container.kyc.exists(KycDoc.ID_CARD)

    /**
     * Development only: with no account server configured, an admin phone can mark its own mobile and national code
     * as verified, to try the screens that need level 1. It disappears the moment a server address is set.
     */
    val devToolsAvailable: Boolean get() = BuildConfig.ACCOUNT_API_URL.isBlank()

    /** Development only: behave as [access] (null: as the real one), to see what each sees. */
    fun devSetLevel(access: Access?) {
        if (!isAdmin.value || !devToolsAvailable) return
        session.updateProfile { it.copy(devLevel = access?.encoded().orEmpty()) }
    }

    fun devInviteeJoined() {
        if (!isAdmin.value || !devToolsAvailable) return
        viewModelScope.launch {
            container.inviteRewards.onInviteeJoined(
                ir.metromax.data.settings.AppLocale.localized(getApplication())
                    .getString(ir.metromax.R.string.dev_test_friend),
                "dev:${System.currentTimeMillis()}"
            )
        }
    }

    fun devInviteeBought() {
        if (!isAdmin.value || !devToolsAvailable) return
        viewModelScope.launch {
            container.inviteRewards.onInviteeBoughtPro(
                ir.metromax.data.settings.AppLocale.localized(getApplication())
                    .getString(ir.metromax.R.string.dev_test_friend),
                "dev:${System.currentTimeMillis()}"
            )
        }
    }

    // --- Shops reported by users

    private val reports = container.shopReports
    val pendingReports get() = reports.pending()

    /** A shop that stands in a station but is not in the app: waits for an admin to check it. */
    fun reportShop(name: String, stationId: Int, note: String, kind: String = ShopReportKind.SHOP) {
        if (!profile.value.can(Feature.MISSION_REPORT_SHOP) || name.isBlank()) return
        viewModelScope.launch {
            reports.insert(
                ShopReportEntity(
                    name = name.trim(),
                    stationId = stationId,
                    note = note.trim(),
                    reporterDevice = deviceIdOrEmpty(),
                    kind = kind
                )
            )
        }
    }

    fun reviewReport(id: Long, approve: Boolean, note: String = "") {
        if (!isAdmin.value) return
        viewModelScope.launch {
            val report = reports.get(id) ?: return@launch
            reports.setStatus(id, if (approve) ShopStatus.APPROVED else ShopStatus.REJECTED, note)
            // The reporter earns the mission when an admin confirms the shop is real.
            if (approve && report.reporterDevice == deviceIdOrEmpty()) {
                val earned =
                    if (report.kind == ShopReportKind.PLACE) MissionKind.PLACE_REPORT_APPROVED else MissionKind.SHOP_REPORT_APPROVED
                container.missions.record(earned, "report:$id")
            }
        }
    }
}
