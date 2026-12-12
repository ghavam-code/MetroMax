package ir.metromax

import android.content.Context
import android.util.Log
import ir.metromax.chat.ChatHub
import ir.metromax.chat.ChatRoomStore
import ir.metromax.chat.ChatTransport
import ir.metromax.data.guide.GuideRepository
import ir.metromax.data.guide.StoryRepository
import ir.metromax.data.history.HistoryDatabase
import ir.metromax.data.history.HistoryRepository
import ir.metromax.data.journal.JournalDatabase
import ir.metromax.data.journal.JournalRepository
import ir.metromax.data.outbox.OutboxDatabase
import ir.metromax.data.outbox.OutboxEntity
import ir.metromax.data.reference.ReferenceDatabase
import ir.metromax.data.reference.ReferenceRepository
import ir.metromax.data.settings.SettingsRepository
import ir.metromax.data.shops.LocalShopRepository
import ir.metromax.data.shops.ShopDatabase
import ir.metromax.data.shops.ShopRepository
import ir.metromax.inbox.InboxCenter
import ir.metromax.kyc.KycStore
import ir.metromax.missions.MissionStore
import ir.metromax.missions.MissionTracker
import ir.metromax.online.AppAccount
import ir.metromax.online.BaseSettings
import ir.metromax.online.BaseSettingsStore
import ir.metromax.online.ReferenceUpdates
import ir.metromax.online.RideOutbox
import ir.metromax.online.ServerApi
import ir.metromax.online.ServerChatTransport
import ir.metromax.online.ServerResult
import ir.metromax.online.ServerStanding
import ir.metromax.online.SyncWorker
import ir.metromax.planner.FavouriteTripStore
import ir.metromax.profile.Access
import ir.metromax.profile.AccessPolicy
import ir.metromax.profile.AccountService
import ir.metromax.profile.Feature
import ir.metromax.profile.HttpAccountService
import ir.metromax.profile.InviteRewards
import ir.metromax.profile.LocalAccountService
import ir.metromax.profile.Points
import ir.metromax.profile.ProfileRepository
import ir.metromax.profile.RankWatch
import ir.metromax.profile.RidePoints
import ir.metromax.profile.RideStats
import ir.metromax.profile.access
import ir.metromax.profile.realAccess
import ir.metromax.radio.CellScanner
import ir.metromax.session.AppSession
import ir.metromax.tracking.TrackingController
import ir.metromax.tracking.TrackingServiceDependencies
import ir.metromax.wallet.LocalWalletService
import ir.metromax.wallet.TransitCardStore
import ir.metromax.wallet.WalletService
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.OffsetDateTime

