@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ir.metroyab.ui.chat

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import ir.metroyab.quiz.DefaultGameFactory
import ir.metroyab.quiz.GameState
import ir.metroyab.quiz.GameEngine
import ir.metroyab.quiz.Game
import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metroyab.chat.ChatRoom
import ir.metroyab.quiz.QuizMaker
import ir.metroyab.quiz.QuizQuestion
import ir.metroyab.schedule.TehranClock
import ir.metroyab.tracking.TrackingController
import ir.metroyab.ui.MetroViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** "گفتگو و بازی": the ride's chat room and the train quiz. */
class ChatViewModel(application: Application) : MetroViewModel(application) {
    private val rooms = container.chatRooms
    private val chat = container.chat

    /** The room of the train we are on (matched from the timetable), else of our station. */
    val detectedRoom: StateFlow<ChatRoom?> = tracking
        .map { s ->
            val day = TehranClock.at(System.currentTimeMillis()).toLocalDate().toString()
            val train = s.schedule?.train?.train
            when {
                !s.trackingOn -> null
                train != null -> ChatRoom.train(day, train.lineId, train.tripNo)
                s.estimate.stationId != null -> ChatRoom.station(day, s.estimate.stationId)
                else -> null
            }
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** The room the user is in: joined on detection, left only when the user asks. */
    val chatRoom: StateFlow<ChatRoom?> = rooms.joined.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // Entering needs a detected station or train; nobody is moved out automatically.
        viewModelScope.launch {
            detectedRoom.collect { room -> if (room != null && chatRoom.value == null) rooms.join(room) }
        }
    }

    /** Moves to the room detected now (another train or station). */
    fun joinDetectedRoom() { detectedRoom.value?.let { r -> viewModelScope.launch { rooms.join(r) } } }
    fun leaveRoom() { viewModelScope.launch { rooms.leave() } }

    val chatConnected: StateFlow<Boolean> = chat.connected
    val chatMessages = chat.messages

    private var lastChatAt = 0L

    /** Seconds until the next chat message may be sent (one every 10 s, against spam). */
    fun chatWaitSeconds(now: Long = System.currentTimeMillis()): Int =
        ((lastChatAt + CHAT_GAP_MS - now + 999) / 1000).toInt().coerceAtLeast(0)

    /** False when ignored (no room, too long, or sooner than 10 s after the last message). */
    fun sendChat(text: String): Boolean {
        val room = chatRoom.value ?: return false
        if (text.isBlank() || text.trim().length > CHAT_MAX_CHARS || chatWaitSeconds() > 0) return false
        lastChatAt = System.currentTimeMillis()
        val me = profile.value
        val sender = me.displayName.ifBlank { "مسافر " + (deviceId.value?.take(4) ?: "") }
        viewModelScope.launch {
            val stats = container.journal.rideStats().copy(quizPoints = me.quizPoints)
            val rank = ir.metroyab.profile.Ranks.progress(ir.metroyab.profile.Points.of(stats)).rank.title
            chat.send(room, text.trim(), sender, me.avatar, rank)
        }
        container.tracking.chat(text, room.id)
        return true
    }

    // --- Games: vote (6 s) -> three rounds of 10 s -> vote again ---

    /** The game runs only after "start game"; it stops by itself (see [screenShown] and the loop below). */
    private val gameOn = MutableStateFlow(false)
    val gameRunning: StateFlow<Boolean> = gameOn.asStateFlow()
    private var lastPlayAt = 0L
    private var leftAt = 0L

    fun startGame() { lastPlayAt = System.currentTimeMillis(); gameOn.value = true }

    /** The chat section is on screen (or not: another section, or the app in the background). */
    fun screenShown(shown: Boolean) {
        val now = System.currentTimeMillis()
        if (!shown) { leftAt = now; return }
        if (gameOn.value && leftAt > 0 && now - leftAt > AWAY_STOPS_GAME_MS) gameOn.value = false
    }

    private val quizMaker: StateFlow<QuizMaker?> = combine(reference, session.guide) { ref, g -> ref?.let { QuizMaker(it.network, g) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The room's game, one frame every quarter second while the chat is on screen (and not when it is not). */
    val game: StateFlow<GameFrame?> = combine(reference, quizMaker, gameOn) { ref, maker, on -> Triple(ref?.network, maker, on) }
        .flatMapLatest { (network, maker, on) ->
            if (network == null || maker == null || !on) flowOf<GameFrame?>(null) else flow<GameFrame?> {
                val engine = GameEngine(DefaultGameFactory(network, maker), roomId = { chatRoom.value?.id.orEmpty() })
                gameEngine = engine
                while (true) {
                    val now = System.currentTimeMillis()
                    // In the section but not playing (no vote, no answer) for five minutes: the game stops.
                    if (now - lastPlayAt > IDLE_STOPS_GAME_MS) { gameOn.value = false; break }
                    emit(GameFrame(engine.advance(now), now))
                    delay(250)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), null)

    private var gameEngine: GameEngine? = null

    fun voteGame(game: Game) { lastPlayAt = System.currentTimeMillis(); gameEngine?.vote(game) }

    /**
     * Answers the round once. A right answer earns the question's points; with no server this
     * phone is the only player it knows of, so it gets the whole pool.
     */
    fun answerGame(option: Int) {
        lastPlayAt = System.currentTimeMillis()
        val right = gameEngine?.answer(option, System.currentTimeMillis()) ?: return
        if (right) {
            val share = QuizQuestion.share(rightAnswers = 1)
            session.updateProfile { it.copy(quizPoints = it.quizPoints + share, quizCorrect = it.quizCorrect + 1) }
        }
    }
}

private const val CHAT_GAP_MS = 10_000L
const val CHAT_MAX_CHARS = 50
private const val AWAY_STOPS_GAME_MS = 3 * 60_000L
private const val IDLE_STOPS_GAME_MS = 5 * 60_000L

/** What the game card draws: the room's state at [now]. */
data class GameFrame(val state: GameState, val now: Long)
