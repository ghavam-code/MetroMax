package ir.metromax.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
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
    val reference by vm.reference.collectAsStateWithLifecycle()
    val loaded by vm.directory.collectAsStateWithLifecycle()
    val directory = loaded?.takeIf { it.city == reference?.city }
    val catalog = directory?.catalog
    var paused by rememberSaveable(reference?.city) { mutableStateOf(false) }
    var browsing by rememberSaveable(reference?.city) { mutableStateOf(false) }
    var requested by remember { mutableStateOf<String?>(null) }
    val joined by vm.chatRoom.collectAsStateWithLifecycle()
    val room = joined?.takeIf { directory?.contains(it) == true }
    val connected by vm.chatConnected.collectAsStateWithLifecycle()
    val live by vm.detectedRoom.collectAsStateWithLifecycle()
    val detected = live?.takeIf { directory?.contains(it) == true }
    // Keep an active round subscribed while switching between conversation and games.
    val frame by vm.game.collectAsStateWithLifecycle()
    val all by vm.chatMessages.collectAsStateWithLifecycle()
    val network = catalog?.network
    val passengerMessages = room?.let { r -> all.filter { it.roomId == r.id } }.orEmpty()
    var text by rememberSaveable(room?.id) { mutableStateOf("") }
    LaunchedEffect(room?.id, requested) {
        if (requested != null && requested == room?.id) {
            browsing = false
            requested = null
        }
    }
    val picking = browsing
    LifecycleResumeEffect(picking, room?.id) {
        vm.screenShown(!picking && room != null)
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
    var selected by rememberSaveable { mutableStateOf(RoomSection.CHAT) }
    LaunchedEffect(shortcut, directory) {
        if (shortcut != null && directory != null) {
            if (!directory.contains(shortcut)) { consumed(); return@LaunchedEffect }
            selected = RoomSection.CHAT
            duel = null
            requested = shortcut.id
            vm.selectRoom(shortcut)
            consumed()
        }
    }
    val showCompanions = !picking &&
        companions && room != null && server.chatEnabled &&
        (connected || profile.can(Feature.LOCAL_CHAT))
    val localMessages = if (showCompanions) {
        roomCompanionMessages(room!!.id, passengerMessages.maxOfOrNull { it.sentAt }, vm, room.expiresAt)
    } else emptyList()
    val messages = if (localMessages.isEmpty()) passengerMessages
        else (passengerMessages + localMessages).sortedBy { it.sentAt }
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

    // The local board shares the room with the message list.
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
    Column(Modifier
        .fillMaxSize()
        .imePadding()) {
        val rideEnd by vm.closingAt.collectAsStateWithLifecycle()
        val trainEnd = room?.expiresAt
        val deadline = listOfNotNull(rideEnd, trainEnd).minOrNull()
        var closing by remember(deadline) { mutableStateOf<Long?>(null) }
        LaunchedEffect(deadline) {
            deadline ?: return@LaunchedEffect
            kotlinx.coroutines.delay((deadline - System.currentTimeMillis() - ir.metromax.chat.ChatHub.GRACE_MS).coerceAtLeast(0))
            closing = deadline
        }
        val roomId = room?.id
        val online = canPlay && roomId != null && server.int(ir.metromax.online.BaseSettings.CHAT_ONLINE, 0) == 1L
        val group = server.gamesEnabled
        val gamesAvailable = canPlay || group
        val panel = when (selected) {
            RoomSection.ONLINE -> if (online) selected else RoomSection.CHAT
            RoomSection.GROUP -> if (group) selected else RoomSection.CHAT
            RoomSection.DUELS -> if (canPlay) selected else RoomSection.CHAT
            RoomSection.GAMES -> if (gamesAvailable) selected else RoomSection.CHAT
            RoomSection.CHAT -> selected
        }
        BackHandler(enabled = picking || panel != RoomSection.CHAT) {
            if (picking) browsing = false
            else selected = when (panel) {
                RoomSection.ONLINE -> RoomSection.DUELS
                RoomSection.DUELS, RoomSection.GROUP -> RoomSection.GAMES
                else -> RoomSection.CHAT
            }
        }
        if (picking) {
            if (directory == null) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            else RoomPicker(directory, detected, roomId) {
                requested = it.id
                vm.selectRoom(it)
            }
            return@Column
        }
        RoomTabs(room != null, gamesAvailable, panel != RoomSection.CHAT, frame != null,
            browse = { browsing = true },
            leave = {
                duel = null
                selected = RoomSection.CHAT
                paused = true
                vm.leaveRoom()
            },
            toggleGame = {
                duel = null
                selected = if (panel == RoomSection.CHAT) RoomSection.GAMES else RoomSection.CHAT
            })
        if ((panel == RoomSection.CHAT || panel == RoomSection.GROUP) && room == null) {
            if (directory == null || shortcut != null) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            else FindRoom(directory, detected, vm, paused) { browsing = true }
            return@Column
        }
        if (showCompanions) Text(stringResource(R.string.chat_auto_notice),
            style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 12.dp))
        Column(Modifier.weight(1f).fillMaxWidth()) {
            val board = duel
            if (board != null && panel == RoomSection.DUELS) {
                Box(Modifier.weight(1.5f).fillMaxWidth()) {
                    DuelScreen(DuelGame.valueOf(board), games, onClose = { duel = null })
                }
            } else RoomPanel(panel) {
                when (panel) {
                    RoomSection.ONLINE -> if (roomId != null) OnlineDuel(roomId, vm, companions)
                    RoomSection.GAMES -> GameChoices(group, canPlay) { selected = it }
                    RoomSection.DUELS -> {
                        if (online) androidx.compose.material3.FilledTonalButton(
                            onClick = { selected = RoomSection.ONLINE },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                        ) { Text(stringResource(R.string.chat_section_online)) }
                        DuelMenuCard({ opponentChoice = it.name }, Modifier.padding(horizontal = 12.dp))
                    }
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
                                        ) + room?.destination?.let { network?.stationById?.get(it)?.shown() }
                                            ?.let { " · $it" }.orEmpty()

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
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // The ride ended: everything still works, and the room closes (and is emptied) when the time is up.
                    closing?.let { at ->
                        var now by remember { mutableStateOf(System.currentTimeMillis()) }
                        val lifecycle = LocalLifecycleOwner.current.lifecycle
                        LaunchedEffect(at, lifecycle) {
                            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                                while (true) {
                                    now = System.currentTimeMillis()
                                    delay(1_000)
                                }
                            }
                        }
                        val left = ((at - now) / 1000).coerceAtLeast(0).toInt()
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            Banner(
                                stringResource(
                                    if (at == trainEnd) R.string.train_closing else R.string.chat_closing,
                                    persianDigits("%d:%02d".format(left / 60, left % 60))
                                )
                            ) {
                                TextButton(onClick = { paused = true; vm.leaveRoom() }) { Text(stringResource(R.string.chat_close_now)) }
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
                            Row(verticalAlignment = Alignment.Top) {
                                Box {
                                    AvatarView(Avatars.get(m.avatar), 28.dp)
                                    if (localMessages.any { it === m }) Box(Modifier.align(Alignment.BottomEnd)
                                        .background(MaterialTheme.colorScheme.surface, androidx.compose.foundation.shape.CircleShape)) {
                                        BotBadge()
                                    }
                                }
                                Spacer(Modifier.size(8.dp))
                                Column {
                                    val accent = MaterialTheme.colorScheme.primary
                                    Text(buildAnnotatedString {
                                        withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) {
                                            append(m.sender)
                                        }
                                        append("  ·  ")
                                        append(m.text)
                                    }, style = MaterialTheme.typography.bodySmall, fontSize = 13.sp, lineHeight = 19.sp)
                                    if (m.rankTitle.isNotBlank()) Text(
                                        m.rankTitle, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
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
