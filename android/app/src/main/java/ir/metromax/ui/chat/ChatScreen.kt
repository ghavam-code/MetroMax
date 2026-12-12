package ir.metromax.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metromax.R
import ir.metromax.chat.ChatRoom
import ir.metromax.profile.Avatars
import ir.metromax.profile.Feature
import ir.metromax.profile.can
import ir.metromax.schedule.TehranClock
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.LineBadge
import ir.metromax.ui.components.rememberConfirm
import ir.metromax.ui.games.DuelGame
import ir.metromax.ui.games.DuelMenuCard
import ir.metromax.ui.games.DuelScreen
import ir.metromax.ui.games.GamesViewModel
import ir.metromax.ui.profile.AvatarView
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.delay

/**
 * Chat with the people on the same train (room = line + scheduled train + day), or at the
 * same station until the train is identified. Anonymous: a short name, no account.
 */
@Composable
fun ChatScreen(vm: ChatViewModel) {
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val room by vm.chatRoom.collectAsStateWithLifecycle()
    val connected by vm.chatConnected.collectAsStateWithLifecycle()
    val detected by vm.detectedRoom.collectAsStateWithLifecycle()
    val tracking by vm.tracking.collectAsStateWithLifecycle()
    val all by vm.chatMessages.collectAsStateWithLifecycle()
    // Names from every city: chat does not change with the city chosen.
    val network = catalog?.network
    val passengerMessages = room?.let { r -> all.filter { it.roomId == r.id } }.orEmpty()
    var text by rememberSaveable { mutableStateOf("") }
    LifecycleResumeEffect(Unit) {
        vm.screenShown(true)
        onPauseOrDispose { vm.screenShown(false) }
    }
    val list = rememberLazyListState()
    val profile by vm.profile.collectAsStateWithLifecycle()
    // Everyone may read the room; writing and playing need Pro and the first verification step.
    val server by vm.serverSettings.collectAsStateWithLifecycle()
    // Turned off on the server: everybody only reads.
    val canSend = profile.can(Feature.CHAT_SEND) && server.chatEnabled
    val canPlay = profile.can(Feature.GAMES_PLAY)
    val companions = profile.can(Feature.COMPANIONS) && server.companionCount > 0
    val messages =
        if (!connected && companions && room != null && server.chatEnabled && profile.can(Feature.LOCAL_CHAT)) {
            val localTurns = passengerMessages.filter { it.mine && it.serverId == null }
            (passengerMessages + roomCompanionMessages(
                room!!.id,
                localTurns,
                server.companionCount
            )).sortedBy { it.sentAt }
        } else passengerMessages
    val askReport = rememberConfirm(
        R.string.chat_report_title,
        R.string.chat_report_text,
        R.string.chat_report_action
    )
    var wait by remember { mutableStateOf(0) }
    LaunchedEffect(wait > 0) {
        while (wait > 0) {
            delay(1_000); wait = vm.chatWaitSeconds()
        }
    }
    // The newest message: after the three header items (room, notices, game).
    LaunchedEffect(messages.lastOrNull(), room?.id) {
        val size = list.layoutInfo.totalItemsCount
        if (messages.isNotEmpty() && size > 0) list.animateScrollToItem(size - 1)
    }

    // A game for two on this phone takes the whole section; back returns here.
    var duel by rememberSaveable { mutableStateOf<String?>(null) }
    var opponentChoice by rememberSaveable { mutableStateOf<String?>(null) }
    val games: GamesViewModel = viewModel()
    opponentChoice?.let { name ->
        val game = DuelGame.valueOf(name)
        fun open(bot: Boolean) {
            games.chooseOpponent(game, bot)
            opponentChoice = null
            duel = name
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { opponentChoice = null },
            title = { Text(stringResource(R.string.duel_choose_opponent)) },
            confirmButton = { TextButton(onClick = { open(true) }) { Text(stringResource(R.string.duel_against_bot)) } },
            dismissButton = { TextButton(onClick = { open(false) }) { Text(stringResource(R.string.duel_two_people)) } },
        )
    }
    duel?.takeIf { canPlay }?.let { name ->
        DuelScreen(DuelGame.valueOf(name), games, onClose = { duel = null })
        return
    }

    Column(Modifier
        .fillMaxSize()
        .imePadding()) {
        // Everything but the writing box scrolls together: the room's sign, notices, the game and the messages.
        // (Kept above the list, they left no room for the messages at a large font on a small phone.)
        val closing by vm.closingAt.collectAsStateWithLifecycle()
        LazyColumn(
            state = list,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val roomId = room?.id
            if (canPlay && roomId != null && server.int(
                    ir.metromax.online.BaseSettings.CHAT_ONLINE,
                    0
                ) == 1L
            ) {
                item(key = "online-duel-$roomId") { OnlineDuel(roomId, vm, companions) }
            }
            item(key = "duels") {
                if (canPlay) DuelMenuCard(
                    { opponentChoice = it.name },
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)
                )
            }
            item(key = "room") {
                // The room, as a small station sign.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(BoardBg)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val line = room?.lineId?.let { network?.lineById?.get(it) }
                    if (line != null) LineBadge(line, 30) else Icon(
                        Icons.Default.Forum,
                        null,
                        tint = BoardAccent
                    )
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.chat_room_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = OnBoardMuted
                        )
                        Text(
                            when (room?.kind) {
                                ChatRoom.Kind.TRAIN -> stringResource(
                                    R.string.chat_room_train,
                                    line?.nameFa.orEmpty(),
                                    persianDigits(room?.tripNo ?: 0)
                                )

                                ChatRoom.Kind.STATION -> stringResource(
                                    R.string.chat_room_station,
                                    room?.stationId?.let { network?.stationById?.get(it)?.nameFa }
                                        .orEmpty()
                                )

                                null -> stringResource(R.string.chat_room_none)
                            },
                            style = MaterialTheme.typography.titleMedium, color = OnBoard,
                        )
                    }
                    // Leaving is only ever the user's choice (the ride may end, the room stays).
                    if (room != null) {
                        TextButton(onClick = vm::leaveRoom) {
                            Text(
                                stringResource(R.string.chat_leave),
                                color = OnBoardMuted
                            )
                        }
                    }
                }
            }
            item(key = "notices") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // The ride ended: everything still works, and the room closes (and is emptied) when the time is up.
                    closing?.let { at ->
                        var now by remember { mutableStateOf(System.currentTimeMillis()) }
                        LaunchedEffect(at) {
                            while (true) {
                                now = System.currentTimeMillis(); delay(1_000)
                            }
                        }
                        val left = ((at - now) / 1000).coerceAtLeast(0).toInt()
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            Banner(
                                stringResource(
                                    R.string.chat_closing,
                                    persianDigits("%d:%02d".format(left / 60, left % 60))
                                )
                            ) {
                                TextButton(onClick = vm::leaveRoom) { Text(stringResource(R.string.chat_close_now)) }
                            }
                        }
                    }
                    // On another train or at another station now: offer to move, never move by itself.
                    val other = detected
                    if (room != null && other != null && other.id != room?.id) {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            Banner(stringResource(R.string.chat_other_room)) {
                                TextButton(onClick = vm::joinDetectedRoom) { Text(stringResource(R.string.chat_join_current)) }
                            }
                        }
                    }
                    if (room != null && !connected) {
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            Banner(stringResource(R.string.chat_offline))
                        }
                    }
                }
            }
            item(key = "games") {
                Column {
                    // Chat and games belong to a room (a train, or a station): without one they are off.
                    if (room != null) GameCard(
                        vm,
                        profile.quizPoints,
                        canPlay = profile.can(Feature.GAMES_PLAY) && server.gamesEnabled
                    )
                    if (!server.chatEnabled) Box(
                        Modifier.padding(
                            horizontal = 16.dp,
                            vertical = 4.dp
                        )
                    ) { Banner(stringResource(R.string.server_chat_off)) }
                    else if (!canSend) Box(
                        Modifier.padding(
                            horizontal = 16.dp,
                            vertical = 4.dp
                        )
                    ) { Banner(stringResource(R.string.chat_view_only)) }
                }
            }
            if (messages.isEmpty()) {
                item {
                    Text(
                        stringResource(if (room == null) R.string.chat_start_tracking else R.string.chat_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 24.dp),
                    )
                }
            }
            items(
                messages,
                key = { m ->
                    m.serverId?.let { "s$it" } ?: "p${m.sentAt}:${m.text.hashCode()}"
                }) { m ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = if (m.mine) Arrangement.Start else Arrangement.End
                ) {
                    // Someone else's message that reached the server: a long press reports it.
                    val reportable = canSend && !m.mine && m.serverId != null
                    val reportLabel = stringResource(R.string.chat_report_label)
                    Column(
                        Modifier
                            .widthIn(max = 300.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .then(
                                if (reportable) Modifier.combinedClickable(
                                    onClick = {}, onLongClickLabel = reportLabel,
                                    onLongClick = { askReport { vm.reportMessage(m) } }) else Modifier
                            )
                            .background(if (m.mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AvatarView(Avatars.get(m.avatar), 28.dp)
                            Spacer(Modifier.size(8.dp))
                            Column {
                                Text(
                                    m.sender,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (m.rankTitle.isNotBlank()) Text(
                                    m.rankTitle, style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(m.text, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            persianDigits(TehranClock.hhmm(TehranClock.secondOfDay(m.sentAt))) +
                                    if (m.pending) " • " + stringResource(R.string.chat_pending) else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val send = {
                if (text.isNotBlank() && room != null) {
                    if (vm.sendChat(text)) text = ""
                    wait = vm.chatWaitSeconds()
                }
            }
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(CHAT_MAX_CHARS) },
                supportingText = {
                    Text(
                        persianDigits(text.length) + "/" + persianDigits(
                            CHAT_MAX_CHARS
                        )
                    )
                },
                modifier = Modifier.weight(1f),
                enabled = room != null && canSend,
                placeholder = {
                    Text(
                        if (wait > 0) stringResource(
                            R.string.chat_wait,
                            persianDigits(wait)
                        ) else stringResource(R.string.chat_placeholder)
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                maxLines = 4,
                shape = RoundedCornerShape(24.dp),
                leadingIcon = if (!connected) ({ Icon(Icons.Default.CloudOff, null) }) else null,
            )
            Spacer(Modifier.size(8.dp))
            FilledIconButton(
                onClick = send,
                enabled = canSend && room != null && text.isNotBlank() && wait == 0
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.chat_send))
            }
        }
    }
}
