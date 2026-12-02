package ir.metromax

import kotlinx.coroutines.flow.first
import ir.metromax.profile.accessLevel
import kotlinx.coroutines.launch
import ir.metromax.chat.ChatRoomStore
import ir.metromax.chat.ChatTransport
import ir.metromax.chat.LocalChatTransport
import ir.metromax.data.guide.GuideRepository
import ir.metromax.data.guide.StoryRepository
import ir.metromax.planner.FavouriteTripStore
import ir.metromax.data.history.HistoryDatabase
import ir.metromax.data.history.HistoryRepository
import ir.metromax.data.shops.LocalShopRepository
import ir.metromax.data.shops.ShopDatabase
import ir.metromax.data.shops.ShopRepository
import ir.metromax.profile.AccountService
import ir.metromax.profile.LocalAccountService
import ir.metromax.profile.ProfileRepository
import ir.metromax.wallet.LocalWalletService
import ir.metromax.wallet.TransitCardStore
import ir.metromax.wallet.WalletService

import android.content.Context
import ir.metromax.data.journal.JournalDatabase
import ir.metromax.data.journal.JournalRepository
import ir.metromax.data.reference.ReferenceDatabase
import ir.metromax.data.reference.ReferenceRepository
import ir.metromax.data.settings.SettingsRepository
import ir.metromax.radio.CellScanner
import ir.metromax.session.AppSession
import ir.metromax.tracking.TrackingController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import android.util.Log
import ir.metromax.chat.ChatHub
import ir.metromax.inbox.InboxCenter
import ir.metromax.kyc.KycStore
import ir.metromax.missions.MissionStore
import ir.metromax.missions.MissionTracker
import ir.metromax.profile.AccessLevel
import ir.metromax.profile.HttpAccountService
import ir.metromax.profile.InviteRewards
import ir.metromax.profile.Points
import ir.metromax.profile.RankWatch
import ir.metromax.profile.RideStats
import kotlinx.coroutines.CoroutineExceptionHandler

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
            CoroutineExceptionHandler { _, e -> Log.e("AppContainer", "background job failed", e) },
    )

    private val referenceDb by lazy { ReferenceDatabase.open(app) }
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
    /** Ride chat; local until a chat server exists. */
    val chat: ChatTransport = LocalChatTransport()
    /** Shops in the stations; local until a shared server exists. */
    val shops: ShopRepository = LocalShopRepository { shopDb.dao() }
    val guide = GuideRepository(app)
    val stories = StoryRepository(app)
    /** The trips the person saved under a name. */
    val favourites = FavouriteTripStore(app)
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
    val profile = ProfileRepository(app)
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
        val badges = runCatching { history.awardLines(reference.catalog().network) }.getOrElse { history.badges() }
        return RideStats(
            trips = trips, stations = stations, distinctStations = distinct, dataPoints = journal.markCount(),
            reviews = shops.reviewsBy(me), shops = shops.approvedShopsOf(me), quizPoints = p.quizPoints,
            missionPoints = p.missionPoints, lines = badges.size,
        )
    }

    /** Recounts the points and announces a rank gained since the last look. */
    suspend fun checkRank(): RideStats = rideStats().also { rankWatch.onPoints(Points.of(it)) }

    /** Identity documents of sellers: private to this phone until a server exists. */
    val kyc = KycStore(app)
    /** The role of the person now, kept up to date for the missions (they count only what their role may do). */
    @Volatile private var accessLevel = AccessLevel.NORMAL
    /** Where the app reports chat messages, right answers and payments; the missions decide what they are worth. */
    val missions = MissionTracker(appScope, MissionStore(app)) { accessLevel }.also {
        appScope.launch { profile.profile.collect { p -> accessLevel = p.accessLevel() } }
    }
    /** Identity checks, SMS codes and payments: local stand-in until the server exists. */
    val account: AccountService = BuildConfig.ACCOUNT_API_URL.takeIf { it.isNotBlank() }
        ?.let { url -> runCatching { HttpAccountService(app, url) }.getOrNull() } ?: LocalAccountService()
    /** State all sections share (device id, metro data, profile); started on first use. */
    val session by lazy { AppSession(this) }
}
