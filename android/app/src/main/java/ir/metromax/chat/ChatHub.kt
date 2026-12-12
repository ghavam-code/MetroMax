@file:OptIn(ExperimentalCoroutinesApi::class)

package ir.metromax.chat

import ir.metromax.schedule.TehranClock
import ir.metromax.tracking.contract.TrackingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The chat's life that does not depend on its screen: the room is joined by itself when a station or
 * train is detected (the screen may never be opened) and unread messages are counted for the menu's red
 * badge. When the ride ends the room stays open for [GRACE_MS] (everything still works: reading, writing,
 * games), with a countdown; then the room is left and every message of it is deleted. A new ride
 * within that time keeps the room.
 */
class ChatHub(
    private val scope: CoroutineScope,
    private val tracking: StateFlow<TrackingState>,
    private val rooms: ChatRoomStore,
    private val transport: ChatTransport,
) {
    /** The train we are on (matched from the timetable), else the station we are at; null when not tracking. */
    val detected: StateFlow<ChatRoom?> = tracking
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
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** The room the user is in: joined on detection, left when the ride ends or when the user asks. */
    val joined: StateFlow<ChatRoom?> = rooms.joined.stateIn(scope, SharingStarted.Eagerly, null)

    private val screenOpen = MutableStateFlow(false)
    private val readUntil = MutableStateFlow(0L)
    private val _closingAt = MutableStateFlow<Long?>(null)

    /** When the room closes after the ride ended (null: the ride goes on, or there is no room). */
    val closingAt: StateFlow<Long?> = _closingAt
    private var graceJob: Job? = null

    /** Messages of others in the joined room that the user has not seen (0 while the chat is on screen). */
    val unread: StateFlow<Int> = combine(
        joined,
        transport.messages,
        readUntil,
        screenOpen,
        _closingAt
    ) { room, all, read, open, closing ->
        // After the ride the badge is gone at once, though the room is still open for a while.
        if (room == null || open || closing != null) 0 else all.count { it.roomId == room.id && !it.mine && it.sentAt > read }
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, 0)

    fun start() {
        scope.launch {
            // A room left over from a ride that ended without the app seeing it (killed, restarted): not valid now.
            endRide()
            // The stored room is read afresh (not from the state that may not have loaded yet).
            launch {
                detected.collect { room ->
                    if (room != null && rooms.joined.first() == null) rooms.join(
                        room
                    )
                }
            }
            // A network transport reads the joined room (often with the chat on screen, now and then without, for the badge).
            launch {
                combine(
                    joined,
                    screenOpen
                ) { room, open -> room to open }.distinctUntilChanged()
                    .collect { (room, open) -> transport.watching(room, open) }
            }
            var wasOn = false
            tracking.map { it.trackingOn }.distinctUntilChanged().collect { on ->
                if (on) cancelGrace()
                if (wasOn && !on) startGrace()
                wasOn = on
            }
        }
    }

    private fun cancelGrace() {
        graceJob?.cancel()
        graceJob = null
        _closingAt.value = null
    }

    /** The ride ended: the room stays for [GRACE_MS], then closes. Nothing to wait for without a room. */
    private suspend fun startGrace() {
        cancelGrace()
        if (rooms.joined.first() == null) {
            endRide(); return
        }
        _closingAt.value = System.currentTimeMillis() + GRACE_MS
        graceJob = scope.launch {
            delay(GRACE_MS)
            endRide()
        }
    }

    private suspend fun endRide() {
        _closingAt.value = null
        rooms.leave()
        transport.clearAll()
        readUntil.value = System.currentTimeMillis()
    }

    /** The chat screen opened or closed: what was on screen counts as read. */
    fun screenShown(shown: Boolean) {
        readUntil.value = System.currentTimeMillis()
        screenOpen.value = shown
    }

    fun joinDetected() {
        detected.value?.let { r -> scope.launch { join(r) } }
    }

    companion object {
        /** How long the room stays open after the ride ends. */
        const val GRACE_MS = 5 * 60_000L
    }

    private suspend fun join(room: ChatRoom) {
        joined.value?.let { transport.clearRoom(it.id) }
        rooms.join(room)
        readUntil.value = System.currentTimeMillis()
    }

    fun leave() {
        cancelGrace()
        scope.launch {
            joined.value?.let { transport.clearRoom(it.id) }
            rooms.leave()
        }
    }
}
