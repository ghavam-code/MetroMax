package ir.metromax.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import ir.metromax.R
import ir.metromax.chat.ChatRoom
import ir.metromax.chat.RoomDirectory
import ir.metromax.data.settings.shown
import ir.metromax.schedule.TehranClock
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val DIRECTORY_REFRESH_MS = 60_000L

/** Match Persian, Arabic and western numbers in train and line names. */
internal fun roomQuery(text: String) = text.trim().lowercase().replace('ي','ی').replace('ك','ک')
    .map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString("")

/** A detected room is a shortcut. It never replaces a conversation while a passenger is reading. */
@Composable
internal fun CurrentRoom(net: ir.metromax.model.MetroNetwork, room: ChatRoom, onOpen: () -> Unit) {
    val name = when (room.kind) {
        ChatRoom.Kind.STATION -> stringResource(R.string.chat_room_station,
            net.stationById[room.stationId]?.shown() ?: return)
        ChatRoom.Kind.TRAIN -> stringResource(R.string.chat_room_train,
            net.lineById[room.lineId]?.shown() ?: return, persianDigits(room.tripNo ?: return)) +
            room.destination?.let { net.stationById[it]?.shown() }?.let { " · $it" }.orEmpty()
    }
    FilledTonalButton(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.chat_current_link, name), style = MaterialTheme.typography.labelMedium)
    }
}

/** Refresh only while visible. The search, line chips and results share one scroll on small screens. */
@Composable
internal fun RoomPicker(directory: RoomDirectory, detected: ChatRoom?, selectedId: String?,
                        select: (ChatRoom) -> Unit) {
    var trains by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var lineId by rememberSaveable { mutableStateOf<String?>(null) }
    var entries by remember(directory, trains) { mutableStateOf<List<RoomDirectory.Entry>?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(directory, trains, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val rows = withContext(Dispatchers.Default) { directory.entries(System.currentTimeMillis(), trains) }
                entries = rows
                val expiry = rows.minOfOrNull { it.room.expiresAt ?: Long.MAX_VALUE }
                val remaining = expiry?.minus(System.currentTimeMillis()) ?: DIRECTORY_REFRESH_MS
                delay(remaining.coerceIn(1L, DIRECTORY_REFRESH_MS))
            }
        }
    }
    val net = directory.catalog.network
    val lines = remember(net, trains) { net.lines.filter { !trains || it.network != ir.metromax.model.Line.BRT_NETWORK } }
    val matches by produceState<List<RoomDirectory.Entry>?>(null, entries, query, lineId, selectedId) {
        value = null
        val source = entries
        val filter = lineId
        val term = roomQuery(query)
        value = withContext(Dispatchers.Default) {
            source?.filter { row ->
                (filter == null || row.lines.any { it.id == filter }) && (term.isEmpty() ||
                    term in roomQuery(row.station.nameFa + " " + row.station.nameEn + " " + (row.room.tripNo ?: "")) ||
                    row.lines.any { term in roomQuery(it.nameFa + " " + it.nameEn + " " + it.ref) })
            }?.sortedByDescending { it.room.id == selectedId }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp)) {
        item {
            Text(directory.city.shown(), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp))
            if (detected != null) CurrentRoom(net, detected) { select(detected) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (trainTab in listOf(false, true)) {
                    FilterChip(trains == trainTab, { trains = trainTab; lineId = null; query = "" },
                        { Text(stringResource(if (trainTab) R.string.chat_trains else R.string.chat_stations)) })
                }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.chat_search_room)) })
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(lineId == null, { lineId = null }, { Text(stringResource(R.string.chat_all_lines)) })
                lines.forEach { line ->
                    FilterChip(lineId == line.id, { lineId = line.id }, {
                        Text(line.shown())
                    })
                }
            }
            if (matches == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (matches.isNullOrEmpty()) Text(stringResource(R.string.chat_room_empty))
        }
        items(matches.orEmpty(), key = { it.room.id }) { row ->
            val title = if (row.room.kind == ChatRoom.Kind.STATION) row.station.shown() else
                stringResource(R.string.chat_train_title, persianDigits(row.room.tripNo ?: 0), row.station.shown())
            val city = row.lines.firstOrNull()?.let { directory.catalog.cityOf(it.id).shown() }.orEmpty()
            val detail = (listOf(city) + row.lines.map { it.shown() } +
                listOfNotNull(row.departure?.let { persianDigits(TehranClock.hhmm(it)) })).joinToString(" · ")
            ListItem(
                headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall) },
                supportingContent = { Text(detail) },
                modifier = Modifier.clickable {
                    if (row.room.available(System.currentTimeMillis())) select(row.room)
                    else entries = entries?.filter { it.room.available(System.currentTimeMillis()) }
                },
                colors = ListItemDefaults.colors(containerColor = if (row.room.id == selectedId)
                    MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
            )
            HorizontalDivider()
        }
    }
}

private const val ROOM_LOCATION_TIMEOUT_MS = 15_000L

/** Prefer confirmed ride detection. Outside travel, release the shared receiver after a single bounded lookup. */
@Composable
internal fun FindRoom(directory: RoomDirectory, detected: ChatRoom?, vm: ChatViewModel, paused: Boolean, browse: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val state by vm.tracking.collectAsStateWithLifecycle()
    val gate = ir.metromax.ui.components.permissions.rememberPermissionGate()
    val resumed = ir.metromax.ui.components.permissions.rememberResumeTick()
    var retry by remember { mutableIntStateOf(0) }
    val active = !paused || retry > 0
    val allowed = active && remember(resumed, retry) {
        ir.metromax.util.Permissions.hasLocation(context) && ir.metromax.util.Permissions.isLocationEnabled(context)
    }
    var looking by remember(directory, retry, allowed) { mutableStateOf(allowed) }
    LaunchedEffect(looking, retry) {
        if (looking) {
            delay(ROOM_LOCATION_TIMEOUT_MS)
            looking = false
        }
    }
    val phone = ir.metromax.ui.components.rememberMapPosition(looking && !state.trackingOn && detected == null)
    val fix = if (state.trackingOn) state.gps else phone.fix
    LaunchedEffect(directory, detected, fix, looking) {
        val target = detected?.takeIf { it.available(System.currentTimeMillis()) }
            ?: fix?.takeIf { looking }?.let {
                withContext(Dispatchers.Default) { directory.nearest(it, System.currentTimeMillis()) }
            }
        if (active && target != null) vm.selectRoom(target)
    }
    ElevatedCard(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(directory.city.shown(), style = MaterialTheme.typography.titleLarge)
            if (looking) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(if (looking) R.string.chat_finding_station else R.string.chat_start_tracking))
            if (!looking) Button(onClick = {
                gate(ir.metromax.ui.components.permissions.PermissionNeed.LOCATION) { retry++ }
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.chat_find_station)) }
            OutlinedButton(onClick = browse, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.chat_rooms))
            }
        }
    }
}
