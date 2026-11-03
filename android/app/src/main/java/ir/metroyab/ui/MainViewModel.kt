@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ir.metroyab.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.metroyab.BuildConfig
import ir.metroyab.chat.ChatRoom
import ir.metroyab.data.guide.GuideData
import ir.metroyab.data.shops.ProductEntity
import ir.metroyab.data.shops.ReviewEntity
import ir.metroyab.data.shops.ShopEntity
import ir.metroyab.profile.AccountResult
import ir.metroyab.profile.AccountService
import ir.metroyab.profile.AdminAccess
import ir.metroyab.profile.Invites
import ir.metroyab.profile.ProPlan
import ir.metroyab.profile.ProPlans
import ir.metroyab.data.shops.ShopStatus
import ir.metroyab.data.shops.VendorEntity
import ir.metroyab.wallet.TransitCard
import ir.metroyab.wallet.UserCode
import ir.metroyab.wallet.WalletResult
import ir.metroyab.wallet.WalletService
import ir.metroyab.data.shops.FeedbackEntity
import ir.metroyab.quiz.QuizMaker
import ir.metroyab.quiz.QuizQuestion
import ir.metroyab.tracking.TrackingController
import ir.metroyab.profile.ProIcon
import ir.metroyab.profile.Profile
import ir.metroyab.profile.RideStats
import ir.metroyab.schedule.TehranClock
import ir.metroyab.MetroApp
import ir.metroyab.data.journal.JournalStats
import ir.metroyab.data.journal.MarkKind
import ir.metroyab.data.reference.ReferenceData
import ir.metroyab.data.settings.AppSettings
import ir.metroyab.engine.Trip
import ir.metroyab.schedule.ScheduleAdvisor
import ir.metroyab.tracking.TrackingMode
import ir.metroyab.tracking.TrackingState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/** One-off results the UI reacts to (snackbar, share sheet). */
sealed interface UiEvent {
    data class Exported(val file: File) : UiEvent
    data object NothingToExport : UiEvent
    data class Deleted(val sessions: Int) : UiEvent
}

