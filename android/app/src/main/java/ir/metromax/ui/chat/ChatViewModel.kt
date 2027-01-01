@file:OptIn(ExperimentalCoroutinesApi::class)

package ir.metromax.ui.chat

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metromax.chat.ChatMessage
import ir.metromax.chat.ChatRoom
import ir.metromax.data.settings.shownTitle
import ir.metromax.missions.MissionKind
import ir.metromax.model.City
import ir.metromax.online.PointsOutbox
import ir.metromax.profile.Feature
import ir.metromax.profile.Points
import ir.metromax.profile.Ranks
import ir.metromax.profile.can
import ir.metromax.quiz.DefaultGameFactory
import ir.metromax.quiz.Game
import ir.metromax.quiz.GameEngine
import ir.metromax.quiz.GameState
import ir.metromax.quiz.QuizMaker
import ir.metromax.quiz.QuizQuestion
import ir.metromax.ui.MetroViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.put

/** "گفتگو و بازی": the ride's chat room and the train quiz. */
class ChatViewModel(application: Application) : MetroViewModel(application) {
    private val hub = container.chatHub
    private val chat = container.chat

    /** The room of the train we are on (matched from the timetable), else of our station. */
    val detectedRoom: StateFlow<ChatRoom?> = hub.detected

    /** The passenger chooses one room, independently of live detection. */
    val chatRoom: StateFlow<ChatRoom?> = hub.joined

    /** Moves to the room detected now (another train or station). */
    fun joinDetectedRoom() = detectedRoom.value?.let { hub.select(it) }
    fun selectRoom(room: ChatRoom) = hub.select(room)

    internal val directory by lazy {
        reference.map { it?.city }.distinctUntilChanged().flatMapLatest { city ->
            flow {
                emit(null)
                if (city != null) emit(container.reference.roomDirectory(city))
            }
        }
            .stateIn(viewModelScope, SharingStarted.Lazily, null)
    }
    internal val scripts = container.chatRooms

    /** Keep a few recent local conversations while navigating. Never send these rows to ChatTransport. */
    internal class LocalPage {
        val messages = androidx.compose.runtime.mutableStateListOf<ir.metromax.chat.ChatMessage>()
    }
    private val pages = LinkedHashMap<Pair<String, String>, LocalPage>()
    // Remember only counters for evicted pages. No location history is written to storage.
    private val introductions = ir.metromax.chat.bots.RoomIntroductions()
    init {
        viewModelScope.launch {
            hub.joined.collect { if (it == null) pages.clear() }
        }
    }

    internal fun introduction(room: String) = introductions.forRoom(room)

    internal fun localPage(room: String, languageSample: String): LocalPage {
        val key = room to languageSample
        val page = pages.remove(key) ?: LocalPage()
        pages[key] = page
        if (pages.size > RECENT_ROOMS) pages.remove(pages.keys.first())
        return page
    }

    fun leaveRoom() {
        pages.clear()
        hub.leave()
    }

    /** When the room closes (the ride has ended), or null. */
    val closingAt: StateFlow<Long?> = hub.closingAt

    /** Uses this installation's own token; the server checks the participant and turn on every move. */
    internal suspend fun duel(
        room: String,
        action: String,
        id: Long,
        cell: Int,
        revision: Int
    ): kotlinx.serialization.json.JsonObject? {
        val token = container.serverAccount.token() ?: return null
        val args = kotlinx.serialization.json.buildJsonObject {
            put("p_token", token); put("p_room", room); put("p_action", action)
            put("p_id", id); put("p_cell", cell); put("p_revision", revision)
        }
        val result = ir.metromax.online.ServerApi.call("room_duel_play", args)
        return (result as? ir.metromax.online.ServerResult.Ok)?.value as? kotlinx.serialization.json.JsonObject
    }

    val chatConnected: StateFlow<Boolean> = chat.connected
    val chatMessages = chat.messages

    private var lastChatAt = 0L

    /** Seconds until the next chat message may be sent (one every 10 s, against spam). */
    fun chatWaitSeconds(now: Long = System.currentTimeMillis()): Int =
        ((lastChatAt + CHAT_GAP_MS - now + 999) / 1000).toInt().coerceAtLeast(0)

