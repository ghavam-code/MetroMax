package ir.metromax.ui.inbox

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ir.metromax.R
import ir.metromax.inbox.InboxMessage
import ir.metromax.data.settings.uiLabel
import ir.metromax.schedule.JalaliDate
import ir.metromax.schedule.TehranClock
import ir.metromax.ui.MetroViewModel
import ir.metromax.ui.components.Banner
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class InboxViewModel(application: Application) : MetroViewModel(application) {
    val messages: StateFlow<List<InboxMessage>> =
        container.inbox.messages.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun markAllRead() = container.inbox.markAllRead()
}

/** The app's notification section: what happened that the person should know (an invited friend signed up, bought Pro...). */
@Composable
fun InboxScreen(vm: InboxViewModel) {
    val messages by vm.messages.collectAsStateWithLifecycle()
    // What was unread when the screen opened stays marked while it is open; it counts as read a moment later.
    var unreadAtOpen by remember { mutableStateOf<Set<String>?>(null) }
    if (unreadAtOpen == null && messages.isNotEmpty()) unreadAtOpen =
        messages.filter { !it.read }.map { it.id }.toSet()
    LaunchedEffect(messages.size) { delay(1_200); vm.markAllRead() }

    LazyColumn(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Spacer(Modifier.height(6.dp)) }
        if (messages.isEmpty()) item { Banner(stringResource(R.string.inbox_empty)) }
        items(messages, key = { it.id }) { m ->
            MessageCard(
                m,
                isNew = m.id in (unreadAtOpen ?: emptySet())
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MessageCard(m: InboxMessage, isNew: Boolean) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .size(10.dp)
                    .background(if (isNew) Color(0xFFE53935) else Color.Transparent, CircleShape)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    m.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(m.text, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    persianDigits(
                        JalaliDate.of(TehranClock.at(m.at).toLocalDate()).uiLabel()
                    ) + " " + persianDigits(TehranClock.hhmm(TehranClock.secondOfDay(m.at))),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
