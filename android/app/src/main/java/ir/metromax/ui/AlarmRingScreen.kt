package ir.metromax.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.engine.TransferInstruction
import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.tracking.alarm.AlarmKind
import ir.metromax.ui.components.CenteredPage
import ir.metromax.ui.components.LineBadge
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroTheme
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.bidiIsolate
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

/** What the screen is about; each has its own colour, so it is told apart at a glance. */
private enum class RingLook(val background: Color, val icon: ImageVector, val chip: Int) {
    DESTINATION(Color(0xFF0B5D46), Icons.Default.Flag, R.string.ring_kind_destination),
    TRANSFER(Color(0xFF14365C), Icons.Default.SwapHoriz, R.string.ring_kind_transfer),
    PASSED(Color(0xFF8E1B16), Icons.Default.Warning, R.string.ring_kind_passed),
    WRONG_WAY(Color(0xFF8E1B16), Icons.Default.Warning, R.string.ring_kind_wrong_way),
}

/**
 * The full-screen alarm: what happened (a chip), the station as a metro sign, the one thing to do, and the button (or
 * the sum) at the bottom. Calm colours for the destination and a line change, red only when the person is past the
 * destination or off the way. Always dark, whatever the app's theme; nothing moves (it may stay up for half an hour).
 */
@Composable
internal fun RingScreen(
    title: String,
    text: String,
    quiz: Boolean,
    overshoot: List<Int>,
    network: MetroNetwork?,
    onDismiss: () -> Unit,
    /** The trip's destination: once it is behind, the screen says where the person is now and how far past it. */
    destinationId: Int? = null,
    /** Why it rings: the words for stations passed follow it (a line change has no "destination behind"). */
    kind: AlarmKind? = null,
    /** The station it rang at. */
    stationId: Int? = null,
    /** At a line change: the line to board and which way. */
    transfer: TransferInstruction? = null,
    /** The stop is still ahead (a BRT stop is announced 300 m before it): "get ready", not "you have arrived". */
    approaching: Boolean = false,
) = MetroTheme(ThemeMode.DARK) {
    fun station(id: Int?) = id?.let { network?.stationById?.get(it) }
    val here = station(overshoot.lastOrNull())
    val destination = station(destinationId)
    val passedIt = here != null && destination != null && kind == AlarmKind.DESTINATION
    // Off the way (wrong train, or the old line after a change): where the person is, and how far off.
    val away = here != null && !passedIt
    val look = when {
        passedIt -> RingLook.PASSED
        away || kind == AlarmKind.WRONG_WAY -> RingLook.WRONG_WAY
        kind == AlarmKind.TRANSFER -> RingLook.TRANSFER
        else -> RingLook.DESTINATION
    }
    val shown = here ?: station(stationId)
    val toLine =
        transfer?.takeIf { look == RingLook.TRANSFER }?.let { network?.lineById?.get(it.toLineId) }

    val ahead = approaching && look == RingLook.DESTINATION
    val headline = when {
        shown == null -> title
        ahead -> stringResource(R.string.ring_get_ready)
        look == RingLook.TRANSFER -> stringResource(R.string.ring_change_line)
        look == RingLook.WRONG_WAY && here == null -> title
        else -> stringResource(R.string.ring_get_off)
    }
    val detail = when {
        passedIt -> pluralStringResource(
            R.plurals.alarm_passed_text,
            overshoot.size,
            bidiIsolate(destination?.shown().orEmpty()),
            persianDigits(overshoot.size)
        )

        away -> pluralStringResource(
            R.plurals.alarm_away_text,
            overshoot.size,
            persianDigits(overshoot.size)
        )
        ahead -> text
        shown != null && look == RingLook.DESTINATION -> stringResource(R.string.ring_destination_detail)
        // The line card below says it better than the sentence.
        toLine != null -> null
        else -> text
    }

    Surface(Modifier.fillMaxSize(), color = look.background, contentColor = Color.White) {
        CenteredPage(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            KindChip(look.icon, stringResource(if (ahead) R.string.ring_kind_near else look.chip))

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (shown != null) {
                    StationSign(
                        shown.shown(),
                        stringResource(if (here != null || look == RingLook.WRONG_WAY) R.string.ring_you_are_here else R.string.ring_station),
                        network?.linesOf(shown.id).orEmpty(),
                    )
                }
                Text(
                    headline,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center
                )
                if (detail != null) {
                    Text(
                        detail,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center
                    )
                }
                if (toLine != null) BoardLineCard(
                    toLine,
                    station(transfer?.towardsStationId)?.shown()
                )
            }

            if (quiz) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) { Quiz(onSolved = onDismiss) }
            } else {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = BoardInk
                    )
                ) {
                    Text(
                        stringResource(R.string.alarm_dismiss),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun KindChip(icon: ImageVector, label: String) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    }
}

/** The station as the sign on the platform: its lines' colours on top, the name large, the line numbers under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StationSign(name: String, caption: String, lines: List<Line>) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier
            .fillMaxWidth()
            .height(12.dp)) {
            if (lines.isEmpty()) Box(Modifier
                .weight(1f)
                .height(12.dp)
                .background(BoardInk))
            else lines.forEach {
                Box(
                    Modifier
                        .weight(1f)
                        .height(12.dp)
                        .background(lineColor(it.color))
                )
            }
        }
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                caption,
                style = MaterialTheme.typography.labelLarge,
                color = BoardInk.copy(alpha = 0.6f),
                textAlign = TextAlign.Center
            )
            Text(
                name,
                style = MaterialTheme.typography.displaySmall,
                color = BoardInk,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )
            if (lines.isNotEmpty()) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                lines.forEach { LineBadge(it, 28) }
            }
        }
    }
}

/** The line to board at a line change, with the direction written on the platform signs. */
@Composable
private fun BoardLineCard(line: Line, towards: String?) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineBadge(line, 44)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.ring_board, line.shown()),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (towards != null) {
                Text(
                    stringResource(R.string.ring_towards, towards),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}