    /** False when ignored (no room, too long, or sooner than 10 s after the last message). */
    fun sendChat(text: String): Boolean {
        if (!profile.value.can(Feature.CHAT_SEND)) return false
        val room = chatRoom.value?.takeIf { it.available(System.currentTimeMillis()) } ?: return false
        if (text.isBlank() || text.trim().length > CHAT_MAX_CHARS || chatWaitSeconds() > 0) return false
        lastChatAt = System.currentTimeMillis()
        val me = profile.value
        val sender = me.displayName.ifBlank {
            ir.metromax.data.settings.AppLocale.localized(getApplication())
                .getString(ir.metromax.R.string.chat_guest_name, deviceId.value?.take(4).orEmpty())
        }
        viewModelScope.launch {
            val rank = Ranks.progress(ir.metromax.online.ShownPoints.main(container.serverStanding.standing.value?.points)).rank.shownTitle()
            if (chatRoom.value != room || !room.available(System.currentTimeMillis())) return@launch
            chat.send(room, text.trim(), sender, me.avatar, rank)
        }
        container.missions.record(MissionKind.CHAT_MESSAGE, "chat:${lastChatAt}:${room.id}")
        return true
    }

    /** Reports someone else's message (only who may write may report; the server hides it after enough reports). */
    fun reportMessage(message: ChatMessage) {
        if (message.mine || !profile.value.can(Feature.CHAT_SEND)) return
        chat.report(message)
    }

    // --- Games: vote (6 s) -> three rounds of 10 s -> vote again ---

    /** The game runs only after "start game"; it stops by itself (see [screenShown] and the loop below). */
    private val gameOn = MutableStateFlow(false)
    val gameRunning: StateFlow<Boolean> = gameOn.asStateFlow()
    private var lastPlayAt = 0L
    private var leftAt = 0L

    fun startGame() {
        if (!profile.value.can(Feature.GAMES_PLAY)) return; lastPlayAt =
            System.currentTimeMillis(); gameOn.value = true
    }

    /** The chat section is on screen (or not: another section, or the app in the background). */
    fun screenShown(shown: Boolean) {
        val now = System.currentTimeMillis()
        hub.screenShown(shown)
        if (!shown) {
            leftAt = now; return
        }
        session.ensureGuide()
        if (gameOn.value && leftAt > 0 && now - leftAt > AWAY_STOPS_GAME_MS) gameOn.value = false
    }

    private val quizNetwork = catalog.map { it?.cityNetwork(City.Default) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val quizMaker: StateFlow<QuizMaker?> =
        combine(quizNetwork, session.guide) { net, g -> net?.let { QuizMaker(it, g) } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The room's game, one frame every quarter second while the chat is on screen (and not when it is not). */
    val game: StateFlow<GameFrame?> =
        combine(quizNetwork, quizMaker, gameOn) { net, maker, on -> Triple(net, maker, on) }
            .flatMapLatest { (network, maker, on) ->
                if (network == null || maker == null || !on) flowOf<GameFrame?>(null) else flow<GameFrame?> {
                    val engine = GameEngine(
                        DefaultGameFactory(network, maker),
                        roomId = { chatRoom.value?.id.orEmpty() },
                        companions = { serverSettings.value.companionCount > 0 && profile.value.can(Feature.COMPANIONS) })
                    gameEngine = engine
                    while (true) {
                        val now = System.currentTimeMillis()
                        // In the section but not playing (no vote, no answer) for five minutes: the game stops.
                        if (now - lastPlayAt > IDLE_STOPS_GAME_MS) {
                            gameOn.value = false; break
                        }
                        val state = engine.advance(now)
                        emit(GameFrame(state, now, engine.picks(state, now)))
                        delay(250)
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), null)

    private var gameEngine: GameEngine? = null

    fun voteGame(game: Game) {
        if (!profile.value.can(Feature.GAMES_PLAY)) return; lastPlayAt =
            System.currentTimeMillis(); gameEngine?.vote(game)
    }

    /**
     * Answers the round once. A right answer earns the question's points; with no server this
     * phone is the only player it knows of, so it gets the whole pool.
     */
    fun answerGame(option: Int) {
        if (!profile.value.can(Feature.GAMES_PLAY)) return
        lastPlayAt = System.currentTimeMillis()
        val right = gameEngine?.answer(option, System.currentTimeMillis()) ?: return
        if (right) {
            val share = QuizQuestion.share(rightAnswers = 1)
            session.updateProfile {
                it.copy(
                    quizPoints = it.quizPoints + share,
                    quizCorrect = it.quizCorrect + 1
                )
            }
            container.sendLater(PointsOutbox.quiz(share))
            container.missions.record(MissionKind.GAME_RIGHT, "game:${System.nanoTime()}")
        }
    }
}

private const val RECENT_ROOMS = 6
private const val CHAT_GAP_MS = 10_000L
const val CHAT_MAX_CHARS = 50
private const val AWAY_STOPS_GAME_MS = 3 * 60_000L
private const val IDLE_STOPS_GAME_MS = 5 * 60_000L

/** What the game card draws: the room's state at [now]. */
data class GameFrame(val state: GameState, val now: Long, val picks: List<Int> = emptyList())
