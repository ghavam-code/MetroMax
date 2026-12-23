package ir.metromax.ui.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.ui.components.LineBadge
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardInkSoft
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.bidiIsolate
import ir.metromax.util.format.persianDigits
import ir.metromax.data.settings.shown

/** The journey card: time left, arrival time, stops, transfers and a line-coloured progress bar. */
@Composable
fun JourneyHero(
    times: JourneyTimes,
    network: MetroNetwork,
    destinationId: Int,
    totalStops: Int?,
    stopsLeft: Int?,
    modifier: Modifier = Modifier
) {
    val dest = bidiIsolate(network.stationById[destinationId]?.shown().orEmpty())
    Column(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(BoardBg)
            .padding(18.dp)
    ) {
        Text(
            stringResource(R.string.jv_to, dest),
            style = MaterialTheme.typography.titleMedium,
            color = OnBoardMuted
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                persianDigits(times.minutesLeft),
                style = MaterialTheme.typography.displayMedium,
                color = BoardAccent,
                fontWeight = FontWeight.Black
            )
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(R.string.route_minutes),
                style = MaterialTheme.typography.titleLarge,
                color = OnBoard,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Spacer(Modifier.weight(1f))
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                Text(
                    stringResource(R.string.jv_arrive_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = OnBoardMuted
                )
                Text(
                    stringResource(R.string.jv_around, hhmm(times.arriveS)),
                    style = MaterialTheme.typography.titleLarge,
                    color = OnBoard
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        // One segment per leg in its line colour; the part already ridden is bright.
        val total = (totalStops ?: times.stops).coerceAtLeast(1)
        val done = (total - (stopsLeft ?: times.stops)).coerceIn(0, total)
        Row(Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)) {
            if (done > 0) Box(
                Modifier
                    .weight(done.toFloat())
                    .fillMaxHeight()
                    .background(Color(0xFF5A5A5A))
            )
            times.legs.forEachIndexed { i, leg ->
                if (i > 0) Spacer(Modifier.width(3.dp))
                Box(
                    Modifier
                        .weight((leg.stops.size - 1).coerceAtLeast(1).toFloat())
                        .fillMaxHeight()
                        .background(lineColor(leg.line.color))
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(
                pluralStringResource(
                    R.plurals.route_stops,
                    stopsLeft ?: times.stops,
                    persianDigits(stopsLeft ?: times.stops),
                )
            )
            Pill(
                if (times.transfers == 0) stringResource(R.string.jv_no_transfer) else pluralStringResource(
                    R.plurals.jv_transfers,
                    times.transfers,
                    persianDigits(times.transfers)
                )
            )
            times.legs.forEach { LineBadge(it.line, 24) }
        }
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text, color = OnBoard, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(BoardInkSoft)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

/** "خط ۳ به سمت آزادگان" in the line's colour, a size larger: the part to look for on the signs. */
@Composable
internal fun lineAndDirection(line: Line, towards: String?) = buildAnnotatedString {
    withStyle(
        SpanStyle(
            color = lineColor(line.color),
            fontWeight = FontWeight.Black,
            fontSize = MaterialTheme.typography.titleLarge.fontSize
        )
    ) {
        append(line.shown())
        towards?.let { append(" " + stringResource(R.string.jv_towards, it)) }
    }
}
