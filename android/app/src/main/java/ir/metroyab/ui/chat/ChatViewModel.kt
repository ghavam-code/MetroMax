package ir.metroyab.ui.chat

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
                !s.running -> null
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

    /** Seconds until the next chat message may be sent (one every 30 s, against spam). */
    fun chatWaitSeconds(now: Long = System.currentTimeMillis()): Int =
        ((lastChatAt + TrackingController.NOTE_GAP_MS - now + 999) / 1000).toInt().coerceAtLeast(0)

    /** False when ignored (no room, or sooner than 30 s after the last message). */
    fun sendChat(text: String): Boolean {
        val room = chatRoom.value ?: return false
        if (text.isBlank() || chatWaitSeconds() > 0) return false
        lastChatAt = System.currentTimeMillis()
        val sender = "مسافر " + (deviceId.value?.take(4) ?: "")
        chat.send(room, text.trim(), sender)
        container.tracking.chat(text, room.id)
        return true
    }

    // --- Train quiz ---

    private val quizMaker: StateFlow<QuizMaker?> = combine(reference, session.guide) { ref, g -> ref?.let { QuizMaker(it.network, g) } }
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
            session.updateProfile { it.copy(quizPoints = it.quizPoints + share, quizCorrect = it.quizCorrect + 1) }
        }
    }
}
