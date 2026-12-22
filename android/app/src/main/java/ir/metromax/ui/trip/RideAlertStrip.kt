package ir.metromax.ui.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.engine.TransferGuide
import ir.metromax.model.MetroNetwork
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.ui.theme.lineColor
import ir.metromax.data.settings.shown

/**
 * The one thing to do now, above every screen while riding (also in the chat: at Mahdiyeh,
 * Nov 2026, the user was chatting and missed "get off here"): change lines here, change at
 * the next stop, or get off at the next stop.
 */
@Composable
fun RideAlertStrip(state: TrackingState, network: MetroNetwork) {
    if (!state.trackingOn) return
    val trip = state.estimate.trip ?: return
    val here = state.estimate.stationId ?: return
    val next = trip.nextStationId
    val transfer = TransferGuide.next(network, trip.plan)
    val toLine = transfer?.let { network.lineById[it.toLineId] }
    val towards = transfer?.towardsStationId?.let { network.stationById[it]?.shown() }
    fun name(id: Int?) = id?.let { network.stationById[it]?.shown() }.orEmpty()

    val (icon, color, text) = when {
        transfer != null && toLine != null && transfer.stationId == here -> Triple(
            Icons.AutoMirrored.Filled.DirectionsWalk, lineColor(toLine.color),
            buildAnnotatedString {
                append(stringResource(R.string.alert_transfer_here) + " ")
                withStyle(SpanStyle(fontWeight = FontWeight.Black)) { append(toLine.shown()) }
                towards?.let { append(" " + stringResource(R.string.jv_towards, it)) }
            },
        )

        transfer != null && toLine != null && transfer.stationId == next -> Triple(
            Icons.Default.SwapHoriz, lineColor(toLine.color),
            buildAnnotatedString {
                append(stringResource(R.string.alert_transfer_next, name(next)) + " ")
                withStyle(SpanStyle(fontWeight = FontWeight.Black)) { append(toLine.shown()) }
            },
        )

        trip.stopsLeft == 1 -> Triple(
            Icons.Default.Flag, Color(0xFF2E7D32),
            buildAnnotatedString {
                append(
                    stringResource(
                        R.string.alert_destination_next,
                        name(trip.trip.destinationId)
                    )
                )
            })

        else -> return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(color)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color.White, style = MaterialTheme.typography.titleSmall)
    }
}
