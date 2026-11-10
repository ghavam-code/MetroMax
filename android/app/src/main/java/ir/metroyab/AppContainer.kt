package ir.metroyab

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
            kotlinx.coroutines.CoroutineExceptionHandler { _, e -> android.util.Log.e("AppContainer", "background job failed", e) },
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
    /** Money moves only on the server (licensed payment provider): local stand-in until then. */
    val wallet: WalletService = LocalWalletService()
    val transitCards = TransitCardStore(app)
    val chatRooms = ChatRoomStore(app)
    /** Joins the ride's chat room by itself, counts unread messages and clears them when the ride ends. */
    val chatHub = ir.metroyab.chat.ChatHub(appScope, tracking.state, chatRooms, chat).also { it.start() }
    val profile = ProfileRepository(app)
    /** Identity checks, SMS codes and payments: local stand-in until the server exists. */
    val account: AccountService = BuildConfig.ACCOUNT_API_URL.takeIf { it.isNotBlank() }
        ?.let { url -> runCatching { ir.metroyab.profile.HttpAccountService(app, url) }.getOrNull() } ?: LocalAccountService()
    /** State all sections share (device id, metro data, profile); started on first use. */
    val session by lazy { AppSession(this) }
}
