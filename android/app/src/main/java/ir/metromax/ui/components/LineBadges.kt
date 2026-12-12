package ir.metromax.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.model.Line
import ir.metromax.model.TransitMode
import ir.metromax.ui.theme.lineColor
import ir.metromax.ui.theme.lineInk
import ir.metromax.util.format.persianDigits

/** Round coloured badge with the line number, as on metro maps. */
@Composable
fun LineBadge(line: Line, size: Int = 26) {
    // Metro: a disc; BRT: a rounded square like its stops on the map, with the number only.
    val brt = line.mode == TransitMode.BRT
    // Grows with the phone's font size, so the number inside always fits.
    val side = size.dp.withFont()
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = side, minHeight = side)
            .background(
                lineColor(line.color),
                if (brt) RoundedCornerShape(side * 0.25f) else CircleShape
            )
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            persianDigits(if (brt) line.ref.filter(Char::isDigit) else line.ref),
            color = lineInk(lineColor(line.color)),
            fontWeight = FontWeight.Bold,
            fontSize = (size * 0.5).sp,
            maxLines = 1,
        )
    }
}

@Composable
fun LineBadges(lines: List<Line>, size: Int = 26) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach {
            LineBadge(
                it,
                size
            )
        }
    }
}
