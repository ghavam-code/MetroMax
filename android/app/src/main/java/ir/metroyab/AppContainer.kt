package ir.metroyab

import kotlinx.coroutines.flow.first
import ir.metroyab.profile.accessLevel
import kotlinx.coroutines.launch
import ir.metroyab.chat.ChatRoomStore
import ir.metroyab.chat.ChatTransport
import ir.metroyab.chat.LocalChatTransport
import ir.metroyab.data.guide.GuideRepository
import ir.metroyab.data.shops.LocalShopRepository
import ir.metroyab.data.shops.ShopDatabase
import ir.metroyab.data.shops.ShopRepository
import ir.metroyab.profile.AccountService
import ir.metroyab.profile.LocalAccountService
import ir.metroyab.profile.ProfileRepository
import ir.metroyab.wallet.LocalWalletService
import ir.metroyab.wallet.TransitCardStore
import ir.metroyab.wallet.WalletService

import android.content.Context
import ir.metroyab.data.journal.JournalDatabase
import ir.metroyab.data.journal.JournalRepository
import ir.metroyab.data.reference.ReferenceDatabase
import ir.metroyab.data.reference.ReferenceRepository
import ir.metroyab.data.settings.SettingsRepository
import ir.metroyab.radio.CellScanner
import ir.metroyab.session.AppSession
import ir.metroyab.tracking.TrackingController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import android.util.Log
import ir.metroyab.chat.ChatHub
import ir.metroyab.inbox.InboxCenter
import ir.metroyab.kyc.KycStore
import ir.metroyab.missions.MissionStore
import ir.metroyab.missions.MissionTracker
import ir.metroyab.profile.AccessLevel
import ir.metroyab.profile.HttpAccountService
import ir.metroyab.profile.InviteRewards
import ir.metroyab.profile.Points
import ir.metroyab.profile.RankWatch
import ir.metroyab.profile.RideStats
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

    val reference = ReferenceRepository { referenceDb }
    val journal by lazy { JournalRepository(journalDb.dao()) }
    val settings = SettingsRepository(app)
    val scanner = CellScanner(app)
    val tracking = TrackingController(app)
    /** Ride chat; local until a chat server exists. */
    val chat: ChatTransport = LocalChatTransport()
    /** Shops in the stations; local until a shared server exists. */
    val shops: ShopRepository = LocalShopRepository { shopDb.dao() }
    val guide = GuideRepository(app)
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
        return journal.rideStats().copy(
            reviews = shops.reviewsBy(me), shops = shops.approvedShopsOf(me), quizPoints = p.quizPoints, missionPoints = p.missionPoints,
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