/**
 * Manual dependency injection: one instance of every long-lived object.
 * Swap an implementation here (e.g. a fake scanner) without touching its users.
 */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    /** For work that must outlive a screen or the service (e.g. closing a session). */
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
                // One failed background job must not take the whole process down.
                CoroutineExceptionHandler { _, e ->
                    Log.e(
                        "AppContainer",
                        "background job failed",
                        e
                    )
                },
    )

    private val referenceDb by lazy { ReferenceDatabase.open(app) }
    fun hasReference() = ReferenceDatabase.available(app)
    fun retireOldReferenceDownloads() = ReferenceDatabase.retireOldDownloads(app)
    private val journalDb by lazy { JournalDatabase.open(app) }
    private val shopDb by lazy { ShopDatabase.open(app) }

    val reference = ReferenceRepository({ referenceDb }, { settings.city() })
    val journal by lazy { JournalRepository(journalDb.dao()) }
    private val historyDb by lazy { HistoryDatabase.open(app) }

    /** The person's own rides: kept on the phone in both editions. */
    val history by lazy { HistoryRepository(app, { historyDb.dao() }) { journal.recordedRides() } }
    val settings = SettingsRepository(app)
    val scanner = CellScanner(app)
    val tracking = TrackingController(app)

    /** Supplies only the repositories and application actions used by the foreground tracking service. */
    internal fun trackingServiceDependencies() = TrackingServiceDependencies(
        tracking, journal, history, settings, reference, scanner, baseSettings, appScope,
        rideClosed = ::rideClosed, checkRank = { checkRank() },
    )

    private fun chatOnline(): Boolean = baseSettings.settings.value.let {
        it.chatEnabled && it.int(
            BaseSettings.CHAT_ONLINE,
            0
        ) != 0L
    }

    /** Ride chat: through the server when its chat_online switch is on (everyone reads; writing needs the real access), else on the phone. */
    val chat: ChatTransport = ServerChatTransport(
        appScope,
        canRead = { chatOnline() },
        canSend = {
            chatOnline() && AccessPolicy.allows(
                profile.profile.first().realAccess(),
                Feature.CHAT_SEND
            )
        },
        token = { serverAccount.token() },
        cityId = { settings.city().id },
    )

    /** Shops in the stations; local until verification of levels 2-3 exists (the server's functions are ready: seller_*). */
    val shops: ShopRepository = LocalShopRepository { shopDb.dao() }

    /** Creates the fixture catalog only when the owner explicitly requests it in the management edition. */
    internal suspend fun seedCommerceFixtures(ref: ir.metromax.data.reference.ReferenceData) =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ir.metromax.data.shops.CommerceFixtures.seed(
                shopDb,
                ref,
                app.getString(R.string.admin_fixture_shop),
                app.getString(R.string.admin_fixture_vendor),
                app.resources.getStringArray(R.array.admin_fixture_products).toList(),
                app.resources.getStringArray(R.array.admin_fixture_areas).toList()
            )
        }

    val guide = GuideRepository(app)
    val stories = StoryRepository(app)

    /** The trips the person saved under a name. */
    val favourites = FavouriteTripStore(app) { historyDb }

    // --- The online database (docs/DATABASE_DESIGN.md): this phone's account, the server's settings, the outbox.
    val serverAccount by lazy { AppAccount(app) { settings.deviceId() } }
    val recentCrashes by lazy { ir.metromax.online.RecentCrashes(app) }
    val baseSettings by lazy { BaseSettingsStore(app) }

    /** The server's own count of points and medals (the phone's is a preview). */
    val serverStanding by lazy { ServerStanding(app) }

    /** Newer signed metro data from the server, taken at the next start. */
    val referenceUpdates by lazy { ReferenceUpdates(app) { serverAccount.token() } }
    private val outboxDb by lazy { OutboxDatabase.open(app) }
    val outbox by lazy { outboxDb.dao() }
    val rideOutbox by lazy { RideOutbox(app, { outbox }, history) }

    /**
     * The first start's days of Pro on this phone at once (owner, Dec 2026: 14 days for a first install), so live and
     * trip work before the server has answered; the server gives the same days on registration, and its signed answer
     * replaces this one at the first sync (SyncWorker), so installing again does not stretch them.
     */
    private fun welcomeOnThisPhone() {
        appScope.launch {
            val prefs = app.getSharedPreferences("welcome", Context.MODE_PRIVATE)
            if (prefs.getBoolean("given", false)) return@launch
            val now = System.currentTimeMillis()
            val days = if (BuildConfig.ADMIN_EDITION) WELCOME_DAYS_ADMIN else WELCOME_DAYS
            session.updateProfile { p -> if (p.proUntil > now) p else p.copy(proUntil = now + days * 24 * 3600 * 1000L) }
            prefs.edit().putBoolean("given", true).apply()
        }
    }

    /** Something earned on the phone (mission, quiz answer): into the outbox, sent as soon as there is a network. */
    fun sendLater(item: OutboxEntity) {
        appScope.launch {
            outbox.add(item)
            SyncWorker.soon(app)
        }
    }

    /** A ride is over: into the outbox, and sent as soon as there is a network. */
    fun rideClosed(rideId: String) {
        appScope.launch {
            rideOutbox.enqueue(rideId)
            SyncWorker.soon(app)
        }
    }

    val feedback by lazy { shopDb.feedback() }
    val vendors by lazy { shopDb.vendors() }

    /** Shops users saw in a station that are not in the app yet (an admin checks them in person). */
    val shopReports by lazy { shopDb.reports() }

    /** Money moves only on the server (licensed payment provider): local stand-in until then. */
    val wallet: WalletService = LocalWalletService()
    val transitCards = TransitCardStore(app)
    val chatRooms = ChatRoomStore(app)

    /** Joins the ride's chat room by itself, counts unread messages and clears them when the ride ends. */
    val chatHub = ChatHub(appScope, tracking.state, chatRooms, chat).also { it.start() }
    val profile = ProfileRepository(app, settings = flow { emitAll(baseSettings.settings) })

    /** The app's own notification section (invited friends, rewards...). */
    val inbox = InboxCenter(appScope, app)

    /** The rewards of inviting: what the server will tell, fed in by hand on an admin phone until then. */
    val inviteRewards = InviteRewards(app, inbox, profile)

    /** Tells a new rank in the champions once: phone notification, the inbox, and a celebration on the champions screen. */
    val rankWatch = RankWatch(app, inbox)

    /** The competition's numbers of this person (rides, stations, data, reviews, shops, quiz and mission points). */
    suspend fun rideStats(): RideStats {
        val me = session.deviceIdOrEmpty()
        val p = profile.profile.first()
        val (trips, stations, distinct) = history.totals()
        // Without the metro data the badges already held still count.
        val badges =
            runCatching { history.awardLines(reference.catalog().network) }.getOrElse { history.badges() }
        val cap =
            baseSettings.settings.value.int("daily_trip_points_max", RidePoints.DAILY_CAP.toLong())
                .toInt()
        return RideStats(
            trips = trips,
            stations = stations,
            distinctStations = distinct,
            // Survey marks earn points only in the admin edition (owner, Dec 2026: not for passengers).
            dataPoints = if (BuildConfig.ADMIN_EDITION) journal.markCount() else 0,
            ridePoints = RidePoints.of(history.records(), cap),
            reviews = shops.reviewsBy(me),
            shops = shops.approvedShopsOf(me),
            quizPoints = p.quizPoints,
            missionPoints = p.missionPoints,
            lines = badges.size,
        )
    }

    /**
     * Verification step 1 on the server (function kyc_shahkar: Shahkar through Ehrazino); the message to show. A match
     * raises the profile at once (the server's app_me confirms it with every sync).
     */
    suspend fun verifyShahkar(nationalCode: String, mobile: String): Int {
        val token = serverAccount.token() ?: return R.string.kyc1_offline
        val args = ServerApi.args(
            token,
            "p_national_code" to JsonPrimitive(nationalCode),
            "p_mobile" to JsonPrimitive(mobile)
        )
        val answer = (ServerApi.call("kyc_shahkar", args) as? ServerResult.Ok)?.value?.jsonObject
            ?: return R.string.kyc1_offline
        if (answer["ok"]?.jsonPrimitive?.booleanOrNull == true) {
            if (answer["matched"]?.jsonPrimitive?.booleanOrNull != true) return R.string.kyc1_not_matched
            session.updateProfile { it.withServerKyc(1) }
            (ServerApi.call(
                "app_me",
                ServerApi.args(token)
            ) as? ServerResult.Ok)?.let { serverStanding.save(it.value.toString()) }
            return R.string.kyc1_done
        }
        return when (answer["reason"]?.jsonPrimitive?.contentOrNull) {
            "no_pro" -> R.string.kyc1_needs_pro
            "already" -> R.string.kyc1_done
            "invalid" -> R.string.kyc1_invalid
            "taken" -> R.string.kyc1_taken
            "too_many" -> R.string.kyc1_too_many
            "busy" -> R.string.kyc1_busy
            else -> R.string.kyc1_service
        }
    }

    /** Days of Pro for points on the server (function points_to_pro); the message to show. */
    suspend fun exchangePointsOnServer(days: Int): Int {
        val token = serverAccount.token() ?: return R.string.exchange_offline
        val args = ServerApi.args(token, "p_days" to JsonPrimitive(days))
        val answer = (ServerApi.call("points_to_pro", args) as? ServerResult.Ok)?.value?.jsonObject
            ?: return R.string.exchange_offline
        if (answer["ok"]?.jsonPrimitive?.booleanOrNull != true) return R.string.exchange_not_enough
        // The new Pro end and the points left now; the signed subscription follows with the next sync.
        answer["pro_until"]?.jsonPrimitive?.contentOrNull?.let {
            runCatching {
                OffsetDateTime.parse(
                    it.replace(' ', 'T')
                ).toInstant().toEpochMilli()
            }.getOrNull()
        }
            ?.let { until ->
                session.updateProfile { p ->
                    p.copy(
                        proUntil = maxOf(
                            p.proUntil,
                            until
                        )
                    )
                }
            }
        (ServerApi.call(
            "app_me",
            ServerApi.args(token)
        ) as? ServerResult.Ok)?.let { serverStanding.save(it.value.toString()) }
        SyncWorker.soon(app)
        return R.string.exchange_done
    }

    /** Recounts the points and announces a rank gained since the last look. */
    suspend fun checkRank(): RideStats = rideStats().also { rankWatch.onPoints(Points.of(it)) }

    /** Identity documents of sellers: private to this phone until a server exists. */
    val kyc = KycStore(app)

    /** The role of the person now, kept up to date for the missions (they count only what their role may do). */
    @Volatile
    private var access = Access.NONE

    /** Where the app reports chat messages, right answers and payments; the missions decide what they are worth. */
    val missions = MissionTracker(appScope, MissionStore(app) { historyDb }) { access }.also {
        appScope.launch { profile.profile.collect { p -> access = p.access() } }
    }

    /** Identity checks, SMS codes and payments: local stand-in until the server exists. */
    val account: AccountService = BuildConfig.ACCOUNT_API_URL.takeIf { it.isNotBlank() }
        ?.let { url -> runCatching { HttpAccountService(app, url) }.getOrNull() }
        ?: LocalAccountService()

    /** State all sections share (device id, metro data, profile); started on first use. */
    val session by lazy { AppSession(this) }

    // Last, so everything it uses is already built.
    init {
        welcomeOnThisPhone()
    }

    private companion object {
        /** The server's base_setting welcome_pro_days (14). */
        /** The server's welcome days (base_setting welcome_pro_days / _admin), bridged on the phone until the first sync. */
        const val WELCOME_DAYS = 30
        const val WELCOME_DAYS_ADMIN = 180
    }
}