/** Shared by all tabs: exposes app state and forwards user actions. */
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as MetroApp).container

    private val _reference = MutableStateFlow<ReferenceData?>(null)
    val reference: StateFlow<ReferenceData?> = _reference.asStateFlow()

    val tracking: StateFlow<TrackingState> = container.tracking.state
    val trip: StateFlow<Trip?> = container.tracking.trip

    val settings: StateFlow<AppSettings> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** Timetable calculations for screens that are not tracking (trip preview, tapped station). */
    val advisor: StateFlow<ScheduleAdvisor?> = _reference
        .map { ref -> ref?.takeIf { !it.timetable.isEmpty }?.let { ScheduleAdvisor(it.network, it.timetable) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val journalStats: StateFlow<JournalStats?> =
        container.journal.stats.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _deviceId = MutableStateFlow<String?>(null)
    val deviceId: StateFlow<String?> = _deviceId.asStateFlow()

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val appVersion: String = BuildConfig.VERSION_NAME

    init {
        viewModelScope.launch { container.settings.migrate() }
        viewModelScope.launch { _reference.value = container.reference.get() }
        viewModelScope.launch { _deviceId.value = container.settings.deviceId() }
    }

    fun startTracking(mode: TrackingMode = TrackingMode.TRIP) = container.tracking.start(mode)

    /** Was a ride being tracked when the survey started (stopping the survey resumes it). */
    private var rideBeforeSurvey = false

    fun startSurvey() {
        rideBeforeSurvey = tracking.value.running && tracking.value.mode == TrackingMode.TRIP
        container.tracking.start(TrackingMode.SURVEY)
    }

    /** Ends data collection only: a ride that was being tracked goes on (separate switches). */
    fun stopSurvey() {
        if (rideBeforeSurvey) container.tracking.start(TrackingMode.TRIP) else container.tracking.stop()
        rideBeforeSurvey = false
    }
    fun stopTracking() = container.tracking.stop()
    fun stopAlarm() = container.tracking.stopAlarm()

    fun startTrip(destinationId: Int, originId: Int?) {
        // setTrip also starts the tracking service when it is not running yet. The origin
        // only steers the estimate; it is not recorded as survey data (often picked at home).
        container.tracking.setTrip(Trip(destinationId, settings.value.alarmStopsBefore, originId))
    }

    fun cancelTrip() = container.tracking.setTrip(null)

    fun mark(stationId: Int, kind: String = MarkKind.ARRIVED, lineId: String? = null) =
        container.tracking.mark(stationId, kind, lineId)

    fun feedback(stationId: Int, correct: Boolean, correctedStationId: Int? = null) =
        container.tracking.feedback(stationId, correct, correctedStationId)

    fun note(text: String) = container.tracking.note(text)

    // --- Station guide and shops ---

    private val _guide = MutableStateFlow<GuideData?>(null)
    val guide: StateFlow<GuideData?> = _guide.asStateFlow()

    init {
        // Here, not in the first init block: properties initialise in declaration order.
        viewModelScope.launch { _guide.value = runCatching { container.guide.get() }.getOrNull() }
    }

    /** Shops per station (for badges on the guide). */
    val shopCounts: StateFlow<Map<Int, Int>> = container.shops.countsByStation()
        .map { list -> list.associate { it.station to it.n } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val shopsShared: Boolean get() = container.shops.shared

    fun shops(stationId: Int?) = container.shops.shops(stationId, deviceIdOrEmpty())
    val pendingShops get() = container.shops.pending()

    fun reviewShop(id: Long, approve: Boolean, note: String = "") {
        if (!isAdmin.value) return
        viewModelScope.launch { container.shops.review(id, approve, note) }
    }
    fun shop(id: Long) = container.shops.shop(id)
    fun products(shopId: Long) = container.shops.products(shopId)
    fun reviews(shopId: Long) = container.shops.reviews(shopId)
    fun deviceIdOrEmpty(): String = deviceId.value.orEmpty()

    /**
     * Saves the user's shop. Only a verified person may register, one shop and one stall at most; the owner's
     * real name and verification go with it.
     */
    fun saveShop(shop: ShopEntity, onSaved: (Long) -> Unit) {
        val p = profile.value
        if (!p.verified) return
        viewModelScope.launch {
            val me = deviceIdOrEmpty()
            if (shop.id == 0L && container.shops.mine(me).first() != null) return@launch
            onSaved(container.shops.saveShop(shop.copy(
                ownerDevice = me, ownerCode = userCode.value.orEmpty(),
                ownerName = p.displayName, ownerVerified = p.verified,
            )))
        }
    }

    /** The user's own shop and stall (one of each at most). */
    val myShop get() = _deviceId.flatMapLatest { id -> id?.let(container.shops::mine) ?: flowOf(null) }
    val myVendor get() = _deviceId.flatMapLatest { id -> id?.let(container.vendors::mine) ?: flowOf(null) }

    /** Temporarily closes or reopens the user's shop / stall (no delete for now). */
    fun setShopActive(id: Long, active: Boolean) { viewModelScope.launch { container.shops.setActive(id, deviceIdOrEmpty(), active) } }
    fun setVendorActive(id: Long, active: Boolean) { viewModelScope.launch { container.vendors.setActive(id, deviceIdOrEmpty(), active) } }

    // --- Profile, Pro, competition ---

    val profile: StateFlow<Profile> = container.profile.profile
        .stateIn(viewModelScope, SharingStarted.Eagerly, Profile())
    val isAdmin: StateFlow<Boolean> = _deviceId.map { AdminAccess.isAdmin(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val accountOnline: Boolean get() = container.account.online

    private val _stats = MutableStateFlow(RideStats())
    val stats: StateFlow<RideStats> = _stats.asStateFlow()

    /**
     * The home-screen icon follows the subscription. Switched only when the app leaves the
     * screen: some launchers close the app when its launcher entry changes (Honor, Nov 2026).
     */
    fun applyLauncherIcon() {
        runCatching { ProIcon.apply(getApplication(), profile.value.isPro()) }
    }

    /** Recounts the competition points (rides, stations, data, notes, reviews, shops). */
    fun refreshStats() {
        viewModelScope.launch {
            val me = deviceIdOrEmpty()
            _stats.value = container.journal.rideStats().copy(
                reviews = container.shops.reviewsBy(me),
                shops = container.shops.approvedShopsOf(me),
                quizPoints = profile.value.quizPoints,
            )
        }
    }

    fun updateProfile(transform: (Profile) -> Profile) { viewModelScope.launch { container.profile.update(transform) } }

    /** Runs an account step; [onResult] gets what the server (or its absence) said. */
    fun account(step: suspend AccountService.() -> AccountResult, onResult: (AccountResult) -> Unit) {
        viewModelScope.launch { onResult(container.account.step()) }
    }

    /** Admins only: turn Pro on for a month (or off) to test the Pro look before payments exist. */
    fun adminTogglePro() {
        if (!isAdmin.value) return
        updateProfile { p -> p.copy(proUntil = if (p.isPro()) 0 else System.currentTimeMillis() + 30L * 24 * 3600 * 1000) }
    }

    fun deleteShop(id: Long) { viewModelScope.launch { container.shops.deleteShop(id) } }
    fun saveProduct(product: ProductEntity) { viewModelScope.launch { container.shops.saveProduct(product) } }
    fun deleteProduct(id: Long) { viewModelScope.launch { container.shops.deleteProduct(id) } }

    fun addReview(shopId: Long, rating: Int, text: String) {
        val me = deviceIdOrEmpty()
        viewModelScope.launch {
            container.shops.addReview(ReviewEntity(shopId = shopId, rating = rating, text = text,
                author = "مسافر " + me.take(4), authorDevice = me))
        }
    }

    /** The room of the train we are on (matched from the timetable), else of our station. */
    val detectedRoom: StateFlow<ChatRoom?> = container.tracking.state
        .map { s ->
            val day = TehranClock.at(System.currentTimeMillis()).toLocalDate().toString()
            val train = s.schedule?.train?.train
            when {
                !s.running -> null
                train != null -> ChatRoom.train(day, train.lineId, train.tripNo)
                s.estimate.stationId != null -> ChatRoom.station(day, s.estimate.stationId)
                else -> null
            }
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** The room the user is in: joined on detection, left only when the user asks. */
    val chatRoom: StateFlow<ChatRoom?> = container.chatRooms.joined.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // Entering needs a detected station or train; nobody is moved out automatically.
        viewModelScope.launch {
            detectedRoom.collect { room -> if (room != null && chatRoom.value == null) container.chatRooms.join(room) }
        }
    }

    /** Moves to the room detected now (another train or station). */
    fun joinDetectedRoom() { detectedRoom.value?.let { r -> viewModelScope.launch { container.chatRooms.join(r) } } }
    fun leaveRoom() { viewModelScope.launch { container.chatRooms.leave() } }

    val chatConnected: StateFlow<Boolean> = container.chat.connected
    val chatMessages = container.chat.messages

    private var lastChatAt = 0L

    /** Seconds until the next chat message may be sent (one every 30 s, against spam). */
    fun chatWaitSeconds(now: Long = System.currentTimeMillis()): Int =
        ((lastChatAt + TrackingController.NOTE_GAP_MS - now + 999) / 1000).toInt().coerceAtLeast(0)

    fun noteWaitSeconds(): Int = container.tracking.noteWaitSeconds()

    /** False when ignored (no room, or sooner than 30 s after the last message). */
    fun sendChat(text: String): Boolean {
        val room = chatRoom.value ?: return false
        if (text.isBlank() || chatWaitSeconds() > 0) return false
        lastChatAt = System.currentTimeMillis()
        val sender = "مسافر " + (deviceId.value?.take(4) ?: "")
        container.chat.send(room, text.trim(), sender)
        container.tracking.chat(text, room.id)
        return true
    }

    // --- Train quiz ---

    private val quizMaker: StateFlow<QuizMaker?> = combine(_reference, _guide) { ref, g -> ref?.let { QuizMaker(it.network, g) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** minute -> chosen option, for the questions answered on this ride. */
    private val _quizAnswers = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val quizAnswers: StateFlow<Map<Long, Int>> = _quizAnswers.asStateFlow()

    /** This minute's question in [room] (null without a room or data). */
    fun quizQuestion(room: ChatRoom?, minute: Long): QuizQuestion? = room?.let { quizMaker.value?.question(it.id, minute) }

    /**
     * Answers [q] once. Right answers share the question's points; with no server this
     * phone is the only player it knows of, so it gets the whole pool.
     */
    fun answerQuiz(q: QuizQuestion, option: Int) {
        if (q.minute in _quizAnswers.value) return
        val second = (System.currentTimeMillis() / 1000 % 60).toInt()
        if (second >= QuizQuestion.ANSWER_SECONDS || q.minute != System.currentTimeMillis() / 60_000) return
        _quizAnswers.value = _quizAnswers.value + (q.minute to option)
        if (option == q.correct) {
            val share = QuizQuestion.share(rightAnswers = 1)
            updateProfile { it.copy(quizPoints = it.quizPoints + share, quizCorrect = it.quizCorrect + 1) }
        }
    }

    // --- Invites ---

    val inviteCode: StateFlow<String?> = _deviceId.map { it?.let(Invites::codeFor) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Invite code from a link the app was opened with, to fill the field. */
    val pendingInvite = MutableStateFlow<String?>(null)

    fun redeemInvite(code: String, onResult: (AccountResult) -> Unit) {
        if (!profile.value.verified) return onResult(AccountResult.Failed("unverified"))
        val c = code.trim().uppercase()
        if (!Invites.isCode(c) || c == inviteCode.value) return onResult(AccountResult.Failed("invalid"))
        updateProfile { it.copy(referredBy = c) }
        account({ redeemInvite(c) }, onResult)
    }

    /** Buys or renews Pro (renewing while Pro is 10 % off); needs a verified identity. */
    fun buyPro(plan: ProPlan, onResult: (AccountResult) -> Unit) {
        val p = profile.value
        if (!p.verified) return onResult(AccountResult.Failed("unverified"))
        account({ buy(plan, renewal = p.isPro()) }) { r ->
            if (r == AccountResult.Ok) updateProfile { it.copy(proUntil = ProPlans.extend(it.proUntil, plan.months)) }
            onResult(r)
        }
    }

    // --- Wallet ---

    /** This person's numeric code (user id): customers pay them by it, at a stall or a shop. */
    val userCode: StateFlow<String?> = _deviceId.map { it?.let(UserCode::forDevice) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val walletOnline: Boolean get() = container.wallet.online
    /** The balance is shown only after the phone's lock (see the wallet screen). */
    val balanceHidden = container.transitCards.balanceHidden
    fun setBalanceHidden(hidden: Boolean) { viewModelScope.launch { container.transitCards.setBalanceHidden(hidden) } }
    val transitCards = container.transitCards.cards

    fun <T> wallet(step: suspend WalletService.() -> WalletResult<T>, onResult: (WalletResult<T>) -> Unit) {
        viewModelScope.launch { onResult(container.wallet.step()) }
    }

    fun saveTransitCard(card: TransitCard) { viewModelScope.launch { container.transitCards.save(card) } }
    fun removeTransitCard(number: String) { viewModelScope.launch { container.transitCards.remove(number) } }

    // --- Street vendors ---

    fun vendors(lineId: String?) = container.vendors.list(deviceIdOrEmpty()).map { list -> list.filter { it.worksOn(lineId) } }
    val pendingVendors get() = container.vendors.pending()

    /** New or edited: back to the admins before it is public. */
    fun saveVendor(v: VendorEntity) {
        val code = userCode.value ?: return
        val p = profile.value
        if (!p.verified) return
        viewModelScope.launch {
            val me = deviceIdOrEmpty()
            if (v.id == 0L && container.vendors.mine(me).first() != null) return@launch
            val waiting = v.copy(
                ownerDevice = me, ownerCode = code, status = ShopStatus.PENDING,
                ownerName = p.displayName, ownerVerified = p.verified,
                stations = v.stationIds.take(VendorEntity.MAX_STATIONS).joinToString(","),
            )
            if (v.id == 0L) container.vendors.insert(waiting) else container.vendors.update(waiting)
        }
    }

    fun reviewVendor(id: Long, approve: Boolean) {
        if (!isAdmin.value) return
        viewModelScope.launch { container.vendors.setStatus(id, if (approve) ShopStatus.APPROVED else ShopStatus.REJECTED) }
    }

    // --- Suggestions and complaints ---

    val feedbackHistory = container.feedback.all()

    /** Saves the message; [onSaved] gets its id, to mark it sent once shared. */
    fun saveFeedback(kind: String, text: String, contact: String, onSaved: (Long) -> Unit) {
        viewModelScope.launch {
            onSaved(container.feedback.insert(FeedbackEntity(kind = kind, text = text.trim(), contact = contact.trim())))
        }
    }

    fun feedbackSent(id: Long) { viewModelScope.launch { container.feedback.markSent(id) } }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { container.settings.update(transform) }
    }

    fun export() {
        viewModelScope.launch {
            val dir = getApplication<Application>().getExternalFilesDir("exports") ?: return@launch
            val file = container.journal.export(
                dir = dir,
                deviceId = container.settings.deviceId(),
                appVersion = appVersion,
                referenceDataVersion = reference.value?.dataVersion,
                activeSessionId = tracking.value.sessionId,
            )
            _events.send(if (file != null) UiEvent.Exported(file) else UiEvent.NothingToExport)
        }
    }

    fun deleteExported() {
        viewModelScope.launch { _events.send(UiEvent.Deleted(container.journal.deleteExported())) }
    }
}
