package ir.metromax.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.ui.unit.sp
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
import androidx.compose.ui.res.pluralStringResource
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
import ir.metromax.data.settings.shown

/**
 * Chat with the people on the same train (room = line + scheduled train + day), or at the
 * same station until the train is identified. Anonymous: a short name, no account.
 */
@Composable
fun ChatScreen(vm: ChatViewModel, shortcut: ChatRoom? = null, consumed: () -> Unit = {}) {
    val directory by vm.directory.collectAsStateWithLifecycle()
    val catalog = directory?.catalog
    var browsing by rememberSaveable { mutableStateOf(false) }
    var requested by remember { mutableStateOf<String?>(null) }
    val bots by vm.scripts.botsEnabled.collectAsStateWithLifecycle(initialValue = false)
    val room by vm.chatRoom.collectAsStateWithLifecycle()
    val connected by vm.chatConnected.collectAsStateWithLifecycle()
    val detected by vm.detectedRoom.collectAsStateWithLifecycle()
    // Keep an active round subscribed while switching between conversation and games.
    val frame by vm.game.collectAsStateWithLifecycle()
    val all by vm.chatMessages.collectAsStateWithLifecycle()
    // Names from every city: chat does not change with the city chosen.
    val network = catalog?.network
    val passengerMessages = room?.let { r -> all.filter { it.roomId == r.id } }.orEmpty()
    var text by rememberSaveable(room?.id) { mutableStateOf("") }
    LaunchedEffect(room?.id, requested) {
        if (requested != null && requested == room?.id) {
            browsing = false
            requested = null
        }
    }
    val picking = browsing || room == null
    LifecycleResumeEffect(picking) {
        vm.screenShown(!picking)
        onPauseOrDispose { vm.screenShown(false) }
    }
    val list = androidx.compose.runtime.key(room?.id) { rememberLazyListState() }
    val profile by vm.profile.collectAsStateWithLifecycle()
    // Everyone may read the room; writing and playing need Pro and the first verification step.
    val server by vm.serverSettings.collectAsStateWithLifecycle()
    // Turned off on the server: everybody only reads.
    val canSend = profile.can(Feature.CHAT_SEND) && server.chatEnabled
    val canPlay = profile.can(Feature.GAMES_PLAY)
    val companions = profile.can(Feature.COMPANIONS) && server.companionCount > 0
    var duel by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable(room?.id) { mutableStateOf(RoomSection.CHAT) }
    LaunchedEffect(shortcut) {
        if (shortcut != null) {
            selected = RoomSection.CHAT
            duel = null
            requested = shortcut.id
            vm.selectRoom(shortcut)
            consumed()
        }
    }
    val showCompanions = bots && !picking && duel == null && selected == RoomSection.CHAT &&
        companions && room != null && server.chatEnabled &&
        (connected || profile.can(Feature.LOCAL_CHAT))
    val messages = if (showCompanions) {
        (passengerMessages + roomCompanionMessages(room!!.id, passengerMessages.maxOfOrNull { it.sentAt }, vm)).sortedBy { it.sentAt }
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
    // A reader scrolling through older messages should not be pulled back by each new turn.
    LaunchedEffect(messages.lastOrNull(), room?.id) {
        if (messages.isNotEmpty() && (list.firstVisibleItemIndex == 0 || messages.last().mine)) {
            list.scrollToItem(0)
        }
    }

    // A game for two on this phone takes the whole section; back returns here.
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
        val closing by vm.closingAt.collectAsStateWithLifecycle()
        val roomId = room?.id
        val online = canPlay && roomId != null && server.int(ir.metromax.online.BaseSettings.CHAT_ONLINE, 0) == 1L
        val sections = buildList {
            add(RoomSection.CHAT)
            if (canPlay) add(RoomSection.DUELS)
            if (online) add(RoomSection.ONLINE)
            if (roomId != null && server.gamesEnabled) add(RoomSection.GROUP)
        }
        val panel = selected.takeIf { it in sections } ?: RoomSection.CHAT
        BackHandler(enabled = panel != RoomSection.CHAT || !picking) {
            if (panel != RoomSection.CHAT) selected = RoomSection.CHAT else browsing = true
        }
        RoomTabs(sections, panel, frame != null) { selected = it }
        if (panel == RoomSection.CHAT && picking) {
            val available = directory
            if (available == null) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            else RoomPicker(available, detected, roomId, bots.takeIf { companions && server.chatEnabled }, vm::toggleBots) {
                requested = it.id
                vm.selectRoom(it)
            }
            return@Column
        }
        if (showCompanions) Text(stringResource(R.string.chat_auto_notice),
            style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 12.dp))
        Column(Modifier.weight(1f).fillMaxWidth()) {
            RoomPanel(panel) {
                when (panel) {
                    RoomSection.ONLINE -> if (roomId != null) OnlineDuel(roomId, vm, companions)
                    RoomSection.DUELS -> DuelMenuCard({ opponentChoice = it.name }, Modifier.padding(horizontal = 12.dp))
                    RoomSection.GROUP -> GameCard(vm, profile.quizPoints, canPlay && server.gamesEnabled)
                    RoomSection.CHAT -> {
                        // The room, as a small station sign.
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(BoardBg)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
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
                                            line?.shown().orEmpty(),
                                            persianDigits(room?.tripNo ?: 0)
                                        )

                                        ChatRoom.Kind.STATION -> stringResource(
                                            R.string.chat_room_station,
                                            room?.stationId?.let { network?.stationById?.get(it)?.shown() }
                                                .orEmpty()
                                        )

                                        null -> stringResource(R.string.chat_room_none)
                                    },
                                    style = MaterialTheme.typography.titleSmall, color = OnBoard,
                                )
                            }
                            TextButton(onClick = { browsing = true }) {
                                Text(stringResource(R.string.chat_rooms), color = OnBoard)
                            }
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
                }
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
                    if (room != null && other != null && other.id != room?.id && directory != null) {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            CurrentRoom(directory!!.catalog.network, other) { vm.joinDetectedRoom() }
                        }
                    }
                    if (room != null && !connected) {
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            Banner(stringResource(R.string.chat_offline))
                        }
                    }
                }
            }
            LazyColumn(
                state = list,
                reverseLayout = true,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
            ) {
                item(key = "access") {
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
                    messages.asReversed(),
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
                                .padding(horizontal = 9.dp, vertical = 5.dp),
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
                            Text(m.text, style = MaterialTheme.typography.bodySmall, fontSize = 13.sp, lineHeight = 19.sp)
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
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(6.dp),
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
                        if (wait > 0) pluralStringResource(
                            R.plurals.chat_wait,
                            wait,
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
